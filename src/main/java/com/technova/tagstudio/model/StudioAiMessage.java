package com.technova.tagstudio.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "studio_ai_messages", indexes = {
        @Index(name = "idx_sai_msg_conv_created", columnList = "conversation_id, created_at")
})
public class StudioAiMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    private StudioAiConversation conversation;

    @Column(nullable = false, length = 20)
    private String role;

    @Column(nullable = false, length = 100000)
    private String content;

    @Column(length = 60)
    private String intent;

    @Column(name = "model_used", length = 80)
    private String modelUsed;

    @Column(name = "rag_sources_json", length = 2000)
    private String ragSourcesJson;

    @Column(name = "rag_retrieval_mode", length = 40)
    private String ragRetrievalMode;

    @Column(name = "rag_chunk_count", nullable = false)
    private int ragChunkCount = 0;

    @Column(name = "latency_ms")
    private Long latencyMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public StudioAiConversation getConversation() { return conversation; }
    public void setConversation(StudioAiConversation conversation) { this.conversation = conversation; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public String getIntent() { return intent; }
    public void setIntent(String intent) { this.intent = intent; }

    public String getModelUsed() { return modelUsed; }
    public void setModelUsed(String modelUsed) { this.modelUsed = modelUsed; }

    public String getRagSourcesJson() { return ragSourcesJson; }
    public void setRagSourcesJson(String ragSourcesJson) { this.ragSourcesJson = ragSourcesJson; }

    public String getRagRetrievalMode() { return ragRetrievalMode; }
    public void setRagRetrievalMode(String ragRetrievalMode) { this.ragRetrievalMode = ragRetrievalMode; }

    public int getRagChunkCount() { return ragChunkCount; }
    public void setRagChunkCount(int ragChunkCount) { this.ragChunkCount = ragChunkCount; }

    public Long getLatencyMs() { return latencyMs; }
    public void setLatencyMs(Long latencyMs) { this.latencyMs = latencyMs; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
