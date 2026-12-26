-- ============================================================================
-- V125 — Find an IMEI without knowing its product (#488).
-- DDL approved by the owner 2026-12-26. Additive only, no backfill.
-- ============================================================================

-- find an IMEI without knowing the product. SHARE lock: reads continue, writes to
-- stock_serials wait for the build (milliseconds; only serial-tracked receipts write here).
SET LOCAL lock_timeout = '10s';

CREATE INDEX ix_stock_serials_company_number ON stock_serials (company_id, serial_number);
