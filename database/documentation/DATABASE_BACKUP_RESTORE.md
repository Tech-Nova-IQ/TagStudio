# TechNova Tag Studio — SQL Server Backup & Restore Guide

## 1. Verified Backup Deliverable Metadata

- **Backup File:** `database/backup/TechNovaTagStudio.bak`
- **Schema Script:** `database/backup/TechNovaTagStudio.sql`
- **Backup Type:** Native SQL Server Full Database Backup (`WITH FORMAT, INIT, CHECKSUM`)
- **File Size:** `5,165,056` bytes (~4.93 MB)
- **Generated On:** `2026-12-13`
- **SQL Server Version:** `Microsoft SQL Server 2022 (RTM-GDR) (KB5136059) - 16.0.1230.4 (X64) Enterprise Edition`
- **Logical File Names:** `TechNovaTagStudio` (Data), `TechNovaTagStudio_log` (Log)
- **Contents Included:** Complete schema (`users`, `email_verification_tokens`, `password_reset_tokens`, `admin_audit_logs`, `flyway_schema_history`), constraints, indexes, and all migrated H2 application records (`users=1`, `email_verification_tokens=0`, `admin_audit_logs=1`).

---

## 2. Creating a Fresh Native Full Backup

```sql
BACKUP DATABASE [TechNovaTagStudio]
TO DISK = N'C:\Program Files\Microsoft SQL Server\MSSQL16.MSSQLSERVER\MSSQL\Backup\TechNovaTagStudio.bak'
WITH FORMAT, INIT,
     NAME = N'TechNovaTagStudio-Full Database Backup',
     CHECKSUM,
     STATS = 10;
```

Copy the verified file to `database/backup/TechNovaTagStudio.bak` if the SQL Server service account does not have direct write access to the repository folder.

---

## 3. Verifying Backup Integrity (`RESTORE VERIFYONLY`)

```sql
RESTORE VERIFYONLY
FROM DISK = N'<path-to>\TechNovaTagStudio.bak'
WITH CHECKSUM;
```

**Recorded Result:**
> `The backup set on file 1 is valid.`

---

## 4. Restoring `TechNovaTagStudio.bak` on a New SQL Server Host

### Step 1: Inspect Logical File Names
```sql
RESTORE FILELISTONLY
FROM DISK = N'<path-to>\TechNovaTagStudio.bak';
```

### Step 2: Restore Database (Using `WITH MOVE` to Target Data/Log Paths)
```sql
RESTORE DATABASE [TechNovaTagStudio]
FROM DISK = N'<path-to>\TechNovaTagStudio.bak'
WITH MOVE N'TechNovaTagStudio'     TO N'<SQL_DATA_DIR>\TechNovaTagStudio.mdf',
     MOVE N'TechNovaTagStudio_log' TO N'<SQL_LOG_DIR>\TechNovaTagStudio_log.ldf',
     CHECKSUM,
     STATS = 10;
```

### Step 3: Re-map Application Login After Cross-Server Restore
```sql
USE [TechNovaTagStudio];
GO
-- Ensure login [tagstudio_app] exists on the target server (see DATABASE_SETUP.md), then map:
ALTER USER [tagstudio_app] WITH LOGIN = [tagstudio_app];
GO
```

---

## 5. Recorded Test Restoration Verification (2026-12-13)

The generated backup was restored into an isolated temporary database (`TechNovaTagStudio_RestoreTest`) using `WITH MOVE`, compared row-by-row against `TechNovaTagStudio`, and cleaned up only after 100% parity was confirmed:

| Check | Source (`TechNovaTagStudio`) | Restored (`TechNovaTagStudio_RestoreTest`) | Diff Count |
|---|:---:|:---:|:---:|
| `dbo.users` row count & fields | `1` | `1` | `0` |
| `dbo.email_verification_tokens` | `0` | `0` | `0` |
| `dbo.password_reset_tokens` | `0` | `0` | `0` |
| `dbo.admin_audit_logs` row count & fields | `1` | `1` | `0` |

After verification passed, temporary database `TechNovaTagStudio_RestoreTest` was dropped cleanly while `TechNovaTagStudio` remained `ONLINE`.
