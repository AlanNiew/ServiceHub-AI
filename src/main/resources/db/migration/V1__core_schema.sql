-- =====================================================================
-- V1: users, orders, order items, logistics, aftersales, approval, refund
-- Compatible with MySQL 8 and H2 (MODE=MySQL)
-- =====================================================================

CREATE TABLE app_user (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(64)  NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    display_name  VARCHAR(64)  NOT NULL,
    phone         VARCHAR(32),
    email         VARCHAR(128),
    role          VARCHAR(20)  NOT NULL,
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_app_user_username UNIQUE (username)
);

CREATE TABLE customer_order (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_no         VARCHAR(32)    NOT NULL,
    user_id          BIGINT         NOT NULL,
    status           VARCHAR(24)    NOT NULL,
    category         VARCHAR(20)    NOT NULL DEFAULT 'NORMAL',
    total_amount     DECIMAL(12, 2) NOT NULL,
    discount_amount  DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    payable_amount   DECIMAL(12, 2) NOT NULL,
    refunded_amount  DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    payment_status   VARCHAR(20)    NOT NULL,
    receiver_name    VARCHAR(64),
    receiver_phone   VARCHAR(32),
    receiver_address VARCHAR(255),
    order_time       TIMESTAMP      NOT NULL,
    pay_time         TIMESTAMP      NULL,
    ship_time        TIMESTAMP      NULL,
    complete_time    TIMESTAMP      NULL,
    cancel_time      TIMESTAMP      NULL,
    buyer_note       VARCHAR(255),
    version          INT            NOT NULL DEFAULT 0,
    created_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_customer_order_no UNIQUE (order_no)
);
CREATE INDEX idx_customer_order_user ON customer_order (user_id);
CREATE INDEX idx_customer_order_status ON customer_order (status);
CREATE INDEX idx_customer_order_time ON customer_order (order_time);

CREATE TABLE order_item (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id     BIGINT         NOT NULL,
    product_id   VARCHAR(32)    NOT NULL,
    product_name VARCHAR(128)   NOT NULL,
    sku          VARCHAR(64),
    unit_price   DECIMAL(12, 2) NOT NULL,
    quantity     INT            NOT NULL,
    subtotal     DECIMAL(12, 2) NOT NULL,
    created_at   TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_order_item_order ON order_item (order_id);

CREATE TABLE logistics_order (
    id                    BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id              BIGINT       NOT NULL,
    order_no              VARCHAR(32)  NOT NULL,
    carrier               VARCHAR(64)  NOT NULL,
    tracking_no           VARCHAR(64)  NOT NULL,
    status                VARCHAR(24)  NOT NULL,
    latest_info           VARCHAR(255),
    shipped_at            TIMESTAMP    NULL,
    estimated_delivery_at TIMESTAMP    NULL,
    delivered_at          TIMESTAMP    NULL,
    created_at            TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at            TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_logistics_order_order UNIQUE (order_id)
);
CREATE INDEX idx_logistics_order_no ON logistics_order (order_no);

CREATE TABLE logistics_track (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    logistics_id BIGINT       NOT NULL,
    track_time   TIMESTAMP    NOT NULL,
    location     VARCHAR(128),
    description  VARCHAR(255) NOT NULL,
    created_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_logistics_track_logistics ON logistics_track (logistics_id);

CREATE TABLE aftersales_application (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    application_no   VARCHAR(32)    NOT NULL,
    order_id         BIGINT         NOT NULL,
    order_no         VARCHAR(32)    NOT NULL,
    user_id          BIGINT         NOT NULL,
    type             VARCHAR(20)    NOT NULL,
    reason           VARCHAR(255)   NOT NULL,
    description      VARCHAR(500),
    status           VARCHAR(24)    NOT NULL,
    requested_amount DECIMAL(12, 2) NOT NULL,
    eligible_amount  DECIMAL(12, 2) NOT NULL,
    approved_amount  DECIMAL(12, 2) NULL,
    idempotency_key  VARCHAR(128)   NULL,
    active_key       VARCHAR(64)    NULL,
    status_reason    VARCHAR(255)   NULL,
    approver_id      BIGINT         NULL,
    approved_at      TIMESTAMP      NULL,
    created_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_aftersales_application_no UNIQUE (application_no),
    CONSTRAINT uk_aftersales_user_idem UNIQUE (user_id, idempotency_key),
    CONSTRAINT uk_aftersales_active_key UNIQUE (active_key)
);
CREATE INDEX idx_aftersales_user ON aftersales_application (user_id);
CREATE INDEX idx_aftersales_order ON aftersales_application (order_no);
CREATE INDEX idx_aftersales_status ON aftersales_application (status);

CREATE TABLE approval_record (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    application_id BIGINT       NOT NULL,
    action         VARCHAR(16)  NOT NULL,
    operator_id    BIGINT       NOT NULL,
    operator_name  VARCHAR(64)  NOT NULL,
    operator_role  VARCHAR(20)  NOT NULL,
    remark         VARCHAR(500),
    created_at     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_approval_record_app ON approval_record (application_id);

CREATE TABLE refund_record (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    refund_no      VARCHAR(32)    NOT NULL,
    application_id BIGINT         NOT NULL,
    order_no       VARCHAR(32)    NOT NULL,
    user_id        BIGINT         NOT NULL,
    amount         DECIMAL(12, 2) NOT NULL,
    status         VARCHAR(16)    NOT NULL,
    fail_reason    VARCHAR(500)   NULL,
    retry_count    INT            NOT NULL DEFAULT 0,
    gateway_txn_no VARCHAR(64)    NULL,
    executed_at    TIMESTAMP      NULL,
    created_at     TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_refund_record_no UNIQUE (refund_no),
    CONSTRAINT uk_refund_record_app UNIQUE (application_id)
);
CREATE INDEX idx_refund_record_order ON refund_record (order_no);
