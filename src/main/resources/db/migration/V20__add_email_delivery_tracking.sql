ALTER TABLE payment_orders
    ADD COLUMN IF NOT EXISTS receipt_email_sent_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS order_notification_sent_at TIMESTAMP;
