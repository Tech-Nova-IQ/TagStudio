# Studio AI — YouTube SEO Knowledge Base Guide

## 1. Curated Seed Corpus (`src/main/resources/knowledge/`)

On startup (`app.studio-ai.knowledge.seed-on-startup=true`), `KnowledgeBaseSeeder` idempotently verifies 7 curated, non-fabricated Markdown reference documents covering all 14 YouTube SEO Expert domains:

| # | Slug | Source Type | Domains Covered |
|---:|---|---|---|
| 1 | `youtube-seo-and-discovery` | `OFFICIAL_YOUTUBE_GUIDANCE` | YouTube SEO fundamentals, Search & Discovery (Relevance, Engagement, Quality; Home/Suggested/Search) |
| 2 | `keyword-research-and-search-intent` | `SEO_BEST_PRACTICE` | Keyword research, search intent (tutorial, troubleshooting, comparison, conceptual), long-tail queries, competitor & niche research |
| 3 | `titles-descriptions-and-metadata` | `OFFICIAL_YOUTUBE_GUIDANCE` | Title optimization (<100 chars, front-loading), description optimization (above-the-fold hook, chapters/timestamps, CTAs, anti-stuffing) |
| 4 | `hashtags-and-tags-strategy` | `OFFICIAL_YOUTUBE_GUIDANCE` | Hashtag policy limits (3–8 recommended, >60 ignored), video tags minimal official discovery role & misspelling use cases |
| 5 | `youtube-shorts-seo` | `SEO_BEST_PRACTICE` | Shorts SEO, 0–3s visual/verbal hooks, viewed-vs-swiped-away, loopability, `\u200B` spacing, Related Video bridging |
| 6 | `retention-engagement-and-analytics` | `OFFICIAL_YOUTUBE_GUIDANCE` | Audience retention (first 30s, spikes/dips), engagement signals, CTR + impressions interpretation, AVD, returning viewers |
| 7 | `content-planning-and-channel-growth` | `SEO_BEST_PRACTICE` | Video structure, content calendars, repeatable pillars, playlists/binge sessions, sustainable channel growth |

## 2. Managing Knowledge Without Modifying Source Code

Administrators (`ROLE_ADMIN`) can add, update, deactivate, delete, and search knowledge documents dynamically via `/api/admin/knowledge/**` (CSRF-protected and recorded in `dbo.admin_audit_logs`):

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/api/admin/knowledge` | List all knowledge documents, versions, active status, and chunk counts |
| `POST` | `/api/admin/knowledge` | Ingest a new document or update an existing slug (auto-increments version, replaces chunks, re-embeds, refreshes RAG cache) |
| `POST` | `/api/admin/knowledge/{id}/deactivate` | Soft-disable a document so it is excluded from RAG retrieval |
| `DELETE` | `/api/admin/knowledge/{id}` | Permanently delete a document and cascade-delete its chunks |
| `GET` | `/api/admin/knowledge/search?q=<query>&topK=3` | Preview live RAG retrieval scores and matched chunks |

### Example Admin Document Update (`POST /api/admin/knowledge`)
```json
{
  "slug": "youtube-shorts-seo",
  "title": "YouTube Shorts SEO & Optimization (Updated)",
  "category": "shorts-seo",
  "sourceType": "SEO_BEST_PRACTICE",
  "sourceUrl": "",
  "content": "# Updated Shorts Guidance\n\nFocus on frame-one clarity and Related Video linking..."
}
```
Updating an existing `slug` atomically deletes old chunks in `dbo.knowledge_chunks`, re-chunks and re-embeds the new text, increments `version`, invalidates the in-memory retrieval index, and logs `KNOWLEDGE_DOC_UPDATE` to `dbo.admin_audit_logs`.
