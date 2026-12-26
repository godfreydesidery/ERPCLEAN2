-- ============================================================================
-- V129 — Exchange link and damaged goods on till returns (#503 G-45).
-- DDL approved by the owner 2026-12-26. Additive only, no backfill.
-- ============================================================================

SET LOCAL lock_timeout = '10s';
ALTER TABLE pos_sale_returns
    ADD COLUMN exchange_invoice_uid VARCHAR(26);
ALTER TABLE pos_sale_return_lines
    ADD COLUMN disposition VARCHAR(20) NOT NULL DEFAULT 'SELLABLE',
    ADD CONSTRAINT chk_pos_sale_return_line_disposition
        CHECK (disposition IN ('SELLABLE', 'DAMAGED'));
