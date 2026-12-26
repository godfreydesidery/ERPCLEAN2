-- V144: multi-buy, happy hour, customer group; the offer on each sale line; bill discount reason
SET LOCAL lock_timeout = '10s';

ALTER TABLE promotions
    ADD COLUMN run_days            SMALLINT NOT NULL DEFAULT 127,   -- bits: 1 = Monday ... 64 = Sunday
    ADD COLUMN start_time          TIME,                            -- company time; both or neither
    ADD COLUMN end_time            TIME,                            -- before start_time = past midnight
    ADD COLUMN target_segment      VARCHAR(20),                     -- NULL = every customer
    ADD COLUMN unit_id             BIGINT,                          -- NULL = base unit
    ADD COLUMN buy_qty             NUMERIC(19,6),                   -- X, or N in "N for a price"
    ADD COLUMN get_qty             NUMERIC(19,6),                   -- Y
    ADD COLUMN below_cost_allowed_by BIGINT,                        -- who allowed it; NULL = usual limit
    DROP CONSTRAINT chk_promotion_target,
    ADD CONSTRAINT chk_promotion_target CHECK (target IN ('PRODUCT','PRODUCTS','CATEGORY','ALL')),
    DROP CONSTRAINT chk_promotion_target_ref,
    ADD CONSTRAINT chk_promotion_target_ref CHECK (
        (target = 'PRODUCT' AND target_product_id IS NOT NULL)
        OR (target = 'CATEGORY' AND target_category IS NOT NULL)
        OR target IN ('ALL','PRODUCTS')),
    DROP CONSTRAINT chk_promotion_effect,
    ADD CONSTRAINT chk_promotion_effect CHECK (effect IN (
        'PERCENT_DISCOUNT','AMOUNT_DISCOUNT','OVERRIDE_PRICE','BUY_X_GET_Y','N_FOR_PRICE')),
    -- BUY_X_GET_Y: effect_value = percent off the Y units (100 = free). N_FOR_PRICE: the price of N.
    ADD CONSTRAINT chk_promotion_multi_buy CHECK (
        (effect <> 'BUY_X_GET_Y' OR (buy_qty IS NOT NULL AND get_qty IS NOT NULL
             AND buy_qty > 0 AND get_qty > 0 AND effect_value BETWEEN 0 AND 100))
        AND (effect <> 'N_FOR_PRICE' OR (buy_qty IS NOT NULL AND buy_qty > 1))),
    ADD CONSTRAINT chk_promotion_days  CHECK (run_days BETWEEN 1 AND 127),
    ADD CONSTRAINT chk_promotion_hours CHECK (
        (start_time IS NULL) = (end_time IS NULL) AND (start_time IS NULL OR start_time <> end_time)),
    ADD CONSTRAINT chk_promotion_segment CHECK (
        target_segment IS NULL OR target_segment IN ('RETAIL','WHOLESALE','GOVERNMENT','OTHER')),
    ADD CONSTRAINT fk_promotion_unit FOREIGN KEY (unit_id) REFERENCES units_of_measure (id);

CREATE TABLE promotion_products (
    promotion_id  BIGINT NOT NULL,
    product_id    BIGINT NOT NULL,
    PRIMARY KEY (promotion_id, product_id),
    CONSTRAINT fk_promotion_product_promotion FOREIGN KEY (promotion_id) REFERENCES promotions (id),
    CONSTRAINT fk_promotion_product_product   FOREIGN KEY (product_id)   REFERENCES products (id)
);
CREATE INDEX ix_promotion_products_product ON promotion_products (product_id);

ALTER TABLE promotion_usages ADD COLUMN reversed_at TIMESTAMPTZ;    -- sale voided: use given back
CREATE UNIQUE INDEX ux_promotion_usages_order ON promotion_usages (promotion_id, order_uid)
    WHERE order_uid IS NOT NULL;
CREATE INDEX ix_promotion_usages_used_at ON promotion_usages (company_id, used_at);

ALTER TABLE sales_settings ADD COLUMN offers_enabled BOOLEAN NOT NULL DEFAULT false;

ALTER TABLE sales_invoices
    ADD COLUMN bill_discount_amount NUMERIC(19,4),                  -- already inside the line discounts
    ADD COLUMN bill_discount_reason VARCHAR(20);

ALTER TABLE sales_invoice_lines
    ADD COLUMN promotion_id              BIGINT,                    -- soft key, as target_customer_id
    ADD COLUMN promotion_name            VARCHAR(120),              -- as printed on the day
    ADD COLUMN promotion_discount_amount NUMERIC(19,4);             -- part of line_discount_amount
