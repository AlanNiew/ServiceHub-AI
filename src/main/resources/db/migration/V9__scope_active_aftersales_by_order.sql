-- Keep one active after-sales request per order instead of globally across all orders.
UPDATE aftersales_application
SET active_key = CONCAT('order-', order_id)
WHERE active_key IS NOT NULL;
