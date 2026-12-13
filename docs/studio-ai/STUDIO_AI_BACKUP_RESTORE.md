# Studio AI — SQL Server Backup & Recovery Verification

## 1. Verified Backup Deliverables (V1 + V2 + V3 Complete)

- **Portable Schema DDL:** `database/backup/TechNovaTagStudio.sql` (complete `V1 + V2 + V3` schema covering all 10 application tables; zero plaintext secrets)
- **Genuine Native Full Backup:** `database/backup/TechNovaTagStudio.bak`
  - **SQL Server Engine:** `Microsoft SQL Server 2022 (RTM-GDR) (KB5136059) - 16.0.1230.4 (X64) Enterprise Edition`
  - **Backup Method:** `BACKUP DATABASE [TechNovaTagStudio] WITH FORMAT, INIT, CHECKSUM`
  - **Verified File Size:** `8,376,320` bytes (~7.99 MB, `1,010` pages processed)
  - **Contents Included:** All migrated H2 auth/admin records (`1` `dbo.users` bootstrap admin row with BCrypt hash — zero plaintext passwords, `0` verification/reset tokens, `1` `admin_audit_logs` row), all 7 curated YouTube SEO knowledge documents, all 27 embedded `3072`-dim `gemini-embedding-001` chunks, all Studio AI persistence tables (`0` user conversations/messages/feedback at backup time, `1` anonymous `studio_ai_audit_logs` row), and Flyway `v3` schema history.
  - **Access Control & Distribution Restriction:** Because native `.bak` files contain user password hashes and operational audit records (and future backups will contain user Studio AI conversations), **do not distribute `TechNovaTagStudio.bak` in public or unrestricted repositories**. Keep `.bak` files restricted to authorized operators (encrypted private storage / least-privilege ACLs) and use the schema-only `database/backup/TechNovaTagStudio.sql` when sharing database setup artifacts broadly.

## 2. Recorded `RESTORE VERIFYONLY` & Test Restore Results (2026-12-13)

- **`RESTORE VERIFYONLY WITH CHECKSUM`:** `The backup set on file 1 is valid.`
- **Test Restore (`TechNovaTagStudio_RestoreTest` using `WITH MOVE`):** Restored `1,010` pages in `0.480s`.

| Table | Source (`TechNovaTagStudio`) | Restored (`TechNovaTagStudio_RestoreTest`) | Parity |
|---|:---:|:---:|:---:|
| `dbo.users` | `1` | `1` | **MATCH** |
| `dbo.email_verification_tokens` | `0` | `0` | **MATCH** |
| `dbo.password_reset_tokens` | `0` | `0` | **MATCH** |
| `dbo.admin_audit_logs` | `1` | `1` | **MATCH** |
| `dbo.knowledge_documents` | `7` | `7` | **MATCH** |
| `dbo.knowledge_chunks` | `27` (`27` embedded `3072`-dim) | `27` (`27` embedded `3072`-dim) | **MATCH** |
| `dbo.studio_ai_conversations` | `0` | `0` | **MATCH** |
| `dbo.studio_ai_messages` | `0` | `0` | **MATCH** |
| `dbo.studio_ai_feedback` | `0` | `0` | **MATCH** |
| `dbo.studio_ai_audit_logs` | `1` | `1` | **MATCH** |

- **Referential Integrity Check:** `ORPHAN_CHUNKS = 0`.
- **Cleanup:** Dropped ONLY temporary `TechNovaTagStudio_RestoreTest` after 100% parity verification; confirmed `TechNovaTagStudio` remains `ONLINE`.

## 3. Recovery Procedure on Any SQL Server Host

> **Prerequisite:** Before remapping the restored database user with `ALTER USER`, the server-level SQL login `[tagstudio_app]` must already exist on the target SQL Server instance. Either transfer the existing login securely (preserving its SID via `sp_help_revlogin`) or provision it idempotently using the guard below so an existing login is preserved. Ensure the runtime `DB_PASSWORD` environment variable matches the provisioned `[tagstudio_app]` login credential.

```sql
-- 1. Restore the database onto the target SQL Server host
RESTORE DATABASE [TechNovaTagStudio]
FROM DISK = N'<path-to>\TechNovaTagStudio.bak'
WITH MOVE N'TechNovaTagStudio'     TO N'<SQL_DATA_DIR>\TechNovaTagStudio.mdf',
     MOVE N'TechNovaTagStudio_log' TO N'<SQL_LOG_DIR>\TechNovaTagStudio_log.ldf',
     CHECKSUM, STATS = 10;
GO

-- 2. Provision the server-level login only if it does not already exist (preserves any existing login)
IF SUSER_ID(N'tagstudio_app') IS NULL
BEGIN
    CREATE LOGIN [tagstudio_app]
        WITH PASSWORD = N'<STRONG_SECRET_MATCHING_DB_PASSWORD>',
             CHECK_POLICY = ON,
             CHECK_EXPIRATION = OFF;
END;
GO

-- 3. Remap the restored database user to the provisioned/transferred server login
USE [TechNovaTagStudio];
GO
ALTER USER [tagstudio_app] WITH LOGIN = [tagstudio_app];
GO
```
