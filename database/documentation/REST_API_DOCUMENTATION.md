# TechNova Tag Studio — REST API Documentation

All REST endpoints communicate in JSON (`application/json`), enforce centralized validation and exception handling (`GlobalExceptionHandler`), keep all database credentials strictly server-side, and return consistent HTTP status codes:

- `200 OK` / `201 Created`: Operation succeeded
- `400 Bad Request`: Validation error, malformed payload, or invalid/expired token
- `401 Unauthorized`: Unauthenticated request to a protected `/api/**` endpoint (JSON)
- `403 Forbidden`: Insufficient role (`ROLE_ADMIN` required), restricted account, or missing CSRF token (JSON)
- `409 Conflict`: Business rule violation (e.g., last active administrator safeguard)
- `429 Too Many Requests`: Per-IP rate limit exceeded (`Retry-After: 60`)

---

## 1. Authentication & Account APIs (`/api/auth`)

| Method | Endpoint | Auth | CSRF | Description |
|---|---|:---:|:---:|---|
| `GET` | `/api/auth/csrf` | Public | N/A | Returns CSRF `headerName`, `parameterName`, and `token` for authenticated mutations |
| `POST` | `/api/auth/register` | Public | No | Registers a new `ROLE_USER` (`PENDING_VERIFICATION`), hashes password with BCrypt, issues SHA-256 verification token. Returns `201 Created` (`UserProfileDTO`, no `passwordHash`). |
| `POST` | `/api/auth/login` | Public | No | Authenticates via Spring Security `AuthenticationManager`, establishes HTTP session (`JSESSIONID`), updates `lastLogin`. Returns `200`, `401`, or `403` (if unverified/locked/disabled). |
| `POST` | `/api/auth/logout` | Authenticated | **Yes** | Invalidates HTTP session and clears `SecurityContext`. |
| `GET` | `/api/auth/me` | Authenticated | N/A | Returns currently authenticated `UserProfileDTO`. |
| `POST` | `/api/auth/verify-email` | Public | No | Body: `{"token":"..."}`. Verifies single-use SHA-256 hashed token and activates account. |
| `POST` | `/api/auth/resend-verification` | Public | No | Body: `{"email":"..."}`. Rate-limited (2-minute cooldown) resend of verification token. |
| `POST` | `/api/auth/forgot-password` | Public | No | Body: `{"email":"..."}`. Issues SHA-256 hashed `PasswordResetToken` (account-enumeration safe). |
| `POST` | `/api/auth/reset-password` | Public | No | Body: `{"token":"...","newPassword":"...","confirmPassword":"..."}`. Validates token expiry/single-use and updates BCrypt hash. |

> **Rate Limiting:** Pre-auth `/api/auth/**` endpoints are protected by per-IP rate limiting (`app.rate-limit.auth-per-minute`, default `20/min`).

---

## 2. User Profile & Dashboard APIs (`/api/user`)

| Method | Endpoint | Auth | Description |
|---|---|:---:|---|
| `GET` | `/api/user/profile` | Authenticated (`ACTIVE`) | Returns `UserProfileDTO` (`id`, `fullName`, `email`, `role`, `accountStatus`, `emailVerified`, `createdAt`, `lastLogin`). |
| `GET` | `/api/user/dashboard` | Authenticated (`ACTIVE`) | Returns `user` profile DTO and `canAccessAdmin` flag. |

---

## 3. Administrator Management & Audit APIs (`/api/admin`)

Requires `ROLE_ADMIN` authority (enforced by both `SecurityFilterChain` and `@PreAuthorize("hasAuthority('ROLE_ADMIN')")`). All state-changing mutations require a valid CSRF token (`GET /api/auth/csrf`).

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/admin/dashboard` | Returns `DashboardStatsDTO` (user totals, status counts, admin count, recent users). |
| `GET` | `/api/admin/users?query=&status=` | Searches users by name/email and optional `AccountStatus` filter. |
| `POST` | `/api/admin/users/{id}/activate` | Activates user and confirms email verification; writes audit log. |
| `POST` | `/api/admin/users/{id}/disable` | Disables user (protected by last-active-admin safeguard -> `409 Conflict`). |
| `POST` | `/api/admin/users/{id}/lock` | Locks user (protected by last-active-admin safeguard -> `409 Conflict`). |
| `POST` | `/api/admin/users/{id}/unlock` | Restores locked user to `ACTIVE`. |
| `POST` | `/api/admin/users/{id}/promote` | Promotes user to `ROLE_ADMIN`. |
| `POST` | `/api/admin/users/{id}/demote` | Demotes admin to `ROLE_USER` (last-active-admin safeguard -> `409 Conflict`). |
| `DELETE` | `/api/admin/users/{id}` | Permanently deletes user and associated verification/reset tokens (prevents self-delete & last-admin delete). |
| `GET` | `/api/admin/audit-logs` | Returns the 50 most recent `AdminAuditLog` records. |

---

## 4. Tag Studio, Studio AI & YouTube Metadata APIs

| Method | Endpoint | Auth | Rate Limit | Description |
|---|---|:---:|:---:|---|
| `GET` | `/api/tags/categories` | Public | None | Lists all 11 Tag Studio categories. |
| `POST` | `/api/tags/generate` | Public | None | Generates titles, SEO descriptions, CTAs, playlists, and category tags (`TagGeneratorService` preserved intact). Validated via `@Valid`. |
| `POST` | `/api/chat` | Public | `30/min` per IP | Studio AI assistant powered by Google Gemini (`GEMINI_MODEL`, default `gemini-2.5-flash`). Validated via `@Valid`. |
| `GET` | `/api/youtube/activity?q=<term>` | Public | None | Returns activity/view estimate for search query (`400 Bad Request` if `q` is blank). |
