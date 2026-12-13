---
phase: 7
plan: 1
wave: 1
status: IN_PROGRESS
approved_at: 2026-12-13T00:19:00+05:30
auth_strategy: SQL_SERVER_AUTH_LEAST_PRIVILEGE_LOGIN (tagstudio_app)
depends_on: [6]
autonomous: false
protected_files:
  - src/main/java/com/technova/tagstudio/service/TagGeneratorService.java
  - data/tagstudio.mv.db
deliverables:
  - database/backup/TechNovaTagStudio.sql
  - database/backup/TechNovaTagStudio.bak
  - database/documentation/DATABASE_SETUP.md
  - database/documentation/DATABASE_MIGRATION.md
  - database/documentation/DATABASE_BACKUP_RESTORE.md
  - database/documentation/REST_API_DOCUMENTATION.md
  - src/main/resources/db/migration/V1__init_schema.sql

must_haves:
  truths:
    - "Microsoft SQL Server (TechNovaTagStudio) is the primary runtime database using official mssql-jdbc and HikariCP"
    - "Database connectivity uses DB_URL, DB_USERNAME, DB_PASSWORD env vars with zero hardcoded credentials or cloud lock-in"
    - "Flyway manages versioned SQL Server schema migrations and production runs Hibernate ddl-auto=validate"
    - "All existing records in data/tagstudio.mv.db are migrated intact (PKs, FKs, BCrypt hashes, roles, statuses, timestamps, audit history) without modifying the original H2 file"
    - "Source H2 and destination SQL Server record counts, keys, and relationships match 100%"
    - "Secure REST APIs cover auth, email verification, password reset, user profile/dashboard, admin management, audit logs, Studio AI, and YouTube metadata"
    - "RBAC (ROLE_ADMIN / ROLE_USER), validation, centralized error handling, CSRF, and rate limiting protect all endpoints"
    - "database/backup/TechNovaTagStudio.sql contains complete SQL Server DDL without plaintext secrets"
    - "database/backup/TechNovaTagStudio.bak is a genuine SQL Server full backup verified via RESTORE VERIFYONLY and a test restore comparison"
    - "Automated tests run strictly against isolated in-memory H2 (never persistent H2 or production SQL Server)"
    - "TagGeneratorService.java remains 100% untouched"
---

# Plan 7.1: SQL Server Integration, REST API Architecture, Complete Data Migration & Backup

## Empirical Pre-Flight Discovery (Step 1)

### Existing GSD State
- Completed Phases: 1, 2, 3 (Closed), 4, 5, 6 (41/41 tests passing).
- Overall Project & Milestone: `OPEN` (not finalized).
- Protected File: `src/main/java/com/technova/tagstudio/service/TagGeneratorService.java` (0 edits allowed).

### Existing H2 Database Inventory (`data/tagstudio.mv.db`, 32,768 bytes — Read-Only Scratch Inspection)
- **Accessible:** YES (inspected strictly via read-only scratch copy; original file untouched).
- **Tables & Actual Record Counts:**
  1. `USERS`: **1 record** (`id=1`, `email=admin@technovaiq.com`, `full_name=TechNova Administrator`, `role=ROLE_ADMIN`, `account_status=ACTIVE`, `email_verified=true`, BCrypt hash length `60`, `created_at=2026-11-15 00:39:33.020701`, `last_login=null`).
  2. `EMAIL_VERIFICATION_TOKENS`: **0 records**.
  3. `ADMIN_AUDIT_LOGS`: **1 record** (`id=1`, `administrator_id=1`, `administrator_email=admin@technovaiq.com`, `action=SYSTEM_BOOTSTRAP_ADMIN`, `target_user_id=1`, `target_user_email=admin@technovaiq.com`, `created_at=2026-11-15 00:39:33.046747`).

### Local SQL Server Environment Assessment
- **Version:** `Microsoft SQL Server 2022 (RTM-GDR) (KB5136059) - 16.0.1230.4 (X64)` — Enterprise Edition (64-bit) on `localhost`.
- **CLI Tools:** `SQLCMD.EXE` (`ODBC\170`) and `SqlLocalDB.exe` available on PATH.
- **TCP/IP Port 1433:** Reachable (`127.0.0.1:1433` succeeded).
- **Authentication Mode:** Mixed Mode (`IsIntegratedSecurityOnly = 0`) — supports both Windows Integrated Authentication and SQL Server Authentication.
- **Native Windows Auth DLL Notice:** `mssql-jdbc_auth*.dll` is not currently present on `System32` / `Program Files\Java`; JDBC connectivity via `DB_URL`/`DB_USERNAME`/`DB_PASSWORD` works out-of-the-box with SQL Auth or NTLM, and supports native `integratedSecurity=true` once the official Microsoft auth DLL is placed on `java.library.path`.
- **Target Database Check:** `TechNovaTagStudio` does **NOT** exist yet among the 10 existing databases (`AdventureWorks2022`, `Data_Sculptor`, `Kudvenkat`, `LearnSSIS`, `master`, `model`, `msdb`, `regression`, `tempdb`, `WideWorldImporters`).
- **Default Backup Path:** `C:\Program Files\Microsoft SQL Server\MSSQL16.MSSQLSERVER\MSSQL\Backup`.

