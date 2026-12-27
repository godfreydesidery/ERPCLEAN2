-- V139: sold-out list, service charge and delivery-fee settings, tips
SET LOCAL lock_timeout = '10s';

CREATE TABLE restaurant_settings (
    id                          BIGSERIAL     PRIMARY KEY,
    uid                         VARCHAR(26)   NOT NULL,
    company_id                  BIGINT        NOT NULL,
    branch_id                   BIGINT        NOT NULL,
    service_charge_percent      NUMERIC(5,2)  NOT NULL DEFAULT 0,      -- 0 = off
    service_charge_dine_in      BOOLEAN       NOT NULL DEFAULT true,
    service_charge_takeaway     BOOLEAN       NOT NULL DEFAULT false,
    service_charge_product_id   BIGINT,                                -- the bill line it is sold as
    delivery_fee_amount         NUMERIC(19,4) NOT NULL DEFAULT 0,      -- the usual fee, can be changed per order
    delivery_fee_product_id     BIGINT,
    version                     BIGINT        NOT NULL DEFAULT 0,
    created_at                  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by                  BIGINT,
    updated_at                  TIMESTAMPTZ,
    updated_by                  BIGINT,
    CONSTRAINT uq_restaurant_settings_uid      UNIQUE (uid),
    CONSTRAINT uq_restaurant_settings_branch   UNIQUE (branch_id),
    CONSTRAINT fk_restaurant_settings_company  FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT fk_restaurant_settings_branch   FOREIGN KEY (branch_id)  REFERENCES branches (id),
    CONSTRAINT fk_restaurant_settings_charge   FOREIGN KEY (service_charge_product_id) REFERENCES products (id),
    CONSTRAINT fk_restaurant_settings_fee      FOREIGN KEY (delivery_fee_product_id)   REFERENCES products (id),
    CONSTRAINT chk_restaurant_settings_percent CHECK (service_charge_percent >= 0 AND service_charge_percent <= 30),
    CONSTRAINT chk_restaurant_settings_charge  CHECK (service_charge_percent = 0 OR service_charge_product_id IS NOT NULL),
    CONSTRAINT chk_restaurant_settings_fee     CHECK (delivery_fee_amount >= 0)
);

CREATE TABLE product_sold_out (
    id             BIGSERIAL     PRIMARY KEY,
    uid            VARCHAR(26)   NOT NULL,
    company_id     BIGINT        NOT NULL,
    branch_id      BIGINT        NOT NULL,
    product_id     BIGINT        NOT NULL,
    business_date  DATE          NOT NULL,                             -- ends by itself the next day
    limit_qty      NUMERIC(19,6) NOT NULL DEFAULT 0,                   -- 0 = sold out, N = only N left
    counted_from   TIMESTAMPTZ   NOT NULL DEFAULT now(),               -- orders after this use up limit_qty
    version        BIGINT        NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by     BIGINT,
    updated_at     TIMESTAMPTZ,
    updated_by     BIGINT,
    CONSTRAINT uq_product_sold_out_uid     UNIQUE (uid),
    CONSTRAINT uq_product_sold_out_product UNIQUE (branch_id, product_id),
    CONSTRAINT fk_product_sold_out_company FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT fk_product_sold_out_branch  FOREIGN KEY (branch_id)  REFERENCES branches (id),
    CONSTRAINT fk_product_sold_out_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT chk_product_sold_out_qty    CHECK (limit_qty >= 0)
);

ALTER TABLE restaurant_orders
    ADD COLUMN service_charge_amount        NUMERIC(19,4),             -- what the paid bill carried
    ADD COLUMN service_charge_removed_at    TIMESTAMPTZ,
    ADD COLUMN service_charge_removed_by    BIGINT,
    ADD COLUMN service_charge_authorised_by BIGINT,
    ADD COLUMN service_charge_remove_reason VARCHAR(255),
    ADD CONSTRAINT chk_restaurant_order_charge_removed CHECK (
        service_charge_removed_at IS NULL OR
        (service_charge_removed_by IS NOT NULL AND service_charge_remove_reason IS NOT NULL));

CREATE TABLE restaurant_tips (
    id                    BIGSERIAL     PRIMARY KEY,
    uid                   VARCHAR(26)   NOT NULL,
    company_id            BIGINT        NOT NULL,
    branch_id             BIGINT        NOT NULL,
    pos_session_id        BIGINT        NOT NULL,                      -- the shift that took the money
    restaurant_order_id   BIGINT        NOT NULL,
    waiter_id             BIGINT        NOT NULL,
    tender_type           VARCHAR(20)   NOT NULL,
    cash_bank_account_id  BIGINT        NOT NULL,                      -- where the money went
    amount                NUMERIC(19,4) NOT NULL,
    currency              VARCHAR(3)    NOT NULL,
    reference             VARCHAR(80),
    journal_entry_uid     VARCHAR(26),
    voided_at             TIMESTAMPTZ,
    voided_by             BIGINT,
    void_reason           VARCHAR(255),
    version               BIGINT        NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by            BIGINT,
    updated_at            TIMESTAMPTZ,
    updated_by            BIGINT,
    CONSTRAINT uq_restaurant_tip_uid     UNIQUE (uid),
    CONSTRAINT fk_restaurant_tip_company FOREIGN KEY (company_id)           REFERENCES companies (id),
    CONSTRAINT fk_restaurant_tip_branch  FOREIGN KEY (branch_id)            REFERENCES branches (id),
    CONSTRAINT fk_restaurant_tip_session FOREIGN KEY (pos_session_id)       REFERENCES pos_sessions (id),
    CONSTRAINT fk_restaurant_tip_order   FOREIGN KEY (restaurant_order_id)  REFERENCES restaurant_orders (id),
    CONSTRAINT fk_restaurant_tip_waiter  FOREIGN KEY (waiter_id)            REFERENCES app_users (id),
    CONSTRAINT fk_restaurant_tip_account FOREIGN KEY (cash_bank_account_id) REFERENCES cash_bank_accounts (id),
    CONSTRAINT chk_restaurant_tip_amount CHECK (amount > 0),
    CONSTRAINT chk_restaurant_tip_tender CHECK (tender_type IN ('CASH','MOBILE_MONEY','CARD')),
    CONSTRAINT chk_restaurant_tip_void   CHECK (voided_at IS NULL OR (voided_by IS NOT NULL AND void_reason IS NOT NULL))
);
CREATE INDEX ix_restaurant_tips_session ON restaurant_tips (pos_session_id);
CREATE INDEX ix_restaurant_tips_order   ON restaurant_tips (restaurant_order_id);
CREATE INDEX ix_restaurant_tips_waiter  ON restaurant_tips (company_id, waiter_id, created_at);
