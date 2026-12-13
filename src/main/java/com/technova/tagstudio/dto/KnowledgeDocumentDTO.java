package com.technova.tagstudio.dto;

import com.technova.tagstudio.model.KnowledgeDocument;
import com.technova.tagstudio.model.KnowledgeSourceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public class KnowledgeDocumentDTO {

    public record Request(
            @NotBlank(message = "Slug is required")
            @Size(min = 2, max = 120)
            String slug,

            @NotBlank(message = "Title is required")
            @Size(min = 3, max = 200)
            String title,

            @NotBlank(message = "Category is required")
            @Size(max = 80)
            String category,

            @NotNull(message = "Source type is required")
            KnowledgeSourceType sourceType,

            @Size(max = 500)
            String sourceUrl,

            @NotBlank(message = "Content is required")
            @Size(min = 20, max = 60000)
            String content
    ) {}

    public record View(
            Long id,
            String slug,
            String title,
            String category,
            KnowledgeSourceType sourceType,
            String sourceUrl,
            int version,
            boolean active,
            long chunkCount,
            LocalDateTime updatedAt,
            String updatedBy
    ) {
        public static View from(KnowledgeDocument doc, long chunkCount) {
            return new View(
                    doc.getId(),
                    doc.getSlug(),
                    doc.getTitle(),
                    doc.getCategory(),
                    doc.getSourceType(),
                    doc.getSourceUrl(),
                    doc.getVersion(),
                    doc.isActive(),
                    chunkCount,
                    doc.getUpdatedAt(),
                    doc.getUpdatedBy()
            );
        }
    }
}
