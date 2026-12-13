package com.technova.tagstudio.service;

import com.technova.tagstudio.model.AdminAuditLog;
import com.technova.tagstudio.model.KnowledgeChunk;
import com.technova.tagstudio.model.KnowledgeDocument;
import com.technova.tagstudio.model.KnowledgeSourceType;
import com.technova.tagstudio.model.User;
import com.technova.tagstudio.repository.AdminAuditLogRepository;
import com.technova.tagstudio.repository.KnowledgeChunkRepository;
import com.technova.tagstudio.repository.KnowledgeDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Manages knowledge document ingestion, re-chunking, embedding generation, updates, and cache invalidation.
 * Note: Document ingestion powers Retrieval-Augmented Generation (RAG) and does not fine-tune Gemini model weights.
 */
@Service
public class KnowledgeIngestionService {

    private static final Logger logger = LoggerFactory.getLogger(KnowledgeIngestionService.class);

    private final KnowledgeDocumentRepository documentRepository;
    private final KnowledgeChunkRepository chunkRepository;
    private final TextChunker textChunker;
    private final GeminiEmbeddingService embeddingService;
    private final KnowledgeRetrievalService retrievalService;
    private final AdminAuditLogRepository auditLogRepository;

    public KnowledgeIngestionService(KnowledgeDocumentRepository documentRepository,
                                     KnowledgeChunkRepository chunkRepository,
                                     TextChunker textChunker,
                                     GeminiEmbeddingService embeddingService,
                                     KnowledgeRetrievalService retrievalService,
                                     AdminAuditLogRepository auditLogRepository) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.textChunker = textChunker;
        this.embeddingService = embeddingService;
        this.retrievalService = retrievalService;
        this.auditLogRepository = auditLogRepository;
    }

    /**
     * Bootstrap-only startup seeding: inserts a bundled curated document only if its slug does not
     * already exist and was not explicitly deleted by an administrator, preserving existing curated
     * content, active state, and deletions across restarts. When an active existing document is
     * missing chunk embeddings (e.g. initially seeded offline) and the embedding service is now
     * available, only the missing chunk vectors are backfilled without modifying document content.
     */
    @Transactional
    public KnowledgeDocument seedIfMissing(String slug,
                                           String title,
                                           String category,
                                           KnowledgeSourceType sourceType,
                                           String sourceUrl,
                                           String content) {
        String cleanSlug = normalizeSlug(slug);
        if (!cleanSlug.isEmpty()) {
            Optional<KnowledgeDocument> existingOpt = documentRepository.findBySlugIgnoreCase(cleanSlug);
            if (existingOpt.isPresent()) {
                KnowledgeDocument existing = existingOpt.get();
                if (existing.isActive()
                        && embeddingService.isAvailable()
                        && chunkRepository.countByDocumentAndEmbeddingDim(existing, 0) > 0) {
                    backfillMissingEmbeddings(existing);
                } else {
                    logger.debug("[RAG_SEED] Preserving existing document slug='{}' (v{}, active={}, updatedBy={})",
                            existing.getSlug(), existing.getVersion(), existing.isActive(), existing.getUpdatedBy());
                }
                return existing;
            }
            if (auditLogRepository.existsByActionAndTargetUserEmailIgnoreCase("KNOWLEDGE_DOC_DELETE", cleanSlug)) {
                logger.info("[RAG_SEED] Preserving administrator deletion for curated document slug='{}'", cleanSlug);
                return null;
            }
        }
        return ingestOrUpdate(slug, title, category, sourceType, sourceUrl, content, null);
    }

    private void backfillMissingEmbeddings(KnowledgeDocument doc) {
        List<KnowledgeChunk> chunks = chunkRepository.findByDocumentOrderByChunkIndexAsc(doc);
        int backfilled = 0;
        for (KnowledgeChunk chunk : chunks) {
            if (chunk.getEmbeddingDim() > 0 && chunk.getEmbeddingJson() != null && !chunk.getEmbeddingJson().isBlank()) {
                continue;
            }
            Optional<float[]> vecOpt = embeddingService.embed(doc.getTitle() + "\n" + chunk.getChunkText());
            if (vecOpt.isPresent()) {
                float[] vec = vecOpt.get();
                chunk.setEmbeddingJson(embeddingService.serializeVector(vec));
                chunk.setEmbeddingModel(embeddingService.getEmbeddingModel());
                chunk.setEmbeddingDim(vec.length);
                chunkRepository.save(chunk);
                backfilled++;
            }
        }
        if (backfilled > 0) {
            invalidateCacheAfterCommit();
            logger.info("[RAG_EMBED] Backfilled {} missing chunk embeddings for slug='{}'", backfilled, doc.getSlug());
        }
    }

    @Transactional
    public KnowledgeDocument ingestOrUpdate(String slug,
                                            String title,
                                            String category,
                                            KnowledgeSourceType sourceType,
                                            String sourceUrl,
                                            String content,
                                            User adminActor) {
        String cleanSlug = normalizeSlug(slug);
        if (cleanSlug.isEmpty() || title == null || title.isBlank() || content == null || content.isBlank()) {
            throw new IllegalArgumentException("Document slug, title, and content are required.");
        }

        String normalizedTitle = title.trim();
        String normalizedCategory = (category != null && !category.isBlank()) ? category.trim() : "general";
        KnowledgeSourceType normalizedSourceType = (sourceType != null) ? sourceType : KnowledgeSourceType.SEO_BEST_PRACTICE;
        String normalizedSourceUrl = (sourceUrl != null && !sourceUrl.isBlank()) ? sourceUrl.trim() : null;
        String normalizedContent = content.replace("\r\n", "\n").trim();
        String newHash = sha256(normalizedContent);
        String actorEmail = (adminActor != null && adminActor.getEmail() != null) ? adminActor.getEmail() : "system";

        Optional<KnowledgeDocument> existingOpt = documentRepository.findBySlugIgnoreCase(cleanSlug);
        KnowledgeDocument doc;
        boolean isUpdate = existingOpt.isPresent();

        if (isUpdate) {
            doc = existingOpt.get();
            boolean needsEmbeddingRepair = embeddingService.isAvailable()
                    && chunkRepository.countByDocumentAndEmbeddingDim(doc, 0) > 0;
            boolean contentUnchanged = newHash.equals(doc.getContentHash())
                    && normalizedTitle.equals(doc.getTitle())
                    && normalizedCategory.equals(doc.getCategory())
                    && normalizedSourceType == doc.getSourceType()
                    && Objects.equals(normalizedSourceUrl, doc.getSourceUrl())
                    && doc.isActive()
                    && chunkRepository.countByDocument(doc) > 0
                    && !needsEmbeddingRepair;
            if (contentUnchanged) {
                return doc;
            }
            doc.setVersion(doc.getVersion() + 1);
        } else {
            doc = new KnowledgeDocument();
            doc.setSlug(cleanSlug);
            doc.setVersion(1);
        }

        doc.setTitle(normalizedTitle);
        doc.setCategory(normalizedCategory);
        doc.setSourceType(normalizedSourceType);
        doc.setSourceUrl(normalizedSourceUrl);
        doc.setContent(normalizedContent);
        doc.setContentHash(newHash);
        doc.setActive(true);
        doc.setUpdatedBy(actorEmail);

        KnowledgeDocument saved = documentRepository.save(doc);

        // Replace existing chunks atomically so outdated knowledge never persists
        chunkRepository.deleteByDocument(saved);
        chunkRepository.flush();

        List<String> chunkTexts = textChunker.chunk(normalizedContent);
        int embeddedCount = 0;
        for (int i = 0; i < chunkTexts.size(); i++) {
            String chunkText = chunkTexts.get(i);
            KnowledgeChunk chunk = new KnowledgeChunk();
            chunk.setDocument(saved);
            chunk.setChunkIndex(i);
            chunk.setChunkText(chunkText);
            chunk.setTokenEstimate(textChunker.estimateTokens(chunkText));

            Optional<float[]> vecOpt = embeddingService.embed(saved.getTitle() + "\n" + chunkText);
            if (vecOpt.isPresent()) {
                float[] vec = vecOpt.get();
                chunk.setEmbeddingJson(embeddingService.serializeVector(vec));
                chunk.setEmbeddingModel(embeddingService.getEmbeddingModel());
                chunk.setEmbeddingDim(vec.length);
                embeddedCount++;
            } else {
                chunk.setEmbeddingDim(0);
            }
            chunkRepository.save(chunk);
        }

        invalidateCacheAfterCommit();

        if (adminActor != null) {
            auditLogRepository.save(new AdminAuditLog(
                    adminActor.getId() != null ? adminActor.getId() : 0L,
                    actorEmail,
                    isUpdate ? "KNOWLEDGE_DOC_UPDATE" : "KNOWLEDGE_DOC_CREATE",
                    saved.getId(),
                    saved.getSlug(),
                    "Ingested knowledge document '" + saved.getTitle() + "' v" + saved.getVersion()
                            + " (" + chunkTexts.size() + " chunks, " + embeddedCount + " embedded)"
            ));
        }

        logger.info("[RAG_INGEST] {} document slug='{}' v{} ({} chunks, {} embedded)",
                isUpdate ? "Updated" : "Ingested", saved.getSlug(), saved.getVersion(), chunkTexts.size(), embeddedCount);
        return saved;
    }

    @Transactional
    public void deactivateDocument(Long id, User adminActor) {
        KnowledgeDocument doc = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Knowledge document not found: " + id));
        doc.setActive(false);
        doc.setUpdatedBy(adminActor != null ? adminActor.getEmail() : "system");
        documentRepository.save(doc);
        invalidateCacheAfterCommit();
        recordAdminAudit(adminActor, "KNOWLEDGE_DOC_DEACTIVATE", doc, "Deactivated knowledge document: " + doc.getTitle());
    }

    @Transactional
    public void deleteDocument(Long id, User adminActor) {
        KnowledgeDocument doc = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Knowledge document not found: " + id));
        chunkRepository.deleteByDocument(doc);
        documentRepository.delete(doc);
        invalidateCacheAfterCommit();
        recordAdminAudit(adminActor, "KNOWLEDGE_DOC_DELETE", doc, "Deleted knowledge document: " + doc.getTitle());
    }

    private void invalidateCacheAfterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    retrievalService.invalidateCache();
                }
            });
        } else {
            retrievalService.invalidateCache();
        }
    }

    @Transactional(readOnly = true)
    public List<KnowledgeDocument> listAllDocuments() {
        return documentRepository.findAllByOrderByUpdatedAtDesc();
    }

    private void recordAdminAudit(User adminActor, String action, KnowledgeDocument doc, String details) {
        if (adminActor == null) return;
        auditLogRepository.save(new AdminAuditLog(
                adminActor.getId() != null ? adminActor.getId() : 0L,
                adminActor.getEmail() != null ? adminActor.getEmail() : "system",
                action,
                doc.getId(),
                doc.getSlug(),
                details
        ));
    }

    private String normalizeSlug(String slug) {
        if (slug == null) return "";
        return slug.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "-");
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
