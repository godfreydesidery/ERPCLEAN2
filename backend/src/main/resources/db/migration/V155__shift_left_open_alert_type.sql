-- V155: allow the "shift left open" alert type (ADR-0091).
-- Structure only: no row is added or changed. The new list contains every value of the old one (V135),
-- so every existing row passes. The application adds the alert to each company when it starts.
SET LOCAL lock_timeout = '10s';

ALTER TABLE notification_types DROP CONSTRAINT chk_notification_type_key;
ALTER TABLE notification_types ADD CONSTRAINT chk_notification_type_key CHECK (type_key IN (
    'LOW_STOCK','INVOICE_OVERDUE','PAYMENT_RECEIVED','APPROVAL_PENDING',
    'GOODS_RECEIVED','DELIVERY_CONFIRMED','NEAR_EXPIRY','SHIFT_LEFT_OPEN'));
