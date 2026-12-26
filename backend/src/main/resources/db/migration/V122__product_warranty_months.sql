-- ============================================================================
-- V122 — Warranty months per product (#488).
-- DDL approved by the owner 2026-12-26. Additive only, no backfill.
-- ============================================================================

-- warranty period per product. products: ACCESS EXCLUSIVE; no rewrite.
SET LOCAL lock_timeout = '10s';

ALTER TABLE products
    ADD COLUMN warranty_months SMALLINT,
    ADD CONSTRAINT chk_product_warranty_months
        CHECK (warranty_months IS NULL OR warranty_months BETWEEN 1 AND 120);
