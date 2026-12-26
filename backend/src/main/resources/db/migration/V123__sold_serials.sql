-- ============================================================================
-- V123 — The IMEI / serial handed over on each sale line (#488).
-- DDL approved by the owner 2026-12-26. Additive only, no backfill.
-- ============================================================================

-- the exact unit (IMEI / serial) handed over on a sale or a delivery.
-- New table. The two foreign keys lock sales_invoice_lines and delivery_lines
-- (SHARE ROW EXCLUSIVE: reads continue, writes wait) only while the empty table is created.
SET LOCAL lock_timeout = '10s';

CREATE TABLE sold_serials (
    id                     BIGSERIAL    PRIMARY KEY,
    uid                    VARCHAR(26)  NOT NULL,
    company_id             BIGINT       NOT NULL,
    branch_id              BIGINT       NOT NULL,              -- selling branch
    sales_invoice_line_id  BIGINT,                             -- POS / direct invoice
    delivery_line_id       BIGINT,                             -- order-based sale
    product_id             BIGINT       NOT NULL,
    serial_number          VARCHAR(80)  NOT NULL,              -- trimmed, upper case
    warranty_months        SMALLINT,                           -- snapshot at sale
    warranty_until         DATE,                               -- last day covered; NULL = none
    released_at            TIMESTAMPTZ,                        -- set on void or return
    released_reason        VARCHAR(10),
    released_document_uid  VARCHAR(26),                        -- the return or voided document
    version                BIGINT       NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by             BIGINT,
    updated_at             TIMESTAMPTZ,
    updated_by             BIGINT,
    CONSTRAINT uq_sold_serial_uid        UNIQUE (uid),
    CONSTRAINT fk_sold_serial_inv_line   FOREIGN KEY (sales_invoice_line_id) REFERENCES sales_invoice_lines (id),
    CONSTRAINT fk_sold_serial_dlv_line   FOREIGN KEY (delivery_line_id)      REFERENCES delivery_lines (id),
    CONSTRAINT chk_sold_serial_source    CHECK (num_nonnulls(sales_invoice_line_id, delivery_line_id) = 1),
    CONSTRAINT chk_sold_serial_number    CHECK (btrim(serial_number) <> ''),
    CONSTRAINT chk_sold_serial_warranty  CHECK (warranty_until IS NULL OR warranty_months IS NOT NULL),
    CONSTRAINT chk_sold_serial_reason    CHECK (released_reason IN ('VOID', 'RETURN')),
    CONSTRAINT chk_sold_serial_released  CHECK ((released_at IS NULL) = (released_reason IS NULL))
);
-- One live sale per unit: stops two tills selling the same IMEI at the same moment.
CREATE UNIQUE INDEX uq_sold_serial_live ON sold_serials (company_id, product_id, serial_number)
    WHERE released_at IS NULL;
CREATE INDEX ix_sold_serials_number   ON sold_serials (company_id, serial_number);
CREATE INDEX ix_sold_serials_inv_line ON sold_serials (sales_invoice_line_id) WHERE sales_invoice_line_id IS NOT NULL;
CREATE INDEX ix_sold_serials_dlv_line ON sold_serials (delivery_line_id)      WHERE delivery_line_id IS NOT NULL;
