# Studio AI — RAG Setup & Vector Storage Guide

## 1. Database Schema (Flyway Migration `V2`)

`src/main/resources/db/migration/V2__studio_ai_knowledge_base.sql` adds two tables to Microsoft SQL Server (`TechNovaTagStudio`):

- **`dbo.knowledge_documents`**: Stores canonical document metadata (`slug` unique, `title`, `category`, `source_type`, `source_url`, `content` `NVARCHAR(MAX)`, `content_hash` SHA-256, `version`, `active`, `created_at`, `updated_at`, `updated_by`).
- **`dbo.knowledge_chunks`**: Stores chunked text and vector embeddings (`document_id` FK with `ON DELETE CASCADE`, `chunk_index`, `chunk_text` `NVARCHAR(MAX)`, `embedding_json` `NVARCHAR(MAX)`, `embedding_model`, `embedding_dim`, `token_estimate`, `created_at`).

Flyway automatically applies `V2` on startup; Hibernate validates all entities with `spring.jpa.hibernate.ddl-auto=validate`.

## 2. Why SQL Server 2022 + In-JVM Cosine Similarity?

- SQL Server 2022 (`16.x`) predates SQL Server 2025's native `VECTOR(n)` datatype.
- Storing L2-normalized `float[]` embeddings in `NVARCHAR(MAX)` inside `TechNovaTagStudio` with an in-JVM cached cosine-similarity index requires **zero external vector databases**, **zero additional Maven dependencies**, preserves full ACID consistency with `knowledge_documents`, and runs seamlessly on both SQL Server 2022 and isolated in-memory H2 tests.

## 3. RAG Pipeline Stages

1. **Ingestion (`KnowledgeIngestionService`):** Normalizes newlines and defaults, computes SHA-256 `content_hash` (skipping redundant re-embedding when unchanged and all chunk vectors are already present), backfills missing chunk vectors (`embedding_dim = 0`) once `GEMINI_API_KEY` becomes available, and persists `KnowledgeDocument`.
2. **Chunking (`TextChunker`):** Heading-aware splitting (~700 chars target, ~120 chars overlap) preserving section context across boundaries.
3. **Embedding (`GeminiEmbeddingService`):** Calls Google's OpenAI-compatible embeddings endpoint using `gemini-embedding-001` (producing 3072-dim L2-normalized vectors) via `GEMINI_API_KEY`.
4. **Storage:** Saves chunks and normalized vector JSON into `dbo.knowledge_chunks`; invalidates retrieval cache.
5. **Hybrid Retrieval (`KnowledgeRetrievalService`):**
   - **Semantic Hybrid Mode (when embeddings present):** `0.78 * cosineSimilarity + 0.22 * lexicalOverlap` (+ `0.02` boost for `OFFICIAL_YOUTUBE_GUIDANCE`), filtered by minimum relevance threshold and deduplicated per document for diverse top-K results.
   - **Lexical Fallback Mode (offline / missing key):** Morphological token overlap with title/heading weighting so RAG continues working cleanly in offline tests or outages.
6. **Grounded Generation (`ChatService`):** Injects top-K chunks into `<REFERENCE_KNOWLEDGE>` with source title, type, and URL, and returns `intent` and `sources` in `ChatResponseDTO`. If no chunks meet threshold, instructs Gemini to state uncertainty honestly.

## 4. Important Distinction: RAG vs. Fine-Tuning

Ingesting or updating documents in the Knowledge Base provides **Retrieval-Augmented Generation (RAG)** context at inference time. It does **not** fine-tune or retrain Gemini's model weights.
