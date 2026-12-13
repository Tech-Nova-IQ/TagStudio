package com.technova.tagstudio.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "studio_ai_audit_logs", indexes = {
        @Index(name = "idx_sai_audit_user", columnList = "user_id, created_at"),
        @Index(name = "idx_sai_audit_created", columnList = "created_at")
})
public class StudioAiAuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "user_email", length = 180)
    private String userEmail;

    @Column(name = "conversation_id")
    private Long conversationId;

    @Column(nullable = false, length = 60)
    private String action;

    @Column(length = 60)
    private String intent;

    @Column(name = "model_used", length = 80)
    private String modelUsed;

    @Column(name = "rag_chunk_count", nullable = false)
    private int ragChunkCount = 0;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(length = 1000)
    private String details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getUserEmail() { return userEmail; }
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; }

    public Long getConversationId() { return conversationId; }
    public void setConversationId(Long conversationId) { this.conversationId = conversationId; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getIntent() { return intent; }
    public void setIntent(String intent) { this.intent = intent; }

    public String getModelUsed() { return modelUsed; }
    public void setModelUsed(String modelUsed) { this.modelUsed = modelUsed; }

    public int getRagChunkCount() { return ragChunkCount; }
    public void setRagChunkCount(int ragChunkCount) { this.ragChunkCount = ragChunkCount; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
