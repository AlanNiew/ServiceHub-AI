-- Supports customer-scoped order time range filtering and staff status/time filtering.
CREATE INDEX idx_customer_order_user_time ON customer_order (user_id, order_time);
CREATE INDEX idx_customer_order_status_time ON customer_order (status, order_time);
