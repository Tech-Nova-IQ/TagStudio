# Studio AI — Microsoft SQL Server Persistence Design

## 1. Centralized Database & Connectivity

All persistent TechNova Tag Studio and Studio AI data is stored in the single centralized Microsoft SQL Server 2022+ database **`TechNovaTagStudio`**, accessed strictly from the Spring Boot backend via HikariCP (`TechNovaTagStudioPool`) and environment-driven least-privilege SQL Server Authentication (`DB_URL`, `DB_USERNAME=tagstudio_app`, `DB_PASSWORD`; never `sa`).

## 2. Controlled Flyway Schema Versions

| Version | Migration File | Tables Created |
|:---:|---|---|
| `V1` | `V1__init_schema.sql` | `dbo.users`, `dbo.email_verification_tokens`, `dbo.password_reset_tokens`, `dbo.admin_audit_logs` |
| `V2` | `V2__studio_ai_knowledge_base.sql` | `dbo.knowledge_documents`, `dbo.knowledge_chunks` (stores L2-normalized `3072`-dim `gemini-embedding-001` vectors) |
| `V3` | `V3__studio_ai_persistence.sql` | `dbo.studio_ai_conversations`, `dbo.studio_ai_messages`, `dbo.studio_ai_feedback`, `dbo.studio_ai_audit_logs` |

Hibernate runs strictly with `spring.jpa.hibernate.ddl-auto=validate`, `spring.jpa.open-in-view=false`, and `spring.jpa.properties.hibernate.use_nationalized_character_data=true`.

## 3. Studio AI Table & Entity Design

| SQL Server Table | JPA Entity & Repository | Purpose & Key Constraints |
|---|---|---|
| `dbo.knowledge_documents` | `KnowledgeDocument` / `KnowledgeDocumentRepository` | Versioned YouTube SEO reference docs (`UQ_kd_slug`, `CK_kd_source_type`, SHA-256 `content_hash`, `idx_kd_category_active`) |
| `dbo.knowledge_chunks` | `KnowledgeChunk` / `KnowledgeChunkRepository` | Heading-aware text chunks + `embedding_json` (`NVARCHAR(MAX)`), `embedding_model`, `embedding_dim` (`FK_kc_document ON DELETE CASCADE`, `idx_kc_document`) |
| `dbo.studio_ai_conversations` | `StudioAiConversation` / `StudioAiConversationRepository` | User-owned Studio AI conversation sessions (`FK_saic_user -> dbo.users(id) ON DELETE CASCADE`, `idx_sai_conv_user_updated`) |
| `dbo.studio_ai_messages` | `StudioAiMessage` / `StudioAiMessageRepository` | Ordered user prompts & Gemini replies with `intent`, `model_used`, `rag_sources_json`, `rag_retrieval_mode`, `rag_chunk_count`, `latency_ms` (`FK_saim_conversation ON DELETE CASCADE`, `CK_saim_role`) |
| `dbo.studio_ai_feedback` | `StudioAiFeedback` / `StudioAiFeedbackRepository` | User ratings (`-1..5`) & comments on assistant responses (`UQ_sai_feedback_msg_user`, `FK_saif_message ON DELETE CASCADE`, `FK_saif_user ON DELETE NO ACTION` avoiding SQL Server `Msg 1785` multiple cascade paths) |
| `dbo.studio_ai_audit_logs` | `StudioAiAuditLog` / `StudioAiAuditLogRepository` | AI usage, latency, RAG chunk count, error & deletion audit trail (`idx_sai_audit_user`, `idx_sai_audit_created`) |

## 4. User-Level Data Isolation & REST Endpoints

- `GET /api/chat/conversations` — Authenticated only (`401` JSON otherwise); returns exclusively conversations owned by the authenticated user.
- `GET /api/chat/conversations/{id}/messages` — Enforces `findByIdAndUserId(id, currentUser.id)`; cross-user IDs return `403 Forbidden`.
- `DELETE /api/chat/conversations/{id}` — Requires authentication + CSRF; enforces ownership; explicitly deletes child feedback & messages before deleting the conversation inside `@Transactional`.
- `POST /api/chat/messages/{messageId}/feedback` — Requires authentication + CSRF; enforces message ownership via `findByIdAndOwnerUserId` and accepts feedback only on `assistant` messages.
- `GET /api/chat/audit-logs` — Restricted strictly to `ROLE_ADMIN`.
- `POST /api/chat` — Accepts optional `conversationId` (validating ownership if authenticated); persists both `user` and `assistant` turns + RAG metadata + audit log and returns `conversationId` & `messageId` in `ChatResponseDTO`.
