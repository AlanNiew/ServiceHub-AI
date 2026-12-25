-- =====================================================================
-- V2: knowledge base, documents, chunks
-- =====================================================================

CREATE TABLE kb_base (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(64) NOT NULL,
    description VARCHAR(255),
    enabled     BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_kb_base_name UNIQUE (name)
);

CREATE TABLE kb_document (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    base_id       BIGINT       NOT NULL DEFAULT 1,
    title         VARCHAR(128) NOT NULL,
    filename      VARCHAR(255) NOT NULL,
    file_type     VARCHAR(16)  NOT NULL,
    file_size     BIGINT       NOT NULL DEFAULT 0,
    content_hash  VARCHAR(64)  NOT NULL,
    status        VARCHAR(16)  NOT NULL,
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    chunk_count   INT          NOT NULL DEFAULT 0,
    error_message VARCHAR(500) NULL,
    uploaded_by   BIGINT       NULL,
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_kb_document_hash_base UNIQUE (base_id, content_hash)
);
CREATE INDEX idx_kb_document_status ON kb_document (status);
CREATE INDEX idx_kb_document_base ON kb_document (base_id);

CREATE TABLE kb_chunk (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    document_id BIGINT       NOT NULL,
    chunk_index INT          NOT NULL,
    section     VARCHAR(255) NULL,
    content     TEXT         NOT NULL,
    char_count  INT          NOT NULL DEFAULT 0,
    vector_id   VARCHAR(64)  NOT NULL,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_kb_chunk_document ON kb_chunk (document_id);
CREATE INDEX idx_kb_chunk_vector ON kb_chunk (vector_id);
