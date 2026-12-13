-- =============================================================================
-- Flyway Migration V3: Studio AI Conversation, Message, Feedback & Audit Persistence
-- Strictly additive to V1 & V2 schemas. Reuses dbo.knowledge_documents & dbo.knowledge_chunks.
-- =============================================================================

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
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_sai_conv_user_updated' AND object_id = OBJECT_ID(N'dbo.studio_ai_conversations'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_sai_conv_user_updated ON dbo.studio_ai_conversations (user_id, updated_at DESC);
END;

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
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_sai_msg_conv_created' AND object_id = OBJECT_ID(N'dbo.studio_ai_messages'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_sai_msg_conv_created ON dbo.studio_ai_messages (conversation_id, created_at ASC);
END;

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
END;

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
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_sai_audit_user' AND object_id = OBJECT_ID(N'dbo.studio_ai_audit_logs'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_sai_audit_user ON dbo.studio_ai_audit_logs (user_id, created_at DESC);
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_sai_audit_created' AND object_id = OBJECT_ID(N'dbo.studio_ai_audit_logs'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_sai_audit_created ON dbo.studio_ai_audit_logs (created_at DESC);
END;
