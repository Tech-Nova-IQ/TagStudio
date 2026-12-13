-- =============================================================================
-- Flyway Migration V2: Studio AI Knowledge Base & RAG Vector Storage (SQL Server)
-- Strictly additive to V1 schema. Zero destructive changes.
-- =============================================================================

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
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_kd_category_active' AND object_id = OBJECT_ID(N'dbo.knowledge_documents'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_kd_category_active ON dbo.knowledge_documents (category, active);
END;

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
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_kc_document' AND object_id = OBJECT_ID(N'dbo.knowledge_chunks'))
BEGIN
    CREATE NONCLUSTERED INDEX idx_kc_document ON dbo.knowledge_chunks (document_id, chunk_index);
END;
