-- ============================================================================
-- V128 — How many days after the sale a till may take goods back (#503 G-45).
-- NULL or 0 = only while the selling shift is open, as before.
-- DDL approved by the owner 2026-12-26. Additive only, no backfill.
-- ============================================================================

SET LOCAL lock_timeout = '10s';
ALTER TABLE sales_settings
    ADD COLUMN pos_return_days INTEGER,
    ADD CONSTRAINT ck_sales_settings_pos_return_days
        CHECK (pos_return_days IS NULL OR pos_return_days BETWEEN 0 AND 365);
