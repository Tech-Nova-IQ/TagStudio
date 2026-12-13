# Phase 7 Verification Matrix: SQL Server Integration, REST API Architecture, Complete Data Migration & Backup

## 1. Acceptance Criteria Verification

| # | Requirement | Status | Empirical Evidence |
|:---:|---|:---:|---|
| 1 | **SQL Server Primary Runtime DB** | **PASS** | `pom.xml` uses `mssql-jdbc` (`runtime`), `h2` moved to `test`; live Spring Boot booted `TechNovaTagStudioPool` against SQL Server 2022 `16.0.1230.4` |
| 2 | **Least-Privilege SQL Auth (`DB_URL`/`DB_USERNAME`/`DB_PASSWORD`)** | **PASS** | Created `tagstudio_app` (`db_datareader`, `db_datawriter`, `db_ddladmin` on `TechNovaTagStudio` only; no `sa`); `RestApiIntegrationTest.testSqlServerConfigurationAndBackupDeliverablesArePresentAndClean` |
| 3 | **Flyway & Hibernate `ddl-auto=validate`** | **PASS** | Live SQL Server boot created `[TechNovaTagStudio].[dbo].[flyway_schema_history]` and validated all 4 JPA entities cleanly |
| 4 | **Complete H2 Data Migration & Parity** | **PASS** | `MigrateH2ToSqlServer.java` + `ValidateMigration.java`: `users: 1->1`, `email_verification_tokens: 0->0`, `admin_audit_logs: 1->1`; SHA-256 hash fingerprint, PK, FK, and timestamp parity verified (`0` discrepancies) |
| 5 | **Original H2 DB Untouched** | **PASS** | `data/tagstudio.mv.db` timestamp (`15/11/2026 00:46:19`) and size (`32768` bytes) unchanged before & after |
| 6 | **Secure REST APIs & Password Reset** | **PASS** | `RestApiIntegrationTest` (7/7 tests): register, verify, login, logout, forgot/reset password, 401/403 JSON, CSRF enforcement, 409 conflict, 400 validation, 429 rate limit, tag generation, YouTube API |
| 7 | **SQL Server Schema Script** | **PASS** | `database/backup/TechNovaTagStudio.sql` created, executed cleanly via `sqlcmd`, contains zero secrets |
| 8 | **Genuine Native `.bak` Backup** | **PASS** | `database/backup/TechNovaTagStudio.bak` (`5,165,056` bytes) created via `BACKUP DATABASE [TechNovaTagStudio] WITH FORMAT, INIT, CHECKSUM` (`618` pages) |
| 9 | **`RESTORE VERIFYONLY` & Test Restore** | **PASS** | `RESTORE VERIFYONLY WITH CHECKSUM` returned `The backup set on file 1 is valid.`; restored to `TechNovaTagStudio_RestoreTest` (`WITH MOVE`), `USER_DIFF_COUNT=0`, `AUDIT_DIFF_COUNT=0`, temporary DB dropped cleanly |
| 10 | **Isolated Automated Tests** | **PASS** | `.\mvnw.cmd test`: **48/48 passed** (`AuthAndAdminIntegrationTest` 10, `ChatServiceTest` 17, `CriticalRemediationTest` 14, `RestApiIntegrationTest` 7) strictly on in-memory H2 |
| 11 | **Documentation Suite** | **PASS** | Created `DATABASE_SETUP.md`, `DATABASE_MIGRATION.md`, `DATABASE_BACKUP_RESTORE.md`, `REST_API_DOCUMENTATION.md` |
| 12 | **Frozen Protected File** | **PASS** | `git diff -- src/main/java/com/technova/tagstudio/service/TagGeneratorService.java` is empty |

## 2. Live SQL Server Connectivity & API Verification

- **Database:** `TechNovaTagStudio` (`ONLINE` on `Microsoft SQL Server 2022 16.0.1230.4`)
- **Live Boot Probes (port `18081`, `dev` profile, `tagstudio_app`):**
  - `GET /api/tags/categories` -> `HTTP 200`
  - `GET /api/auth/csrf` -> `HTTP 200`
  - Unauthenticated `GET /api/admin/dashboard` -> `HTTP 401`
  - `POST /api/tags/generate` -> `HTTP 200`

## 3. Remaining Risks / Pending Actions
- **Local `tagstudio_app` Password Rotation:** The least-privilege login `tagstudio_app` was provisioned with a random in-memory password during Phase 7 verification (never written to disk or logs). Before launching locally, set your chosen password once via `ALTER LOGIN [tagstudio_app] WITH PASSWORD = N'<YOUR_STRONG_PASSWORD>';` and export `DB_URL`, `DB_USERNAME=tagstudio_app`, and `DB_PASSWORD`.
- **Production TLS Certificate:** Set `trustServerCertificate=false` in `DB_URL` once a CA-signed TLS certificate is installed on the future central SQL Server host.
- **Unrelated Code Review Items:** Remaining non-blocking Medium/Low items from `code_review_report.md` remain deferred outside Phase 7 scope.