---

## Destructive-Operation Safeguards (Requires Approval Before Execution)

1. **Original H2 File Immutable:** `data/tagstudio.mv.db` will NEVER be modified, locked in write mode, or deleted. All reads execute against a read-only scratch copy (`ACCESS_MODE_DATA=r`).
2. **No Overwriting Existing Databases:** Database creation script checks `IF DB_ID(N'TechNovaTagStudio') IS NULL` and aborts/skips rather than dropping any existing database.
3. **Zero Data Fabrication or Silent Skipping:** Only actual H2 records are migrated using `SET IDENTITY_INSERT ... ON` + `DBCC CHECKIDENT` reseeding; any row mismatch halts verification.
4. **Isolated Test Restore Database:** Backup verification restores to a distinct temporary database (`TechNovaTagStudio_RestoreTest`) with `WITH MOVE` to separate `.mdf`/`.ldf` files; after count/integrity comparison, ONLY `TechNovaTagStudio_RestoreTest` is dropped.
5. **No Secrets in SQL Scripts or Logs:** `TechNovaTagStudio.sql` contains schema DDL only (no plaintext passwords, API keys, or active tokens); migration tooling never prints hashes or tokens.
6. **Frozen File Guard:** `TagGeneratorService.java` is never edited.

---

## Detailed Task Breakdown (Tasks 7.1 – 7.14)

<tasks>

<task id="7.1" type="auto" status="completed_in_analysis">
  <name>Task 1 – Database Architecture Assessment</name>
  <action>Audit all H2 usages, JPA entities (User, EmailVerificationToken, AdminAuditLog), repository queries, constraints, indexes, and existing H2 records. Document SQL Server type mappings (BIGINT IDENTITY, NVARCHAR, BIT, DATETIME2(6)) and migration risks.</action>
  <verify>Empirical H2 copy inspection and SQL Server pre-flight report verified.</verify>
  <done>All H2 artifacts, record counts, and SQL Server compatibility details documented.</done>
</task>

