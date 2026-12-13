# Studio AI — System Architecture

## 1. End-to-End Request Flow

```text
Browser (existing Studio AI chat widget — safe textContent rendering, Copy & Clear buttons)
   │  POST /api/chat  (ApiRateLimitFilter 30/min per IP, @Valid ChatRequestDTO)
   ▼
ChatApiController
   │
   ▼
ChatService (Orchestrator)
   ├──► IntentClassifierService
   │      Classifies user intent into 8 modes:
   │      SEO_EXPERT_EXPLANATION | METADATA_GENERATION | KEYWORD_TOPIC_ANALYSIS
   │      VIDEO_IDEAS_AND_HOOKS  | SHORTS_OPTIMIZATION | CONTENT_CALENDAR_PLANNING
   │      CHANNEL_GROWTH_STRATEGY | GENERAL_CONVERSATION
   ├──► KnowledgeRetrievalService (RAG)
   │      ├── GeminiEmbeddingService (gemini-embedding-001, 3072-dim normalized vectors)
   │      ├── SQL Server 2022 (dbo.knowledge_documents + dbo.knowledge_chunks)
   │      └── In-JVM Cosine Similarity (0.78) + Lexical Overlap (0.22) + Offline Lexical Fallback
   ├──► CreatorAssistantService (Read-Only Backend Integration)
   │      ├── TagGeneratorService (STRICTLY FROZEN — read-only delegation only)
   │      └── YoutubeActivityService (heuristic topic demand context)
   └──► Google Gemini Chat Completions API (gemini-3.5-flash-lite, configurable GEMINI_MODEL)
          └── Structured error handling (400/401/403/404/429/503) + 503 exponential backoff
```

## 2. Core Design Principles
- **Zero External Vector Infrastructure:** Embedding vectors are persisted directly in Microsoft SQL Server 2022 (`dbo.knowledge_chunks.embedding_json`) and indexed in JVM memory with generation-coordinated post-commit (`afterCommit`) invalidation on the mutating instance and bounded TTL refresh (`app.studio-ai.rag.cache-ttl-seconds`, default `60s`) so other application instances never serve stale chunks indefinitely. Works identically on SQL Server 2022 and isolated in-memory H2 tests with zero cloud lock-in.
- **No Duplicate Generators:** `CreatorAssistantService` invokes the frozen `TagGeneratorService` and `YoutubeActivityService` read-only whenever creators request metadata, tags, hashtags, or topic analysis.
- **Strict Prompt & XSS Security:**
  - Client message roles are strictly allowlisted (`user` / `assistant`; client `system` / `developer` roles are downgraded).
  - Retrieved RAG chunks and workspace engine context are isolated in `<REFERENCE_KNOWLEDGE>` and `<WORKSPACE_ENGINE_CONTEXT>` delimiters.
  - Frontend renders replies strictly via `textContent` with `white-space: pre-wrap` (zero `innerHTML`).
- **RAG vs. Model Fine-Tuning:** Updating documents in `dbo.knowledge_documents` dynamically re-chunks, re-embeds, and updates retrieved prompt context at query time. It does **not** retrain or modify Google Gemini's underlying model weights.
