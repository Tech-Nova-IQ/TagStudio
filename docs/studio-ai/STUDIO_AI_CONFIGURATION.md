# Studio AI — Configuration Reference

All sensitive credentials (API keys and database passwords) are strictly environment-variable driven and never hardcoded in source files or logged.

## Environment Variables & Application Properties

| Environment Variable | Spring Property | Default | Description |
|---|---|---|---|
| `GEMINI_API_KEY` | `gemini.api.key` | *(empty)* | Google Gemini API key (used for both chat completions and `gemini-embedding-001`) |
| `GEMINI_MODEL` | `gemini.model` | `gemini-3.5-flash-lite` | Chat completion model ID (configurable without code changes) |
| `GEMINI_MAX_TOKENS` | `gemini.max-tokens` | `1024` | Max output tokens per Studio AI response (clamped `1..4096`) |
| `GEMINI_EMBEDDING_MODEL` | `gemini.embedding.model` | `gemini-embedding-001` | Embedding model ID for RAG vector generation |
| `STUDIO_AI_SEED_KB` | `app.studio-ai.knowledge.seed-on-startup` | `true` | Enables idempotent startup seeding of the 7 curated YouTube SEO docs |
| `STUDIO_AI_EMBEDDINGS_ENABLED` | `app.studio-ai.rag.embeddings-enabled` | `true` | Enables live Gemini embedding generation (`false` in isolated offline tests) |
| `STUDIO_AI_RAG_TOP_K` | `app.studio-ai.rag.top-k` | `3` | Maximum distinct knowledge documents injected per prompt |
| `RATE_LIMIT_ENABLED` | `app.rate-limit.enabled` | `true` | Toggles per-IP API rate limiting (`ApiRateLimitFilter`) |
| `RATE_LIMIT_CHAT_PER_MIN` | `app.rate-limit.chat-per-minute` | `30` | Max `/api/chat` requests per IP per minute |
| `DB_URL` | `spring.datasource.url` | *(required at runtime)* | SQL Server JDBC URL for `TechNovaTagStudio` |
| `DB_USERNAME` | `spring.datasource.username` | *(required at runtime)* | Least-privilege SQL login (`tagstudio_app`) |
| `DB_PASSWORD` | `spring.datasource.password` | *(required at runtime)* | SQL login password |

## Security Controls Summary
- **API Key Hygiene:** Sent exclusively via `Authorization: Bearer` header; Windows registry fallback is cached once with closed streams; never printed in logs or error DTOs.
- **Prompt Injection Defense:** Client message roles are strictly allowlisted (`user` / `assistant`); retrieved RAG context is isolated inside `<REFERENCE_KNOWLEDGE>` delimiters with explicit data-only instructions.
- **Knowledge Admin RBAC:** `/api/admin/knowledge/**` requires `ROLE_ADMIN`, valid CSRF token on mutations, `@Valid` payload validation, and persists every mutation to `dbo.admin_audit_logs`.
- **Frontend XSS Safety:** Studio AI replies render strictly via `textContent` with `white-space: pre-wrap` (no `innerHTML`).
