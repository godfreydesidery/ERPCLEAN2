-- V134: stock write-off document
SET LOCAL lock_timeout = '10s';

CREATE TABLE stock_write_offs (
    id                 BIGSERIAL     PRIMARY KEY,
    uid                VARCHAR(26)   NOT NULL,
    company_id         BIGINT        NOT NULL,
    branch_id          BIGINT        NOT NULL,
    location_id        BIGINT        NOT NULL,
    write_off_number   VARCHAR(40)   NOT NULL,
    reason_code        VARCHAR(20)   NOT NULL,
    note               VARCHAR(500),
    status             VARCHAR(12)   NOT NULL DEFAULT 'DRAFT',
    submitted_at       TIMESTAMPTZ,
    submitted_by       BIGINT,
    decided_at         TIMESTAMPTZ,
    decided_by         BIGINT,
    decision_note      VARCHAR(500),
    claim_supplier_id  BIGINT,
    claim_status       VARCHAR(10)   NOT NULL DEFAULT 'NONE',
    claim_reference    VARCHAR(60),
    version            BIGINT        NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by         BIGINT,
    updated_at         TIMESTAMPTZ,
    updated_by         BIGINT,
    CONSTRAINT uq_stock_write_off_uid      UNIQUE (uid),
    CONSTRAINT uq_stock_write_off_number   UNIQUE (company_id, write_off_number),
    CONSTRAINT fk_stock_write_off_company  FOREIGN KEY (company_id)  REFERENCES companies (id),
    CONSTRAINT fk_stock_write_off_branch   FOREIGN KEY (branch_id)   REFERENCES branches (id),
    CONSTRAINT fk_stock_write_off_location FOREIGN KEY (location_id) REFERENCES stock_locations (id),
    CONSTRAINT chk_stock_write_off_reason  CHECK (reason_code IN ('EXPIRY','DAMAGE','RECALL','OTHER')),
    CONSTRAINT chk_stock_write_off_status  CHECK (status IN ('DRAFT','SUBMITTED','POSTED','REJECTED','CANCELLED')),
    CONSTRAINT chk_stock_write_off_claim   CHECK (claim_status IN ('NONE','OPEN','ACCEPTED','REFUSED')
                                                  AND (claim_status = 'NONE' OR claim_supplier_id IS NOT NULL))
);
CREATE INDEX ix_stock_write_offs_list ON stock_write_offs (company_id, branch_id, created_at DESC);

CREATE TABLE stock_write_off_lines (
    id                  BIGSERIAL     PRIMARY KEY,
    uid                 VARCHAR(26)   NOT NULL,
    stock_write_off_id  BIGINT        NOT NULL,
    line_no             SMALLINT      NOT NULL,
    product_id          BIGINT        NOT NULL,
    product_code        VARCHAR(40)   NOT NULL,
    product_name        VARCHAR(200)  NOT NULL,
    stock_batch_id      BIGINT,                      -- NULL = stock with no batch
    qty_in_base         NUMERIC(19,6) NOT NULL,
    unit_cost_amount    NUMERIC(19,4),               -- set when posted
    value_amount        NUMERIC(19,4),               -- set when posted
    movement_uid        VARCHAR(26),
    CONSTRAINT uq_stock_write_off_line_uid     UNIQUE (uid),
    CONSTRAINT uq_stock_write_off_line_no      UNIQUE (stock_write_off_id, line_no),
    CONSTRAINT fk_stock_write_off_line_doc     FOREIGN KEY (stock_write_off_id) REFERENCES stock_write_offs (id),
    CONSTRAINT fk_stock_write_off_line_product FOREIGN KEY (product_id)         REFERENCES products (id),
    CONSTRAINT fk_stock_write_off_line_batch   FOREIGN KEY (stock_batch_id)     REFERENCES stock_batches (id),
    CONSTRAINT chk_stock_write_off_line_qty    CHECK (qty_in_base > 0)
);