<task id="7.2" type="auto">
  <name>Task 2 – SQL Server Integration</name>
  <files>pom.xml, src/main/resources/application.properties</files>
  <action>Add official `com.microsoft.sqlserver:mssql-jdbc` (runtime) and move `com.h2database:h2` to `test` scope. Configure HikariCP pool settings and env-var-driven SQL Server datasource (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`). Remove H2-specific dialect and URL from runtime config.</action>
  <verify>Maven resolves dependencies and builds cleanly.</verify>
  <done>SQL Server JDBC driver and connection pool configured with externalized env credentials.</done>
</task>

<task id="7.3" type="auto">
  <name>Task 3 – Database Schema Management (Flyway)</name>
  <files>pom.xml, src/main/resources/db/migration/V1__init_schema.sql, src/main/resources/application.properties</files>
  <action>Add `org.flywaydb:flyway-core` and `org.flywaydb:flyway-sqlserver`. Create `V1__init_schema.sql` defining `users`, `email_verification_tokens`, `password_reset_tokens`, and `admin_audit_logs` with PKs, FKs, unique/check constraints, indexes, and SQL Server types. Configure `spring.jpa.hibernate.ddl-auto=validate` and `spring.jpa.properties.hibernate.use_nationalized_character_data=true` (matching NVARCHAR) for production safety.</action>
  <verify>Flyway migrates cleanly on SQL Server and Hibernate `ddl-auto=validate` passes with zero schema mismatches.</verify>
  <done>Version-controlled SQL Server schema validated against all JPA entities.</done>
</task>

<task id="7.4" type="auto">
  <name>Task 4 – Complete H2 Data Migration</name>
  <files>scripts/MigrateH2ToSqlServer.java</files>
  <action>Build and run a non-destructive Java migration tool reading from a read-only copy of `data/tagstudio.mv.db` and writing to SQL Server `TechNovaTagStudio` inside a transaction. Preserve exact PKs via `SET IDENTITY_INSERT ... ON`, reseed identities via `DBCC CHECKIDENT`, and preserve BCrypt password hashes, roles, statuses, timestamps, verification tokens, and audit logs without logging secrets.</action>
  <verify>Migration executes cleanly with zero skipped rows and original `data/tagstudio.mv.db` timestamp/size unchanged.</verify>
  <done>All existing H2 records migrated intact into SQL Server `TechNovaTagStudio`.</done>
</task>

<task id="7.5" type="auto">
  <name>Task 5 – Data Migration Validation</name>
  <files>scripts/ValidateMigration.java</files>
  <action>Compare source H2 copy vs destination SQL Server `TechNovaTagStudio` across every table: exact row counts, PK sets, FK integrity, duplicate check, user roles/statuses/verified flags, BCrypt hash fidelity (SHA-256 checksum comparison without printing hashes), timestamps, and audit records.</action>
  <verify>100% match across all tables and integrity assertions with zero discrepancies.</verify>
  <done>Empirical source-vs-destination validation report recorded.</done>
</task>

<task id="7.6" type="auto">
  <name>Task 6 – REST API Architecture</name>
  <files>
    src/main/java/com/technova/tagstudio/model/PasswordResetToken.java
    src/main/java/com/technova/tagstudio/repository/PasswordResetTokenRepository.java
    src/main/java/com/technova/tagstudio/service/AuthService.java
    src/main/java/com/technova/tagstudio/service/EmailService.java
    src/main/java/com/technova/tagstudio/controller/AuthController.java
    src/main/java/com/technova/tagstudio/controller/AuthApiController.java
    src/main/java/com/technova/tagstudio/controller/UserApiController.java
    src/main/java/com/technova/tagstudio/controller/AdminApiController.java
    src/main/java/com/technova/tagstudio/controller/ChatApiController.java
    src/main/java/com/technova/tagstudio/controller/TagStudioApiController.java
    src/main/java/com/technova/tagstudio/controller/YoutubeApiController.java
    src/main/java/com/technova/tagstudio/dto/*
    src/main/java/com/technova/tagstudio/exception/GlobalExceptionHandler.java
    src/main/resources/templates/reset-password.html
  </files>
  <action>Reuse existing services (`AuthService`, `AdminService`, `ChatService`, `TagGeneratorService` untouched, `YoutubeActivityService`) to provide consistent JSON REST APIs for auth/registration/verification/password-reset, user profile/dashboard, admin user management & audit logs, Studio AI, and YouTube metadata. Implement real hashed-token password reset flow. Add `@Valid` DTO validation and clean HTTP status mapping (400/401/403/404/409/429) in `GlobalExceptionHandler` while keeping C5 security propagation intact. Preserve existing Thymeleaf views and UI styling.</action>
  <verify>MockMvc controller & integration tests verify all JSON endpoints and HTTP status codes.</verify>
  <done>Complete, consistent, validated REST API layer backed by SQL Server.</done>
</task>

<task id="7.7" type="auto">
  <name>Task 7 – API and Database Security</name>
  <files>
    src/main/java/com/technova/tagstudio/security/SecurityConfig.java
    src/main/java/com/technova/tagstudio/security/ApiRateLimitFilter.java
  </files>
  <action>Enforce `ROLE_ADMIN` on `/api/admin/**` and `/admin/**`, authenticated access on `/api/user/**` and `/dashboard/**`, JSON 401/403 responses for `/api/**` callers, per-IP rate limiting for `/api/chat` and `/api/auth/**`, DTO-only responses (never exposing `passwordHash` or DB details), and safe CSRF protection.</action>
  <verify>Security integration tests verify 401/403, role isolation, rate limiting, and zero credential exposure.</verify>
  <done>API and database security controls verified end-to-end.</done>
</task>

<task id="7.8" type="auto">
  <name>Task 8 – Environment Configuration</name>
  <files>
    src/main/resources/application.properties
    src/main/resources/application-dev.properties
    src/main/resources/application-prod.properties
    src/test/resources/application.properties
  </files>
  <action>Separate base, `dev`, `prod`, and `test` configurations using `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`. Keep configuration cloud-provider independent with hardened prod defaults (Thymeleaf cache enabled, `INFO` logging, `open-in-view=false`, `ddl-auto=validate`, `log-verification-link=false`).</action>
  <verify>Tests confirm isolated H2 test profile and main config contains zero hardcoded DB credentials or cloud endpoints.</verify>
  <done>Clean dev/test/prod profile separation complete.</done>
</task>

<task id="7.9" type="auto">
  <name>Task 9 – Generate SQL Server Database Script</name>
  <files>database/backup/TechNovaTagStudio.sql</files>
  <action>Generate portable, idempotent SQL Server DDL script (`database/backup/TechNovaTagStudio.sql`) including guarded database creation (`TechNovaTagStudio`), all tables, identity columns, PKs, FKs, unique/check constraints, defaults, and indexes. Contain zero plaintext secrets or tokens.</action>
  <verify>Syntax and execution verified against SQL Server; grep confirms zero secrets.</verify>
  <done>Portable SQL Server DDL script saved to `database/backup/TechNovaTagStudio.sql`.</done>
</task>

<task id="7.10" type="checkpoint:approval_gate">
  <name>Task 10 – Create SQL Server Database (TechNovaTagStudio)</name>
  <action>After user approval, confirm `TechNovaTagStudio` still does not exist, execute `database/backup/TechNovaTagStudio.sql` via `sqlcmd`, run Flyway baseline/migration and Spring Boot Hibernate `ddl-auto=validate` against `TechNovaTagStudio`.</action>
  <verify>`sqlcmd` confirms all tables, keys, and constraints exist; Hibernate `ddl-auto=validate` passes.</verify>
  <done>`TechNovaTagStudio` database created and schema-validated on local SQL Server 2022.</done>
</task>

<task id="7.11" type="auto">
  <name>Task 11 – Generate & Verify Genuine SQL Server Backup (.bak)</name>
  <files>database/backup/TechNovaTagStudio.bak</files>
  <action>After schema creation and validated H2 data migration, run native `BACKUP DATABASE [TechNovaTagStudio] WITH FORMAT, INIT, CHECKSUM`, place verified backup at `database/backup/TechNovaTagStudio.bak`, run `RESTORE VERIFYONLY WITH CHECKSUM`, perform a test restore to `TechNovaTagStudio_RestoreTest` (`WITH MOVE`), verify identical record counts & PKs against `TechNovaTagStudio`, and drop ONLY `TechNovaTagStudio_RestoreTest`.</action>
  <verify>SQL Server confirms backup success, `RESTORE VERIFYONLY` passes, and test-restored DB matches source 100%.</verify>
  <done>Genuine verified `database/backup/TechNovaTagStudio.bak` generated with recorded size and SQL Server version.</done>
</task>

<task id="7.12" type="auto">
  <name>Task 12 – Automated Testing</name>
  <files>
    src/test/java/com/technova/tagstudio/RestApiIntegrationTest.java
    src/test/java/com/technova/tagstudio/AuthAndAdminIntegrationTest.java
    src/test/java/com/technova/tagstudio/CriticalRemediationTest.java
    src/test/java/com/technova/tagstudio/ChatServiceTest.java
  </files>
  <action>Add focused repository, service, REST API, rate-limiting, password-reset, and security integration tests using isolated in-memory H2 with mocked external email/Gemini services.</action>
  <verify>`.\mvnw.cmd test` passes 100% with zero failures and zero contact with `data/tagstudio.mv.db`.</verify>
  <done>Full isolated automated test suite green.</done>
</task>

<task id="7.13" type="auto">
  <name>Task 13 – Application Verification</name>
  <action>Boot Spring Boot against live SQL Server `TechNovaTagStudio` (non-destructively or verifying read/auth/API flows and cleaning up any synthetic smoke test records) and verify registration, login/logout, email verification, password reset, user dashboard, admin dashboard, lock/disable, audit logs, Studio AI, and YouTube metadata generation.</action>
  <verify>All core user & admin workflows empirically verified against SQL Server and automated tests.</verify>
  <done>End-to-end application verification recorded.</done>
</task>

<task id="7.14" type="auto">
  <name>Task 14 – Documentation & GSD Closure</name>
  <files>
    database/documentation/DATABASE_SETUP.md
    database/documentation/DATABASE_MIGRATION.md
    database/documentation/DATABASE_BACKUP_RESTORE.md
    database/documentation/REST_API_DOCUMENTATION.md
    .gsd/phases/7/1-SUMMARY.md
    .gsd/phases/7/VERIFICATION.md
    .gsd/ROADMAP.md
    .gsd/STATE.md
  </files>
  <action>Author all four database/API docs and update GSD Phase 7 summary, verification matrix, ROADMAP, and STATE (keeping overall project OPEN).</action>
  <verify>All documentation files exist, match verified outputs, and confirm `TagGeneratorService.java` is untouched.</verify>
  <done>Phase 7 fully documented and verified in GSD.</done>
</task>

</tasks>
