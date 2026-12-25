-- =====================================================================
-- V3: chat sessions/messages, tool call logs, AI call logs, audit logs
-- =====================================================================

CREATE TABLE chat_session (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    session_no      VARCHAR(40)  NOT NULL,
    user_id         BIGINT       NOT NULL,
    title           VARCHAR(128) NOT NULL,
    context_json    TEXT         NULL,
    last_message_at TIMESTAMP    NULL,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_chat_session_no UNIQUE (session_no)
);
CREATE INDEX idx_chat_session_user ON chat_session (user_id);

CREATE TABLE chat_message (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    session_id        BIGINT       NOT NULL,
    user_id           BIGINT       NOT NULL,
    role              VARCHAR(16)  NOT NULL,
    content           TEXT         NOT NULL,
    intent            VARCHAR(128) NULL,
    citations_json    TEXT         NULL,
    tool_calls_json   TEXT         NULL,
    degraded          BOOLEAN      NOT NULL DEFAULT FALSE,
    prompt_version    VARCHAR(16)  NULL,
    trace_id          VARCHAR(64)  NULL,
    prompt_tokens     INT          NOT NULL DEFAULT 0,
    completion_tokens INT          NOT NULL DEFAULT 0,
    created_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_chat_message_session ON chat_message (session_id);

CREATE TABLE chat_tool_call_log (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    trace_id      VARCHAR(64)  NULL,
    session_id    BIGINT       NULL,
    message_id    BIGINT       NULL,
    user_id       BIGINT       NULL,
    tool_name     VARCHAR(64)  NOT NULL,
    args_digest   VARCHAR(500) NULL,
    result_digest VARCHAR(500) NULL,
    success       BOOLEAN      NOT NULL DEFAULT TRUE,
    duration_ms   BIGINT       NOT NULL DEFAULT 0,
    error_message VARCHAR(500) NULL,
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_tool_call_session ON chat_tool_call_log (session_id);
CREATE INDEX idx_tool_call_name ON chat_tool_call_log (tool_name);
CREATE INDEX idx_tool_call_time ON chat_tool_call_log (created_at);

CREATE TABLE ai_call_log (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    trace_id          VARCHAR(64)  NULL,
    user_id           BIGINT       NULL,
    session_id        BIGINT       NULL,
    scene             VARCHAR(24)  NOT NULL,
    provider          VARCHAR(24)  NOT NULL,
    model             VARCHAR(64)  NOT NULL,
    prompt_version    VARCHAR(16)  NULL,
    duration_ms       BIGINT       NOT NULL DEFAULT 0,
    prompt_tokens     INT          NOT NULL DEFAULT 0,
    completion_tokens INT          NOT NULL DEFAULT 0,
    total_tokens      INT          NOT NULL DEFAULT 0,
    status            VARCHAR(20)  NOT NULL,
    error_message     VARCHAR(500) NULL,
    created_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_ai_call_time ON ai_call_log (created_at);
CREATE INDEX idx_ai_call_scene ON ai_call_log (scene);
CREATE INDEX idx_ai_call_user ON ai_call_log (user_id);

CREATE TABLE operation_audit_log (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    trace_id      VARCHAR(64)   NULL,
    user_id       BIGINT        NULL,
    username      VARCHAR(64)   NULL,
    role          VARCHAR(20)   NULL,
    action        VARCHAR(64)   NOT NULL,
    resource_type VARCHAR(32)   NULL,
    resource_id   VARCHAR(64)   NULL,
    detail        VARCHAR(1000) NULL,
    result        VARCHAR(16)   NOT NULL DEFAULT 'SUCCESS',
    ip            VARCHAR(64)   NULL,
    created_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_audit_action ON operation_audit_log (action);
CREATE INDEX idx_audit_user ON operation_audit_log (user_id);
CREATE INDEX idx_audit_time ON operation_audit_log (created_at);
