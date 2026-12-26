-- V132: which batch every stock movement took from or put into, and which batch a sale line sold
SET LOCAL lock_timeout = '10s';

CREATE TABLE stock_batch_entries (
    id                 BIGSERIAL     PRIMARY KEY,
    uid                VARCHAR(26)   NOT NULL,
    company_id         BIGINT        NOT NULL,
    branch_id          BIGINT        NOT NULL,
    stock_batch_id     BIGINT        NOT NULL,
    stock_movement_id  BIGINT,                      -- NULL only for ASSIGN
    entry_kind         VARCHAR(10)   NOT NULL,      -- MOVEMENT | ASSIGN
    quantity           NUMERIC(19,6) NOT NULL,      -- + into the batch, - out of it
    note               VARCHAR(500),
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by         BIGINT,
    CONSTRAINT uq_stock_batch_entry_uid   UNIQUE (uid),
    CONSTRAINT fk_stock_batch_entry_batch FOREIGN KEY (stock_batch_id)    REFERENCES stock_batches (id),
    CONSTRAINT fk_stock_batch_entry_move  FOREIGN KEY (stock_movement_id) REFERENCES stock_movements (id),
    CONSTRAINT chk_stock_batch_entry_qty  CHECK (quantity <> 0),
    CONSTRAINT chk_stock_batch_entry_kind CHECK (
        (entry_kind = 'MOVEMENT' AND stock_movement_id IS NOT NULL) OR
        (entry_kind = 'ASSIGN'   AND stock_movement_id IS NULL))
);
CREATE INDEX ix_stock_batch_entries_batch ON stock_batch_entries (stock_batch_id, id);
CREATE UNIQUE INDEX uq_stock_batch_entry_move
    ON stock_batch_entries (stock_movement_id, stock_batch_id) WHERE stock_movement_id IS NOT NULL;

CREATE TABLE sale_line_batches (
    id                     BIGSERIAL     PRIMARY KEY,
    uid                    VARCHAR(26)   NOT NULL,
    company_id             BIGINT        NOT NULL,
    branch_id              BIGINT        NOT NULL,
    sales_invoice_line_id  BIGINT,
    delivery_line_id       BIGINT,
    product_id             BIGINT        NOT NULL,
    lot_number             VARCHAR(60)   NOT NULL,
    expiry_date            DATE,                       -- copied at sale, for the receipt
    qty_in_base            NUMERIC(19,6) NOT NULL,
    chosen_by_user         BOOLEAN       NOT NULL DEFAULT false,
    expired_authorised_by  BIGINT,                     -- who allowed an expired batch
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by             BIGINT,
    CONSTRAINT uq_sale_line_batch_uid      UNIQUE (uid),
    CONSTRAINT fk_sale_line_batch_inv_line FOREIGN KEY (sales_invoice_line_id) REFERENCES sales_invoice_lines (id),
    CONSTRAINT fk_sale_line_batch_dlv_line FOREIGN KEY (delivery_line_id)      REFERENCES delivery_lines (id),
    CONSTRAINT chk_sale_line_batch_source  CHECK (num_nonnulls(sales_invoice_line_id, delivery_line_id) = 1),
    CONSTRAINT chk_sale_line_batch_qty     CHECK (qty_in_base > 0)
);
CREATE INDEX ix_sale_line_batches_inv_line ON sale_line_batches (sales_invoice_line_id) WHERE sales_invoice_line_id IS NOT NULL;
CREATE INDEX ix_sale_line_batches_dlv_line ON sale_line_batches (delivery_line_id)      WHERE delivery_line_id IS NOT NULL;
CREATE INDEX ix_sale_line_batches_lot      ON sale_line_batches (company_id, product_id, lot_number);

ALTER TABLE stock_transfer_lines ADD COLUMN lot_number VARCHAR(60);   -- NULL = earliest expiry first
