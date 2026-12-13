package com.technova.tagstudio.service;

import com.technova.tagstudio.model.KnowledgeChunk;
import com.technova.tagstudio.model.KnowledgeSourceType;
import com.technova.tagstudio.repository.KnowledgeChunkRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Hybrid RAG retrieval engine:
 * - Primary: Exact cosine similarity over Gemini embeddings stored in SQL Server (cached in memory).
 * - Fallback: Normalized lexical keyword + heading relevance scoring when offline or unembedded.
 */
@Service
public class KnowledgeRetrievalService {

    private static final Pattern NON_WORD = Pattern.compile("[^a-z0-9]+");
    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "your", "have", "what", "how",
            "are", "can", "you", "does", "about", "into", "more", "best", "should", "when", "why",
            "where", "which", "their", "they", "them", "will", "would", "could", "make", "get"
    );

    private final KnowledgeChunkRepository chunkRepository;
    private final GeminiEmbeddingService embeddingService;

    @Value("${app.studio-ai.rag.top-k:3}")
    private int defaultTopK;

    @Value("${app.studio-ai.rag.min-semantic-score:0.45}")
    private double minSemanticScore;

    @Value("${app.studio-ai.rag.min-lexical-score:0.15}")
    private double minLexicalScore;

    @Value("${app.studio-ai.rag.cache-ttl-seconds:60}")
    private long cacheTtlSeconds = 60L;

    private final Object cacheLock = new Object();
    private long cacheGeneration = 0L;
    private volatile CacheSnapshot cachedSnapshot = null;

    public KnowledgeRetrievalService(KnowledgeChunkRepository chunkRepository,
                                     GeminiEmbeddingService embeddingService) {
        this.chunkRepository = chunkRepository;
        this.embeddingService = embeddingService;
    }

    public void invalidateCache() {
        synchronized (cacheLock) {
            cacheGeneration++;
            cachedSnapshot = null;
        }
    }

    public List<RetrievedChunk> retrieve(String query) {
        return retrieve(query, defaultTopK);
    }

    public List<RetrievedChunk> retrieve(String query, int topK) {
        if (query == null || query.isBlank() || topK <= 0) {
            return List.of();
        }

        List<IndexedChunk> index = getOrLoadIndex();
        if (index.isEmpty()) {
            return List.of();
        }

        Set<String> queryTokens = tokenize(query);
        Optional<float[]> queryVecOpt = embeddingService.embed(query);
        float[] queryVec = queryVecOpt.orElse(null);
        String activeEmbeddingModel = embeddingService.getEmbeddingModel();

        List<RetrievedChunk> scored = new ArrayList<>();
        for (IndexedChunk ic : index) {
            double lexical = computeLexicalScore(queryTokens, ic.tokens, ic.titleTokens);
            boolean modelMatches = activeEmbeddingModel != null
                    && !activeEmbeddingModel.isBlank()
                    && ic.embeddingModel != null
                    && activeEmbeddingModel.equalsIgnoreCase(ic.embeddingModel);
            boolean canUseSemantic = (queryVec != null
                    && ic.vector != null
                    && queryVec.length == ic.vector.length
                    && modelMatches);

            double finalScore;
            String mode;
            if (canUseSemantic) {
                double cosine = Math.max(0.0, GeminiEmbeddingService.cosineSimilarity(queryVec, ic.vector));
                // Boost official YouTube guidance slightly when semantic relevance is strong
                double authorityBoost = (ic.sourceType == KnowledgeSourceType.OFFICIAL_YOUTUBE_GUIDANCE) ? 0.02 : 0.0;
                finalScore = (0.78 * cosine) + (0.22 * lexical) + authorityBoost;
                mode = "SEMANTIC_HYBRID";
                if (cosine < minSemanticScore && lexical < minLexicalScore) {
                    continue;
                }
            } else {
                double authorityBoost = (ic.sourceType == KnowledgeSourceType.OFFICIAL_YOUTUBE_GUIDANCE && lexical > 0) ? 0.03 : 0.0;
                double lexicalContribution = (queryVec != null) ? (0.22 * lexical) : lexical;
                finalScore = lexicalContribution + authorityBoost;
                mode = "LEXICAL_FALLBACK";
                if (lexical < minLexicalScore) {
                    continue;
                }
            }

            scored.add(new RetrievedChunk(
                    ic.documentId,
                    ic.slug,
                    ic.title,
                    ic.category,
                    ic.sourceType,
                    ic.sourceUrl,
                    ic.chunkText,
                    finalScore,
                    mode
            ));
        }

        scored.sort(Comparator.comparingDouble(RetrievedChunk::score).reversed());

        // Deduplicate by documentId first so topK surfaces diverse top-matching documents
        List<RetrievedChunk> diverse = new ArrayList<>();
        Set<Long> seenDocIds = new HashSet<>();
        for (RetrievedChunk candidate : scored) {
            if (seenDocIds.add(candidate.documentId())) {
                diverse.add(candidate);
                if (diverse.size() >= topK) {
                    return diverse;
                }
            }
        }
        return diverse;
    }

    private List<IndexedChunk> getOrLoadIndex() {
        long now = System.nanoTime();
        CacheSnapshot local = cachedSnapshot;
        if (local != null && now < local.expiresAtNanos()) {
            return local.chunks();
        }

        List<IndexedChunk> latestBuilt = List.of();
        for (int attempt = 0; attempt < 2; attempt++) {
            long genBeforeLoad;
            synchronized (cacheLock) {
                now = System.nanoTime();
                local = cachedSnapshot;
                if (local != null && now < local.expiresAtNanos()) {
                    return local.chunks();
                }
                genBeforeLoad = cacheGeneration;
            }

            latestBuilt = loadActiveChunksFromDatabase();

            synchronized (cacheLock) {
                if (cacheGeneration == genBeforeLoad) {
                    long ttlNanos = Math.max(1L, cacheTtlSeconds) * 1_000_000_000L;
                    cachedSnapshot = new CacheSnapshot(latestBuilt, genBeforeLoad, System.nanoTime() + ttlNanos);
                    return latestBuilt;
                }
                // Generation changed during DB load (mutation invalidated cache): do not publish obsolete chunks
            }
        }
        return latestBuilt;
    }

    private List<IndexedChunk> loadActiveChunksFromDatabase() {
        List<KnowledgeChunk> activeChunks = chunkRepository.findAllActiveWithDocument();
        List<IndexedChunk> built = new ArrayList<>(activeChunks.size());
        for (KnowledgeChunk c : activeChunks) {
            float[] vec = embeddingService.deserializeVector(c.getEmbeddingJson());
            built.add(new IndexedChunk(
                    c.getDocument().getId(),
                    c.getDocument().getSlug(),
                    c.getDocument().getTitle(),
                    c.getDocument().getCategory(),
                    c.getDocument().getSourceType(),
                    c.getDocument().getSourceUrl(),
                    c.getChunkText(),
                    vec,
                    c.getEmbeddingModel(),
                    tokenize(c.getChunkText()),
                    tokenize(c.getDocument().getTitle() + " " + c.getDocument().getCategory())
            ));
        }
        return Collections.unmodifiableList(built);
    }

    private Set<String> tokenize(String text) {
        if (text == null || text.isBlank()) return Set.of();
        String[] parts = NON_WORD.split(text.toLowerCase(Locale.ROOT));
        Set<String> tokens = new HashSet<>();
        for (String p : parts) {
            if (p.length() >= 3 && !STOP_WORDS.contains(p)) {
                tokens.add(p);
                // Lightweight morphological normalization for common creator/SEO terms
                if (p.endsWith("s") && p.length() > 4) {
                    tokens.add(p.substring(0, p.length() - 1));
                }
                if (p.endsWith("ing") && p.length() > 6) {
                    tokens.add(p.substring(0, p.length() - 3));
                }
                if (p.equals("growth") || p.equals("growing")) {
                    tokens.add("grow");
                }
            }
        }
        return tokens;
    }

    private double computeLexicalScore(Set<String> queryTokens, Set<String> chunkTokens, Set<String> titleTokens) {
        if (queryTokens.isEmpty() || chunkTokens.isEmpty()) return 0.0;
        int bodyHits = 0;
        int titleHits = 0;
        for (String qt : queryTokens) {
            if (chunkTokens.contains(qt)) bodyHits++;
            if (titleTokens.contains(qt)) titleHits++;
        }
        if (bodyHits == 0 && titleHits == 0) return 0.0;
        double bodyRatio = (double) bodyHits / queryTokens.size();
        double titleRatio = (double) titleHits / queryTokens.size();
        return Math.min(1.0, (0.65 * bodyRatio) + (0.35 * titleRatio));
    }

    private record CacheSnapshot(
            List<IndexedChunk> chunks,
            long generation,
            long expiresAtNanos
    ) {}

    private record IndexedChunk(
            Long documentId,
            String slug,
            String title,
            String category,
            KnowledgeSourceType sourceType,
            String sourceUrl,
            String chunkText,
            float[] vector,
            String embeddingModel,
            Set<String> tokens,
            Set<String> titleTokens
    ) {}

    public record RetrievedChunk(
            Long documentId,
            String slug,
            String title,
            String category,
            KnowledgeSourceType sourceType,
            String sourceUrl,
            String chunkText,
            double score,
            String retrievalMode
    ) {}
}
