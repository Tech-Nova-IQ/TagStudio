# TechNova Tag Studio — H2 to Microsoft SQL Server Data Migration

## 1. Migration Overview & Safeguards

This document records the complete, non-destructive migration of TechNova Tag Studio from embedded H2 (`data/tagstudio.mv.db`) to Microsoft SQL Server 2022 (`TechNovaTagStudio`).

### Mandatory Safeguards Enforced
1. **Original H2 File Untouched:** `data/tagstudio.mv.db` was never opened in write mode, modified, or deleted (`32,768` bytes, `LastWriteTime: 15/11/2026 00:46:19` before and after migration).
2. **Read-Only Scratch Copy:** Both `scripts/MigrateH2ToSqlServer.java` and `scripts/ValidateMigration.java` copy `data/tagstudio.mv.db` to an isolated temporary directory and connect with `ACCESS_MODE_DATA=r;IFEXISTS=TRUE`.
3. **Exact Key & Credential Preservation:** Primary keys were preserved via `SET IDENTITY_INSERT dbo.<table> ON` followed by `DBCC CHECKIDENT(..., RESEED, <maxId>)`. BCrypt password hashes were copied verbatim without rehashing or resetting passwords.
4. **Zero Secret Exposure:** Neither migration nor validation scripts print password hashes, verification tokens, or database credentials.

---

## 2. Schema Mapping (H2 -> SQL Server)

| Table | H2 Types | SQL Server Types | Key Constraints & Indexes |
|---|---|---|---|
| `users` | `BIGINT`, `VARCHAR`, `ENUM`, `BOOLEAN`, `TIMESTAMP` | `BIGINT IDENTITY(1,1)`, `NVARCHAR`, `BIT`, `DATETIME2(6)` | `PK_users`, `UQ_users_email`, `CK_users_role`, `CK_users_account_status`, `idx_user_status` |
| `email_verification_tokens` | `BIGINT`, `VARCHAR(128)`, `TIMESTAMP` | `BIGINT IDENTITY(1,1)`, `NVARCHAR(128)`, `DATETIME2(6)` | `PK_email_verification_tokens`, `UQ_evt_token_hash`, `FK_evt_user`, `idx_token_user` |
| `password_reset_tokens` *(new in Phase 7)* | N/A | `BIGINT IDENTITY(1,1)`, `NVARCHAR(128)`, `DATETIME2(6)` | `PK_password_reset_tokens`, `UQ_prt_token_hash`, `FK_prt_user`, `idx_reset_token_user` |
| `admin_audit_logs` | `BIGINT`, `VARCHAR`, `TIMESTAMP` | `BIGINT IDENTITY(1,1)`, `NVARCHAR`, `DATETIME2(6)` | `PK_admin_audit_logs`, `idx_audit_admin`, `idx_audit_created` |

---

## 3. Running the Migration & Validation Tools

```powershell
$h2Jar    = (Get-ChildItem "$env:USERPROFILE\.m2\repository\com\h2database\h2" -Filter "h2-*.jar" -Recurse | Select-Object -First 1).FullName
$mssqlJar = (Get-ChildItem "$env:USERPROFILE\.m2\repository\com\microsoft\sqlserver\mssql-jdbc" -Filter "mssql-jdbc-*.jar" -Recurse | Select-Object -First 1).FullName

$env:DB_URL      = "jdbc:sqlserver://localhost:1433;databaseName=TechNovaTagStudio;encrypt=true;trustServerCertificate=true"
$env:DB_USERNAME = "tagstudio_app"
$env:DB_PASSWORD = "<YOUR_PASSWORD>"

java -cp "$h2Jar;$mssqlJar" scripts\MigrateH2ToSqlServer.java data\tagstudio.mv.db
java -cp "$h2Jar;$mssqlJar" scripts\ValidateMigration.java data\tagstudio.mv.db
```

---

## 4. Empirical Migration Validation Results (Executed 2026-12-13)

| Table | Source (H2) | Destination (SQL Server) | Status | Verification Details |
|---|:---:|:---:|:---:|---|
| `users` | `1` | `1` | **MATCH** | Exact ID (`1`), email (`admin@technovaiq.com`), role (`ROLE_ADMIN`), status (`ACTIVE`), `email_verified=true`, SHA-256 fingerprint of BCrypt hash identical, `created_at` preserved |
| `email_verification_tokens` | `0` | `0` | **MATCH** | `0` orphaned FK rows |
| `admin_audit_logs` | `1` | `1` | **MATCH** | Exact ID (`1`), `SYSTEM_BOOTSTRAP_ADMIN`, `administrator_id=1`, `target_user_id=1`, `created_at` preserved |
| `password_reset_tokens` | N/A | `0` | **READY** | New Phase 7 table validated via Hibernate `ddl-auto=validate` |

**Discrepancies:** `0`
