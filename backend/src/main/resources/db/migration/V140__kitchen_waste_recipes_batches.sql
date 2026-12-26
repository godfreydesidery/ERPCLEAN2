-- V140: kitchen waste, recipe yield, and food prepared in batches
SET LOCAL lock_timeout = '10s';

ALTER TABLE stock_write_offs
    DROP CONSTRAINT chk_stock_write_off_reason,
    ADD CONSTRAINT chk_stock_write_off_reason CHECK (
        reason_code IN ('EXPIRY','DAMAGE','RECALL','SHRINKAGE','WASTE','STAFF_MEAL','OTHER'));

ALTER TABLE restaurant_order_lines
    ADD COLUMN void_outcome VARCHAR(10),                               -- was the voided food cooked? NULL = not asked
    ADD CONSTRAINT chk_restaurant_order_line_outcome CHECK (
        void_outcome IS NULL OR (void_outcome IN ('MADE','NOT_MADE') AND status = 'VOIDED'));

ALTER TABLE product_components
    ADD COLUMN yield_percent NUMERIC(5,2) NOT NULL DEFAULT 100,        -- what is left after peeling, trimming, cooking
    ADD CONSTRAINT chk_product_component_yield CHECK (yield_percent > 0 AND yield_percent <= 100);

ALTER TABLE products
    ADD COLUMN made_in_batches BOOLEAN NOT NULL DEFAULT false;         -- sauce, dough: made first, then used from stock

CREATE TABLE kitchen_batches (
    id                BIGSERIAL     PRIMARY KEY,
    uid               VARCHAR(26)   NOT NULL,
    company_id        BIGINT        NOT NULL,
    branch_id         BIGINT        NOT NULL,
    location_id       BIGINT        NOT NULL,
    batch_number      VARCHAR(30)   NOT NULL,
    product_id        BIGINT        NOT NULL,
    quantity          NUMERIC(19,6) NOT NULL,                          -- in the product's base unit
    unit_cost_amount  NUMERIC(19,4) NOT NULL,
    total_cost_amount NUMERIC(19,4) NOT NULL,
    lot_number        VARCHAR(60),
    expiry_date       DATE,
    note              VARCHAR(255),
    movement_uid      VARCHAR(26),
    idempotency_key   VARCHAR(64),
    status            VARCHAR(10)   NOT NULL DEFAULT 'POSTED',
    reversed_at       TIMESTAMPTZ,
    reversed_by       BIGINT,
    reverse_reason    VARCHAR(255),
    version           BIGINT        NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by        BIGINT,
    updated_at        TIMESTAMPTZ,
    updated_by        BIGINT,
    CONSTRAINT uq_kitchen_batch_uid      UNIQUE (uid),
    CONSTRAINT uq_kitchen_batch_number   UNIQUE (company_id, batch_number),
    CONSTRAINT uq_kitchen_batch_key      UNIQUE (company_id, idempotency_key),
    CONSTRAINT fk_kitchen_batch_company  FOREIGN KEY (company_id)  REFERENCES companies (id),
    CONSTRAINT fk_kitchen_batch_branch   FOREIGN KEY (branch_id)   REFERENCES branches (id),
    CONSTRAINT fk_kitchen_batch_location FOREIGN KEY (location_id) REFERENCES stock_locations (id),
    CONSTRAINT fk_kitchen_batch_product  FOREIGN KEY (product_id)  REFERENCES products (id),
    CONSTRAINT chk_kitchen_batch_qty     CHECK (quantity > 0 AND unit_cost_amount >= 0 AND total_cost_amount >= 0),
    CONSTRAINT chk_kitchen_batch_status  CHECK (status IN ('POSTED','REVERSED')),
    CONSTRAINT chk_kitchen_batch_reverse CHECK (
        (status = 'REVERSED') = (reversed_at IS NOT NULL AND reversed_by IS NOT NULL AND reverse_reason IS NOT NULL))
);
CREATE INDEX ix_kitchen_batches_list ON kitchen_batches (company_id, branch_id, created_at DESC);

CREATE TABLE kitchen_batch_lines (
    id                BIGSERIAL     PRIMARY KEY,
    uid               VARCHAR(26)   NOT NULL,
    kitchen_batch_id  BIGINT        NOT NULL,
    line_no           SMALLINT      NOT NULL,
    product_id        BIGINT        NOT NULL,
    planned_quantity  NUMERIC(19,6) NOT NULL,                          -- what the recipe says
    quantity          NUMERIC(19,6) NOT NULL,                          -- what was really used
    unit_cost_amount  NUMERIC(19,4),
    value_amount      NUMERIC(19,4),
    movement_uid      VARCHAR(26),
    CONSTRAINT uq_kitchen_batch_line_uid    UNIQUE (uid),
    CONSTRAINT uq_kitchen_batch_line_no     UNIQUE (kitchen_batch_id, line_no),
    CONSTRAINT fk_kitchen_batch_line_batch  FOREIGN KEY (kitchen_batch_id) REFERENCES kitchen_batches (id),
    CONSTRAINT fk_kitchen_batch_line_product FOREIGN KEY (product_id)      REFERENCES products (id),
    CONSTRAINT chk_kitchen_batch_line_qty   CHECK (planned_quantity >= 0 AND quantity > 0)
);
