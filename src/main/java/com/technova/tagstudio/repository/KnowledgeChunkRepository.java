package com.technova.tagstudio.repository;

import com.technova.tagstudio.model.KnowledgeChunk;
import com.technova.tagstudio.model.KnowledgeDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunk, Long> {

    @Query("SELECT c FROM KnowledgeChunk c JOIN FETCH c.document d WHERE d.active = true ORDER BY d.id, c.chunkIndex")
    List<KnowledgeChunk> findAllActiveWithDocument();

    List<KnowledgeChunk> findByDocumentOrderByChunkIndexAsc(KnowledgeDocument document);

    @Transactional
    void deleteByDocument(KnowledgeDocument document);

    long countByDocument(KnowledgeDocument document);

    @Query("SELECT c.document.id, COUNT(c) FROM KnowledgeChunk c GROUP BY c.document.id")
    List<Object[]> countChunksGroupedByDocumentId();

    long countByDocumentAndEmbeddingDim(KnowledgeDocument document, int embeddingDim);
}
