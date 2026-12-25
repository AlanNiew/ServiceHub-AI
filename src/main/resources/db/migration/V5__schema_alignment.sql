-- V5: align columns used by the domain mappers with the initial schema.
ALTER TABLE customer_order ADD COLUMN status_reason VARCHAR(255) NULL;
ALTER TABLE customer_order ADD COLUMN payment_method VARCHAR(32) NULL;
ALTER TABLE order_item ADD COLUMN sku_name VARCHAR(64) NULL;
ALTER TABLE order_item ADD COLUMN category VARCHAR(32) NULL;
ALTER TABLE logistics_order ADD COLUMN last_sync_at TIMESTAMP NULL;
ALTER TABLE logistics_track ADD COLUMN tracking_no VARCHAR(64) NULL;
