-- =============================================================================
-- TechNova Tag Studio — Microsoft SQL Server Database Creation & Schema Script
-- Target Database : TechNovaTagStudio
-- Target Engine   : Microsoft SQL Server 2022+ (T-SQL)
-- Security Notice : Contains schema DDL ONLY. Zero plaintext passwords, tokens,
--                   API keys, or credentials are included in this script.
-- Data Migration  : Use scripts/MigrateH2ToSqlServer.java to migrate existing
--                   H2 records non-destructively after running this script.
-- =============================================================================

SET NOCOUNT ON;
GO

-- 1. Create database only if it does not already exist (never overwrites existing DB)
IF DB_ID(N'TechNovaTagStudio') IS NULL
BEGIN
    CREATE DATABASE [TechNovaTagStudio];
    PRINT N'Created database [TechNovaTagStudio].';
END
ELSE
BEGIN
    PRINT N'Database [TechNovaTagStudio] already exists. Skipping CREATE DATABASE.';
END
GO

USE [TechNovaTagStudio];
GO

-- 2. Table: dbo.users
IF OBJECT_ID(N'dbo.users', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.users (
        id              BIGINT IDENTITY(1,1) NOT NULL,
        full_name       NVARCHAR(120)        NOT NULL,
        email           NVARCHAR(180)        NOT NULL,
        password_hash   NVARCHAR(255)        NOT NULL,
        role            NVARCHAR(30)         NOT NULL,
        account_status  NVARCHAR(30)         NOT NULL,
        email_verified  BIT                  NOT NULL CONSTRAINT DF_users_email_verified DEFAULT (0),
        created_at      DATETIME2(6)         NOT NULL CONSTRAINT DF_users_created_at DEFAULT (SYSUTCDATETIME()),
        updated_at      DATETIME2(6)         NULL,
        last_login      DATETIME2(6)         NULL,
        CONSTRAINT PK_users PRIMARY KEY CLUSTERED (id),
        CONSTRAINT UQ_users_email UNIQUE (email),
        CONSTRAINT CK_users_role CHECK (role IN (N'ROLE_USER', N'ROLE_ADMIN')),
        CONSTRAINT CK_users_account_status CHECK (account_status IN (N'PENDING_VERIFICATION', N'ACTIVE', N'DISABLED', N'LOCKED'))
    );
    PRINT N'Created table dbo.users.';
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_user_status' AND object_id = OBJECT_ID(N'dbo.users'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_user_status ON dbo.users (account_status);
END
GO

-- 3. Table: dbo.email_verification_tokens
IF OBJECT_ID(N'dbo.email_verification_tokens', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.email_verification_tokens (
        id          BIGINT IDENTITY(1,1) NOT NULL,
        user_id     BIGINT               NOT NULL,
        token_hash  NVARCHAR(128)        NOT NULL,
        expires_at  DATETIME2(6)         NOT NULL,
        used_at     DATETIME2(6)         NULL,
        created_at  DATETIME2(6)         NOT NULL CONSTRAINT DF_evt_created_at DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT PK_email_verification_tokens PRIMARY KEY CLUSTERED (id),
        CONSTRAINT UQ_evt_token_hash UNIQUE (token_hash),
        CONSTRAINT FK_evt_user FOREIGN KEY (user_id) REFERENCES dbo.users (id) ON DELETE CASCADE
    );
    PRINT N'Created table dbo.email_verification_tokens.';
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_token_user' AND object_id = OBJECT_ID(N'dbo.email_verification_tokens'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_token_user ON dbo.email_verification_tokens (user_id);
END
GO

-- 4. Table: dbo.password_reset_tokens
IF OBJECT_ID(N'dbo.password_reset_tokens', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.password_reset_tokens (
        id          BIGINT IDENTITY(1,1) NOT NULL,
        user_id     BIGINT               NOT NULL,
        token_hash  NVARCHAR(128)        NOT NULL,
        expires_at  DATETIME2(6)         NOT NULL,
        used_at     DATETIME2(6)         NULL,
        created_at  DATETIME2(6)         NOT NULL CONSTRAINT DF_prt_created_at DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT PK_password_reset_tokens PRIMARY KEY CLUSTERED (id),
        CONSTRAINT UQ_prt_token_hash UNIQUE (token_hash),
        CONSTRAINT FK_prt_user FOREIGN KEY (user_id) REFERENCES dbo.users (id) ON DELETE CASCADE
    );
    PRINT N'Created table dbo.password_reset_tokens.';
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_reset_token_user' AND object_id = OBJECT_ID(N'dbo.password_reset_tokens'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_reset_token_user ON dbo.password_reset_tokens (user_id);
END
GO

-- 5. Table: dbo.admin_audit_logs
IF OBJECT_ID(N'dbo.admin_audit_logs', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.admin_audit_logs (
        id                  BIGINT IDENTITY(1,1) NOT NULL,
        administrator_id    BIGINT               NOT NULL,
        administrator_email NVARCHAR(180)        NOT NULL,
        action              NVARCHAR(80)         NOT NULL,
        target_user_id      BIGINT               NULL,
        target_user_email   NVARCHAR(180)        NULL,
        details             NVARCHAR(1000)       NOT NULL,
        created_at          DATETIME2(6)         NOT NULL CONSTRAINT DF_audit_created_at DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT PK_admin_audit_logs PRIMARY KEY CLUSTERED (id)
    );
    PRINT N'Created table dbo.admin_audit_logs.';
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_audit_admin' AND object_id = OBJECT_ID(N'dbo.admin_audit_logs'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_audit_admin ON dbo.admin_audit_logs (administrator_id);
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_audit_created' AND object_id = OBJECT_ID(N'dbo.admin_audit_logs'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_audit_created ON dbo.admin_audit_logs (created_at DESC);
END
GO

PRINT N'TechNovaTagStudio schema provisioning complete.';
GO
