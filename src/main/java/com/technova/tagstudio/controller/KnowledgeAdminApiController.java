package com.technova.tagstudio.controller;

import com.technova.tagstudio.dto.KnowledgeDocumentDTO;
import com.technova.tagstudio.model.KnowledgeDocument;
import com.technova.tagstudio.model.User;
import com.technova.tagstudio.repository.KnowledgeChunkRepository;
import com.technova.tagstudio.repository.UserRepository;
import com.technova.tagstudio.service.KnowledgeIngestionService;
import com.technova.tagstudio.service.KnowledgeRetrievalService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RBAC-protected Administrator REST API for managing Studio AI's RAG knowledge base
 * without modifying application source code.
 */
@RestController
@RequestMapping("/api/admin/knowledge")
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class KnowledgeAdminApiController {

    private final KnowledgeIngestionService ingestionService;
    private final KnowledgeRetrievalService retrievalService;
    private final KnowledgeChunkRepository chunkRepository;
    private final UserRepository userRepository;

    public KnowledgeAdminApiController(KnowledgeIngestionService ingestionService,
                                       KnowledgeRetrievalService retrievalService,
                                       KnowledgeChunkRepository chunkRepository,
                                       UserRepository userRepository) {
        this.ingestionService = ingestionService;
        this.retrievalService = retrievalService;
        this.chunkRepository = chunkRepository;
        this.userRepository = userRepository;
    }

    @GetMapping
    public ResponseEntity<List<KnowledgeDocumentDTO.View>> listDocuments() {
        List<KnowledgeDocument> documents = ingestionService.listAllDocuments();
        if (documents.isEmpty()) {
            return ResponseEntity.ok(List.of());
        }
        Map<Long, Long> chunkCountsByDocId = new HashMap<>();
        for (Object[] row : chunkRepository.countChunksGroupedByDocumentId()) {
            if (row != null && row.length >= 2 && row[0] instanceof Number id && row[1] instanceof Number cnt) {
                chunkCountsByDocId.put(id.longValue(), cnt.longValue());
            }
        }
        List<KnowledgeDocumentDTO.View> views = documents.stream()
                .map(doc -> KnowledgeDocumentDTO.View.from(doc, chunkCountsByDocId.getOrDefault(doc.getId(), 0L)))
                .toList();
        return ResponseEntity.ok(views);
    }

    @PostMapping
    public ResponseEntity<KnowledgeDocumentDTO.View> ingestOrUpdateDocument(
            @Valid @RequestBody KnowledgeDocumentDTO.Request request,
            Authentication authentication) {
        User admin = resolveAdmin(authentication);
        KnowledgeDocument saved = ingestionService.ingestOrUpdate(
                request.slug(),
                request.title(),
                request.category(),
                request.sourceType(),
                request.sourceUrl(),
                request.content(),
                admin
        );
        long chunks = chunkRepository.countByDocument(saved);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(KnowledgeDocumentDTO.View.from(saved, chunks));
    }

    @PostMapping("/{id}/deactivate")
    public ResponseEntity<Map<String, String>> deactivateDocument(@PathVariable("id") Long id,
                                                                  Authentication authentication) {
        ingestionService.deactivateDocument(id, resolveAdmin(authentication));
        return ResponseEntity.ok(Map.of("status", "deactivated", "message", "Knowledge document deactivated."));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteDocument(@PathVariable("id") Long id,
                                                              Authentication authentication) {
        ingestionService.deleteDocument(id, resolveAdmin(authentication));
        return ResponseEntity.ok(Map.of("status", "deleted", "message", "Knowledge document deleted."));
    }

    @GetMapping("/search")
    public ResponseEntity<List<KnowledgeRetrievalService.RetrievedChunk>> testRetrieval(
            @RequestParam("q") String query,
            @RequestParam(value = "topK", defaultValue = "3") int topK) {
        int safeTopK = Math.max(1, Math.min(topK, 10));
        return ResponseEntity.ok(retrievalService.retrieve(query, safeTopK));
    }

    private User resolveAdmin(Authentication authentication) {
        if (authentication == null) return null;
        return userRepository.findByEmailIgnoreCase(authentication.getName()).orElse(null);
    }
}
