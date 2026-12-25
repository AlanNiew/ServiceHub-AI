CREATE TABLE product_catalog (
    product_id   VARCHAR(32)  PRIMARY KEY,
    product_name VARCHAR(128) NOT NULL,
    category     VARCHAR(32)  NOT NULL,
    price        DECIMAL(12, 2) NOT NULL,
    stock        INT          NOT NULL DEFAULT 0,
    enabled      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_product_catalog_category_enabled ON product_catalog (category, enabled);
