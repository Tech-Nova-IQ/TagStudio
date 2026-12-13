# TechNova Tag Studio — Microsoft SQL Server Setup Guide

## Architecture Overview

```text
Browser
   |
   v
HTTPS REST APIs (/api/**) & Thymeleaf Console
   |
   v
Spring Boot 3.3.5 Backend (Java 21 + HikariCP + Flyway + Spring Security 6)
   |
   v
Microsoft SQL Server 2022+ (Database: TechNovaTagStudio)
```

End users access TechNova Tag Studio solely through a modern web browser. End users never install SQL Server, SSMS, Java, or JDBC drivers. All database connectivity is strictly backend-only and cloud-provider independent.

---

## 1. Prerequisites (Server / Developer Host Only)

- **Java:** JDK 21 LTS
- **Database Server:** Microsoft SQL Server 2022+ (local or centrally hosted) with **TCP/IP enabled on port 1433** and **Mixed Mode Authentication** enabled (`SQL Server and Windows Authentication mode`).
- **CLI Tool:** `sqlcmd` (optional, for running SQL scripts and backups).

---

## 2. Create the Database & Schema

Execute the portable DDL script (which safely checks `IF DB_ID(N'TechNovaTagStudio') IS NULL` and never overwrites an existing database):

```powershell
sqlcmd -S localhost -E -C -b -i database\backup\TechNovaTagStudio.sql
```

This creates:
- `dbo.users` (with `PK_users`, `UQ_users_email`, `CK_users_role`, `CK_users_account_status`, `idx_user_status`)
- `dbo.email_verification_tokens` (with `FK_evt_user` -> `dbo.users(id)`, `UQ_evt_token_hash`, `idx_token_user`)
- `dbo.password_reset_tokens` (with `FK_prt_user` -> `dbo.users(id)`, `UQ_prt_token_hash`, `idx_reset_token_user`)
- `dbo.admin_audit_logs` (with `PK_admin_audit_logs`, `idx_audit_admin`, `idx_audit_created`)

---

## 3. Create or Rotate the Least-Privilege Application SQL Login

**Never run the application with `sa` or `sysadmin`.** Use the dedicated least-privilege login `tagstudio_app` scoped strictly to `TechNovaTagStudio`:

```sql
-- Run once as a SQL Server administrator (replace <STRONG_PASSWORD> with your own secret)
IF SUSER_ID(N'tagstudio_app') IS NULL
    CREATE LOGIN [tagstudio_app]
        WITH PASSWORD = N'<STRONG_PASSWORD>',
             DEFAULT_DATABASE = [TechNovaTagStudio],
             CHECK_EXPIRATION = OFF,
             CHECK_POLICY = ON;
ELSE
    ALTER LOGIN [tagstudio_app]
        WITH PASSWORD = N'<STRONG_PASSWORD>',
             DEFAULT_DATABASE = [TechNovaTagStudio];
GO

USE [TechNovaTagStudio];
GO
IF DATABASE_PRINCIPAL_ID(N'tagstudio_app') IS NULL
    CREATE USER [tagstudio_app] FOR LOGIN [tagstudio_app];

ALTER ROLE [db_datareader] ADD MEMBER [tagstudio_app];
ALTER ROLE [db_datawriter] ADD MEMBER [tagstudio_app];
ALTER ROLE [db_ddladmin]   ADD MEMBER [tagstudio_app]; -- Allows Flyway versioned migrations in TechNovaTagStudio only
GO
```

---

## 4. Environment Variables (Cloud-Independent)

Configure runtime credentials exclusively via environment variables (never commit credentials to `application*.properties` or Git):

| Variable | Required | Description |
|---|:---:|---|
| `DB_URL` | **Yes** | JDBC URL, e.g. `jdbc:sqlserver://localhost:1433;databaseName=TechNovaTagStudio;encrypt=true;trustServerCertificate=true` (set `trustServerCertificate=false` with valid TLS cert in production) |
| `DB_USERNAME` | **Yes** | Least-privilege SQL login (`tagstudio_app`) |
| `DB_PASSWORD` | **Yes** | Password for `DB_USERNAME` |
| `SPRING_PROFILES_ACTIVE` | Optional | `dev` or `prod` |
| `GEMINI_API_KEY` | Optional | Google Gemini API key for Studio AI |
| `GEMINI_MODEL` | Optional | Defaults to `gemini-2.5-flash` |
| `BOOTSTRAP_ADMIN_ENABLED` | Optional | Defaults to `false`; set `true` + strong `ADMIN_PASSWORD` (12+ chars) only when seeding a fresh DB |
| `MAIL_LOG_VERIFICATION_LINK` | Optional | Defaults to `false`; set `true` only in local dev |

### Starting Locally (PowerShell)

```powershell
$env:DB_URL="jdbc:sqlserver://localhost:1433;databaseName=TechNovaTagStudio;encrypt=true;trustServerCertificate=true"
$env:DB_USERNAME="tagstudio_app"
$env:DB_PASSWORD="<YOUR_TAGSTUDIO_APP_PASSWORD>"
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
```

---

## 5. Schema Management & Testing Isolation

- **Production / Runtime:** Flyway (`src/main/resources/db/migration/V1__init_schema.sql`) owns schema evolution, and Hibernate runs strictly with `spring.jpa.hibernate.ddl-auto=validate` and `spring.jpa.open-in-view=false`.
- **Automated Tests:** `src/test/resources/application.properties` uses isolated in-memory H2 (`jdbc:h2:mem:tagstudio-test`) with `com.h2database:h2` scoped strictly to `<scope>test</scope>` in `pom.xml`, ensuring tests never touch SQL Server or persistent H2 files.
