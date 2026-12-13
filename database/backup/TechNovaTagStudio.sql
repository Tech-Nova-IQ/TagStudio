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

-- 6. Table: dbo.knowledge_documents (V2 — Studio AI RAG Knowledge Base)
IF OBJECT_ID(N'dbo.knowledge_documents', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.knowledge_documents (
        id            BIGINT IDENTITY(1,1) NOT NULL,
        slug          NVARCHAR(120)        NOT NULL,
        title         NVARCHAR(200)        NOT NULL,
        category      NVARCHAR(80)         NOT NULL,
        source_type   NVARCHAR(40)         NOT NULL,
        source_url    NVARCHAR(500)        NULL,
        content       NVARCHAR(MAX)        NOT NULL,
        content_hash  NVARCHAR(64)         NOT NULL,
        version       INT                  NOT NULL CONSTRAINT DF_kd_version DEFAULT (1),
        active        BIT                  NOT NULL CONSTRAINT DF_kd_active DEFAULT (1),
        created_at    DATETIME2(6)         NOT NULL CONSTRAINT DF_kd_created_at DEFAULT (SYSUTCDATETIME()),
        updated_at    DATETIME2(6)         NULL,
        updated_by    NVARCHAR(180)        NULL,
        CONSTRAINT PK_knowledge_documents PRIMARY KEY CLUSTERED (id),
        CONSTRAINT UQ_kd_slug UNIQUE (slug),
        CONSTRAINT CK_kd_source_type CHECK (source_type IN (N'OFFICIAL_YOUTUBE_GUIDANCE', N'SEO_BEST_PRACTICE', N'TRAINING_EXAMPLE'))
    );
    PRINT N'Created table dbo.knowledge_documents.';
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_kd_category_active' AND object_id = OBJECT_ID(N'dbo.knowledge_documents'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_kd_category_active ON dbo.knowledge_documents (category, active);
END
GO

-- 7. Table: dbo.knowledge_chunks (V2 — RAG Chunks & Normalized Embeddings)
IF OBJECT_ID(N'dbo.knowledge_chunks', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.knowledge_chunks (
        id              BIGINT IDENTITY(1,1) NOT NULL,
        document_id     BIGINT               NOT NULL,
        chunk_index     INT                  NOT NULL,
        chunk_text      NVARCHAR(MAX)        NOT NULL,
        embedding_json  NVARCHAR(MAX)        NULL,
        embedding_model NVARCHAR(80)         NULL,
        embedding_dim   INT                  NOT NULL CONSTRAINT DF_kc_dim DEFAULT (0),
        token_estimate  INT                  NOT NULL CONSTRAINT DF_kc_tokens DEFAULT (0),
        created_at      DATETIME2(6)         NOT NULL CONSTRAINT DF_kc_created_at DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT PK_knowledge_chunks PRIMARY KEY CLUSTERED (id),
        CONSTRAINT FK_kc_document FOREIGN KEY (document_id) REFERENCES dbo.knowledge_documents (id) ON DELETE CASCADE
    );
    PRINT N'Created table dbo.knowledge_chunks.';
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_kc_document' AND object_id = OBJECT_ID(N'dbo.knowledge_chunks'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_kc_document ON dbo.knowledge_chunks (document_id, chunk_index);
END
GO

-- 8. Table: dbo.studio_ai_conversations (V3 — Persistent User-Isolated Studio AI Conversations)
IF OBJECT_ID(N'dbo.studio_ai_conversations', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.studio_ai_conversations (
        id            BIGINT IDENTITY(1,1) NOT NULL,
        user_id       BIGINT               NOT NULL,
        title         NVARCHAR(200)        NOT NULL,
        topic         NVARCHAR(300)        NULL,
        channel_name  NVARCHAR(120)        NULL,
        active        BIT                  NOT NULL CONSTRAINT DF_saic_active DEFAULT (1),
        created_at    DATETIME2(6)         NOT NULL CONSTRAINT DF_saic_created_at DEFAULT (SYSUTCDATETIME()),
        updated_at    DATETIME2(6)         NOT NULL CONSTRAINT DF_saic_updated_at DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT PK_studio_ai_conversations PRIMARY KEY CLUSTERED (id),
        CONSTRAINT FK_saic_user FOREIGN KEY (user_id) REFERENCES dbo.users (id) ON DELETE CASCADE
    );
    PRINT N'Created table dbo.studio_ai_conversations.';
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_sai_conv_user_updated' AND object_id = OBJECT_ID(N'dbo.studio_ai_conversations'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_sai_conv_user_updated ON dbo.studio_ai_conversations (user_id, updated_at DESC);
END
GO

-- 9. Table: dbo.studio_ai_messages (V3 — Persistent Messages & RAG Retrieval Metadata)
IF OBJECT_ID(N'dbo.studio_ai_messages', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.studio_ai_messages (
        id                 BIGINT IDENTITY(1,1) NOT NULL,
        conversation_id    BIGINT               NOT NULL,
        role               NVARCHAR(20)         NOT NULL,
        content            NVARCHAR(MAX)        NOT NULL,
        intent             NVARCHAR(60)         NULL,
        model_used         NVARCHAR(80)         NULL,
        rag_sources_json   NVARCHAR(2000)       NULL,
        rag_retrieval_mode NVARCHAR(40)         NULL,
        rag_chunk_count    INT                  NOT NULL CONSTRAINT DF_saim_rag_chunks DEFAULT (0),
        latency_ms         BIGINT               NULL,
        created_at         DATETIME2(6)         NOT NULL CONSTRAINT DF_saim_created_at DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT PK_studio_ai_messages PRIMARY KEY CLUSTERED (id),
        CONSTRAINT FK_saim_conversation FOREIGN KEY (conversation_id) REFERENCES dbo.studio_ai_conversations (id) ON DELETE CASCADE,
        CONSTRAINT CK_saim_role CHECK (role IN (N'user', N'assistant'))
    );
    PRINT N'Created table dbo.studio_ai_messages.';
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_sai_msg_conv_created' AND object_id = OBJECT_ID(N'dbo.studio_ai_messages'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_sai_msg_conv_created ON dbo.studio_ai_messages (conversation_id, created_at ASC);
END
GO

-- 10. Table: dbo.studio_ai_feedback (V3 — User Feedback & Response Ratings)
IF OBJECT_ID(N'dbo.studio_ai_feedback', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.studio_ai_feedback (
        id          BIGINT IDENTITY(1,1) NOT NULL,
        message_id  BIGINT               NOT NULL,
        user_id     BIGINT               NOT NULL,
        rating      INT                  NOT NULL,
        comment     NVARCHAR(1000)       NULL,
        created_at  DATETIME2(6)         NOT NULL CONSTRAINT DF_saif_created_at DEFAULT (SYSUTCDATETIME()),
        updated_at  DATETIME2(6)         NULL,
        CONSTRAINT PK_studio_ai_feedback PRIMARY KEY CLUSTERED (id),
        CONSTRAINT UQ_sai_feedback_msg_user UNIQUE (message_id, user_id),
        CONSTRAINT FK_saif_message FOREIGN KEY (message_id) REFERENCES dbo.studio_ai_messages (id) ON DELETE CASCADE,
        CONSTRAINT FK_saif_user FOREIGN KEY (user_id) REFERENCES dbo.users (id) ON DELETE NO ACTION,
        CONSTRAINT CK_saif_rating CHECK (rating BETWEEN -1 AND 5)
    );
    PRINT N'Created table dbo.studio_ai_feedback.';
END
GO

-- 11. Table: dbo.studio_ai_audit_logs (V3 — Studio AI Usage & Security Audit Trail)
IF OBJECT_ID(N'dbo.studio_ai_audit_logs', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.studio_ai_audit_logs (
        id               BIGINT IDENTITY(1,1) NOT NULL,
        user_id          BIGINT               NULL,
        user_email       NVARCHAR(180)        NULL,
        conversation_id  BIGINT               NULL,
        action           NVARCHAR(60)         NOT NULL,
        intent           NVARCHAR(60)         NULL,
        model_used       NVARCHAR(80)         NULL,
        rag_chunk_count  INT                  NOT NULL CONSTRAINT DF_saia_rag_chunks DEFAULT (0),
        status           NVARCHAR(30)         NOT NULL,
        details          NVARCHAR(1000)       NULL,
        created_at       DATETIME2(6)         NOT NULL CONSTRAINT DF_saia_created_at DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT PK_studio_ai_audit_logs PRIMARY KEY CLUSTERED (id)
    );
    PRINT N'Created table dbo.studio_ai_audit_logs.';
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_sai_audit_user' AND object_id = OBJECT_ID(N'dbo.studio_ai_audit_logs'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_sai_audit_user ON dbo.studio_ai_audit_logs (user_id, created_at DESC);
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_sai_audit_created' AND object_id = OBJECT_ID(N'dbo.studio_ai_audit_logs'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_sai_audit_created ON dbo.studio_ai_audit_logs (created_at DESC);
END
GO

PRINT N'TechNovaTagStudio V1+V2+V3 schema provisioning complete.';
GO
