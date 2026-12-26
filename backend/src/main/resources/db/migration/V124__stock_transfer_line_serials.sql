-- ============================================================================
-- V124 — The IMEIs that travel on a stock transfer (#488).
-- DDL approved by the owner 2026-12-26. Additive only, no backfill.
-- ============================================================================

-- which units travel on a stock transfer. Without it an IMEI stays at the sending branch
-- and the receiving branch could never sell it.
SET LOCAL lock_timeout = '10s';

CREATE TABLE stock_transfer_line_serials (
    id                      BIGSERIAL    PRIMARY KEY,
    uid                     VARCHAR(26)  NOT NULL,
    company_id              BIGINT       NOT NULL,
    stock_transfer_line_id  BIGINT       NOT NULL,
    serial_number           VARCHAR(80)  NOT NULL,
    received_at             TIMESTAMPTZ,                       -- NULL = still in transit
    version                 BIGINT       NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by              BIGINT,
    updated_at              TIMESTAMPTZ,
    updated_by              BIGINT,
    CONSTRAINT uq_stock_transfer_line_serial_uid UNIQUE (uid),
    CONSTRAINT uq_stock_transfer_line_serial     UNIQUE (stock_transfer_line_id, serial_number),
    CONSTRAINT fk_stock_transfer_line_serial     FOREIGN KEY (stock_transfer_line_id) REFERENCES stock_transfer_lines (id)
);
