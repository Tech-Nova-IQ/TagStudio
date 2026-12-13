---
phase: 8
plan: 1
wave: 1
status: IN_PROGRESS
approved_at: 2026-12-13T21:35:58+05:30
depends_on: [7]
protected_files:
  - src/main/java/com/technova/tagstudio/service/TagGeneratorService.java
  - data/tagstudio.mv.db
deliverables:
  - src/main/resources/db/migration/V2__studio_ai_knowledge_base.sql
  - src/main/resources/knowledge/*.md
  - docs/studio-ai/STUDIO_AI_ARCHITECTURE.md
  - docs/studio-ai/STUDIO_AI_KNOWLEDGE_BASE.md
  - docs/studio-ai/STUDIO_AI_RAG_SETUP.md
  - docs/studio-ai/STUDIO_AI_CONFIGURATION.md
  - docs/studio-ai/STUDIO_AI_TESTING.md

must_haves:
  truths:
    - "Studio AI acts as both a YouTube SEO Expert (14 topics) and an AI Creator Assistant (12 workflows)"
    - "RAG pipeline performs document ingestion, text chunking, Gemini embedding generation (gemini-embedding-001), SQL Server storage, semantic cosine retrieval (+ lexical fallback), and grounded context injection"
    - "Administrators can create, update, deactivate, and delete knowledge documents via /api/admin/knowledge/** (ROLE_ADMIN + CSRF + AdminAuditLog) without modifying source code"
    - "Studio AI integrates read-only with frozen TagGeneratorService and YoutubeActivityService when users request metadata/tags/topic analysis"
    - "Prompt injection protection (strict role allowlist, context isolation), input validation, XSS safety, and zero API key leaks are enforced"
    - "Existing UI design, layout, theme, and TagGeneratorService.java remain untouched"
    - "All SEO, Creator Assistant, RAG, Security, and Regression tests pass on isolated in-memory H2, and live SQL Server 2022 validates V2 migration cleanly"
---

# Plan 8.1: Studio AI – YouTube SEO Expert and AI Creator Assistant

<objective>
Transform TechNova Tag Studio's Studio AI chatbot into an intelligent YouTube SEO Expert and AI Creator Assistant backed by a SQL Server 2022 + Gemini Embeddings RAG architecture, read-only integration with frozen TagGeneratorService and YoutubeActivityService, admin-managed knowledge base APIs, hardened prompt security, and full empirical verification.
</objective>

<subphases>
- 8.1: Register GSD Phase 8 & create Flyway V2 schema + Knowledge models/repositories
- 8.2: Intent classification & hardened expert system instructions
- 8.3: Curated 14-topic YouTube SEO knowledge base corpus & startup seeder
- 8.4: RAG pipeline (TextChunker, GeminiEmbeddingService, KnowledgeIngestionService, KnowledgeRetrievalService) & Admin Knowledge API
- 8.5: Read-only CreatorAssistantService integration with frozen TagGeneratorService & YoutubeActivityService
- 8.6: ChatService orchestration (RAG grounding, intent playbooks, sources attribution, cached API key lookup, configurable max_tokens)
- 8.7: Comprehensive tests (SEO, Creator, RAG, Security, Regression) + live SQL Server V2 validation
- 8.8: 5 Studio AI documentation guides + GSD Phase 8 closure
</subphases>
