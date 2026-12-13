# Studio AI — Testing & Verification Guide

## 1. Running the Automated Test Suite (Isolated In-Memory H2)

All automated tests run strictly against isolated in-memory H2 (`src/test/resources/application.properties`), with `gemini.api.key=` empty and `app.studio-ai.rag.embeddings-enabled=false` so tests never touch SQL Server, persistent `data/tagstudio.mv.db`, or paid live Gemini endpoints.

```powershell
# Run Phase 8 Studio AI, RAG & Security suite
.\mvnw.cmd -Dtest=StudioAiRagAndAssistantTest test

# Run full project test suite (60 tests across 5 test classes)
.\mvnw.cmd test
```

## 2. Test Coverage Breakdown

| Test Suite | Tests | Scope Verified |
|---|:---:|---|
| `StudioAiRagAndAssistantTest` | `12` | Curated 14-topic SEO corpus seeding & retrieval, 8-intent classification, read-only `CreatorAssistantService` integration with frozen `TagGeneratorService` & `YoutubeActivityService`, `TextChunker`, mocked `GeminiEmbeddingService` + cosine similarity, atomic doc update chunk replacement, empty-KB fallback on irrelevant queries, mocked end-to-end RAG + workspace context injection & `sources` attribution, prompt/role injection downgrade, API key non-leakage (`OutputCaptureExtension`), `/api/admin/knowledge/**` 401/403 RBAC + CSRF + validation + audit logs |
| `RestApiIntegrationTest` | `7` | Phase 7 Auth, Password Reset, User/Admin REST APIs, CSRF, 409 Conflict, 429 Rate Limit, SQL Server config & `.sql`/`.bak` deliverables |
| `CriticalRemediationTest` | `14` | Phase 6 Critical fixes C1–C7 (isolated DB, admin bootstrap hardening, `GlobalExceptionHandler` security propagation, token log redaction, valid configurable Gemini model, safe chat DOM rendering, Prompt tab `cleanTopic`) |
| `ChatServiceTest` | `17` | Clean titles, CTA injection, Shorts `\u200B` spacing, 9-part description SEO quality, Gemini HTTP error categorization |
| `AuthAndAdminIntegrationTest` | `10` | Registration, SHA-256 verification tokens, expiry/single-use, RBAC, last-admin safeguards, audit logs |
| **Total** | **60** | **60/60 passing (`0` failures, `0` errors)** |

## 3. Live SQL Server 2022 & Gemini Smoke Verification
1. Flyway migrated `TechNovaTagStudio` cleanly to schema version `2` (`V2__studio_ai_knowledge_base.sql`).
2. Hibernate `ddl-auto=validate` validated all 6 JPA entities against SQL Server 2022.
3. `KnowledgeBaseSeeder` persisted 7 active documents and 27 chunks — all 27 embedded with 3072-dim `gemini-embedding-001` vectors.
4. Live `POST http://localhost:8081/api/chat` verified both SEO Expert (`SEO_EXPERT_EXPLANATION`) and Creator Assistant (`SHORTS_OPTIMIZATION`) responses with grounded `sources` attribution.
