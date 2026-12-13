---
phase: 9
plan: 1
wave: 1
status: IN_PROGRESS
approved_at: 2026-12-13T21:53:31+05:30
depends_on: [7, 8]
protected_files:
  - src/main/java/com/technova/tagstudio/service/TagGeneratorService.java
  - data/tagstudio.mv.db
deliverables:
  - src/main/resources/db/migration/V3__studio_ai_persistence.sql
  - database/backup/TechNovaTagStudio.sql
  - database/backup/TechNovaTagStudio.bak
  - docs/studio-ai/STUDIO_AI_SQL_SERVER.md
  - docs/studio-ai/STUDIO_AI_BACKUP_RESTORE.md

must_haves:
  truths:
    - "Flyway V3 creates studio_ai_conversations, studio_ai_messages, studio_ai_feedback, and studio_ai_audit_logs in SQL Server TechNovaTagStudio without duplicating knowledge_documents/knowledge_chunks"
    - "Hibernate ddl-auto=validate passes across all 10 JPA entities on SQL Server 2022"
    - "Authenticated Studio AI conversations, user messages, Gemini responses, RAG retrieval metadata, feedback ratings, and AI audit records persist across application restarts"
    - "Strict user-level ownership isolation prevents cross-user conversation, message, or feedback access (401/403/404)"
    - "database/backup/TechNovaTagStudio.bak is a genuine native SQL Server backup containing all V1+V2+V3 data, verified via RESTORE VERIFYONLY and full TechNovaTagStudio_RestoreTest parity check"
    - "TagGeneratorService.java and data/tagstudio.mv.db remain 100% untouched"
---

# Plan 9.1: Studio AI Full SQL Server Persistence, User Isolation & Verified Backup

<objective>
Complete mandatory SQL Server persistence for Studio AI conversations, messages, RAG retrieval metadata, user feedback ratings, and AI usage audit logs inside TechNovaTagStudio, enforce strict user-level data isolation and CSRF protection, verify restart survival on live SQL Server 2022, refresh and verify TechNovaTagStudio.sql/.bak, and complete all Studio AI SQL/Backup documentation.
</objective>
