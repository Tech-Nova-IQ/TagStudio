package com.technova.tagstudio.repository;

import com.technova.tagstudio.model.KnowledgeDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocument, Long> {
    Optional<KnowledgeDocument> findBySlugIgnoreCase(String slug);
    List<KnowledgeDocument> findByActiveTrueOrderByUpdatedAtDesc();
    List<KnowledgeDocument> findAllByOrderByUpdatedAtDesc();
    long countByActiveTrue();
}
