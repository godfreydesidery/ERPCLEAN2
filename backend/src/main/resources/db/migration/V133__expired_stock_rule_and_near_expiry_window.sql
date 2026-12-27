-- V133: expired-stock rule and near-expiry window
SET LOCAL lock_timeout = '10s';

ALTER TABLE sales_settings
    ADD COLUMN expired_stock_action VARCHAR(16) NOT NULL DEFAULT 'APPROVE',
    ADD COLUMN allow_batch_choice   BOOLEAN     NOT NULL DEFAULT false,
    ADD COLUMN near_expiry_days     INTEGER     NOT NULL DEFAULT 90,
    ADD CONSTRAINT chk_sales_settings_expired_stock_action CHECK (expired_stock_action IN ('APPROVE','BLOCK')),
    ADD CONSTRAINT chk_sales_settings_near_expiry_days     CHECK (near_expiry_days BETWEEN 1 AND 730);

ALTER TABLE products
    ADD COLUMN near_expiry_days INTEGER,               -- NULL = the company's window
    ADD CONSTRAINT chk_product_near_expiry_days CHECK (near_expiry_days IS NULL OR near_expiry_days BETWEEN 1 AND 730);
