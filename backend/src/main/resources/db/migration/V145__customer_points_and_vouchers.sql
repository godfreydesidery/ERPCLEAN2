-- V145: customer points and gift vouchers as money owed, and both as ways to pay
SET LOCAL lock_timeout = '10s';

CREATE TABLE customer_reward_settings (
    id                     BIGSERIAL     PRIMARY KEY,
    uid                    VARCHAR(26)   NOT NULL,
    company_id             BIGINT        NOT NULL,
    points_enabled         BOOLEAN       NOT NULL DEFAULT false,
    spend_per_point        NUMERIC(19,4) NOT NULL DEFAULT 1000,
    point_value            NUMERIC(19,4) NOT NULL DEFAULT 10,
    min_points_to_use      INTEGER       NOT NULL DEFAULT 100,
    points_expiry_months   SMALLINT      NOT NULL DEFAULT 12,       -- without a purchase
    vouchers_enabled       BOOLEAN       NOT NULL DEFAULT false,
    voucher_expiry_months  SMALLINT      NOT NULL DEFAULT 12,
    refund_to_voucher      BOOLEAN       NOT NULL DEFAULT false,
    version                BIGINT        NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by             BIGINT,
    updated_at             TIMESTAMPTZ,
    updated_by             BIGINT,
    CONSTRAINT uq_customer_reward_settings_uid     UNIQUE (uid),
    CONSTRAINT uq_customer_reward_settings_company UNIQUE (company_id),
    CONSTRAINT fk_customer_reward_settings_company FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT chk_customer_reward_settings_values CHECK (spend_per_point > 0 AND point_value > 0
        AND min_points_to_use >= 0 AND points_expiry_months > 0 AND voucher_expiry_months > 0)
);

-- Append-only. customers.loyalty_points holds the running balance.
CREATE TABLE customer_point_entries (
    id                  BIGSERIAL     PRIMARY KEY,
    uid                 VARCHAR(26)   NOT NULL,
    company_id          BIGINT        NOT NULL,
    branch_id           BIGINT,
    customer_id         BIGINT        NOT NULL,
    entry_type          VARCHAR(12)   NOT NULL,
    points              INTEGER       NOT NULL,                     -- plus or minus
    amount              NUMERIC(19,4) NOT NULL,                     -- their value, never negative
    currency            VARCHAR(3)    NOT NULL,
    sales_invoice_id    BIGINT,
    pos_sale_return_id  BIGINT,
    reason              VARCHAR(255),
    journal_entry_uid   VARCHAR(26),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by          BIGINT,
    CONSTRAINT uq_customer_point_entry_uid      UNIQUE (uid),
    CONSTRAINT fk_customer_point_entry_company  FOREIGN KEY (company_id)  REFERENCES companies (id),
    CONSTRAINT fk_customer_point_entry_branch   FOREIGN KEY (branch_id)   REFERENCES branches (id),
    CONSTRAINT fk_customer_point_entry_customer FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT fk_customer_point_entry_invoice  FOREIGN KEY (sales_invoice_id)   REFERENCES sales_invoices (id),
    CONSTRAINT fk_customer_point_entry_return   FOREIGN KEY (pos_sale_return_id) REFERENCES pos_sale_returns (id),
    CONSTRAINT chk_customer_point_entry_type    CHECK (entry_type IN
        ('EARNED','USED','TAKEN_BACK','GIVEN_BACK','EXPIRED','ADJUSTED')),
    CONSTRAINT chk_customer_point_entry_points  CHECK (points <> 0 AND amount >= 0),
    CONSTRAINT chk_customer_point_entry_reason  CHECK (entry_type <> 'ADJUSTED' OR reason IS NOT NULL)
);
CREATE INDEX ix_customer_point_entries_customer ON customer_point_entries (customer_id, created_at);
CREATE UNIQUE INDEX ux_customer_point_entries_sale ON customer_point_entries (sales_invoice_id, entry_type)
    WHERE sales_invoice_id IS NOT NULL AND pos_sale_return_id IS NULL;
CREATE UNIQUE INDEX ux_customer_point_entries_return ON customer_point_entries (pos_sale_return_id, entry_type)
    WHERE pos_sale_return_id IS NOT NULL;

CREATE TABLE gift_vouchers (
    id              BIGSERIAL     PRIMARY KEY,
    uid             VARCHAR(26)   NOT NULL,
    company_id      BIGINT        NOT NULL,
    branch_id       BIGINT        NOT NULL,
    code_hash       VARCHAR(64)   NOT NULL,                         -- the code itself is only printed
    code_last4      VARCHAR(4)    NOT NULL,
    kind            VARCHAR(10)   NOT NULL,
    customer_id     BIGINT,
    initial_amount  NUMERIC(19,4) NOT NULL,
    balance_amount  NUMERIC(19,4) NOT NULL,
    currency        VARCHAR(3)    NOT NULL,
    expires_on      DATE          NOT NULL,
    status          VARCHAR(12)   NOT NULL DEFAULT 'ACTIVE',
    version         BIGINT        NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by      BIGINT,
    updated_at      TIMESTAMPTZ,
    updated_by      BIGINT,
    CONSTRAINT uq_gift_voucher_uid      UNIQUE (uid),
    CONSTRAINT uq_gift_voucher_code     UNIQUE (company_id, code_hash),
    CONSTRAINT fk_gift_voucher_company  FOREIGN KEY (company_id)  REFERENCES companies (id),
    CONSTRAINT fk_gift_voucher_branch   FOREIGN KEY (branch_id)   REFERENCES branches (id),
    CONSTRAINT fk_gift_voucher_customer FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT chk_gift_voucher_kind    CHECK (kind IN ('GIFT','REFUND')),
    CONSTRAINT chk_gift_voucher_status  CHECK (status IN ('ACTIVE','EXPIRED','CANCELLED')),
    CONSTRAINT chk_gift_voucher_amount  CHECK (initial_amount > 0 AND balance_amount BETWEEN 0 AND initial_amount)
);
CREATE INDEX ix_gift_vouchers_expiry ON gift_vouchers (company_id, expires_on) WHERE status = 'ACTIVE';

CREATE TABLE gift_voucher_entries (
    id                    BIGSERIAL     PRIMARY KEY,
    uid                   VARCHAR(26)   NOT NULL,
    company_id            BIGINT        NOT NULL,
    branch_id             BIGINT        NOT NULL,
    gift_voucher_id       BIGINT        NOT NULL,
    entry_type            VARCHAR(12)   NOT NULL,
    amount                NUMERIC(19,4) NOT NULL,
    pos_session_id        BIGINT,
    tender_type           VARCHAR(20),
    cash_bank_account_id  BIGINT,
    reference             VARCHAR(80),
    sales_invoice_id      BIGINT,
    pos_sale_return_id    BIGINT,
    reason                VARCHAR(255),
    approved_by           BIGINT,
    idempotency_key       VARCHAR(64),
    journal_entry_uid     VARCHAR(26),
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by            BIGINT,
    CONSTRAINT uq_gift_voucher_entry_uid     UNIQUE (uid),
    CONSTRAINT uq_gift_voucher_entry_key     UNIQUE (company_id, idempotency_key),
    CONSTRAINT fk_gift_voucher_entry_company FOREIGN KEY (company_id)      REFERENCES companies (id),
    CONSTRAINT fk_gift_voucher_entry_branch  FOREIGN KEY (branch_id)       REFERENCES branches (id),
    CONSTRAINT fk_gift_voucher_entry_voucher FOREIGN KEY (gift_voucher_id) REFERENCES gift_vouchers (id),
    CONSTRAINT fk_gift_voucher_entry_session FOREIGN KEY (pos_session_id)  REFERENCES pos_sessions (id),
    CONSTRAINT fk_gift_voucher_entry_account FOREIGN KEY (cash_bank_account_id) REFERENCES cash_bank_accounts (id),
    CONSTRAINT fk_gift_voucher_entry_invoice FOREIGN KEY (sales_invoice_id)   REFERENCES sales_invoices (id),
    CONSTRAINT fk_gift_voucher_entry_return  FOREIGN KEY (pos_sale_return_id) REFERENCES pos_sale_returns (id),
    CONSTRAINT chk_gift_voucher_entry_amount CHECK (amount > 0),
    CONSTRAINT chk_gift_voucher_entry_type   CHECK (entry_type IN
        ('SOLD','REFUND','USED','GIVEN_BACK','EXPIRED','CANCELLED')),
    CONSTRAINT chk_gift_voucher_entry_sold   CHECK (entry_type <> 'SOLD' OR (pos_session_id IS NOT NULL
        AND cash_bank_account_id IS NOT NULL AND tender_type IS NOT NULL
        AND tender_type IN ('CASH','MOBILE_MONEY','CARD'))),
    CONSTRAINT chk_gift_voucher_entry_used   CHECK (entry_type <> 'USED' OR sales_invoice_id IS NOT NULL)
);
CREATE INDEX ix_gift_voucher_entries_voucher ON gift_voucher_entries (gift_voucher_id);
CREATE INDEX ix_gift_voucher_entries_session ON gift_voucher_entries (pos_session_id) WHERE pos_session_id IS NOT NULL;
CREATE INDEX ix_gift_voucher_entries_invoice ON gift_voucher_entries (sales_invoice_id) WHERE sales_invoice_id IS NOT NULL;

-- Cash refunded = gross_amount - voucher_refund_amount - points_refund_amount
ALTER TABLE pos_sale_returns
    ADD COLUMN voucher_refund_amount NUMERIC(19,4) NOT NULL DEFAULT 0,
    ADD COLUMN points_refund_amount  NUMERIC(19,4) NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_pos_sale_return_not_cash CHECK (voucher_refund_amount >= 0
        AND points_refund_amount >= 0
        AND voucher_refund_amount + points_refund_amount <= gross_amount);

ALTER TABLE gl_configs
    DROP CONSTRAINT chk_gl_config_key,
    ADD CONSTRAINT chk_gl_config_key CHECK (config_key IN (
        'SALES_REVENUE', 'VAT_PAYABLE', 'ACCOUNTS_RECEIVABLE', 'CASH', 'INVENTORY', 'COGS',
        'ACCOUNTS_PAYABLE', 'BAD_DEBT_EXPENSE', 'OPENING_BALANCE_EQUITY', 'PURCHASES', 'VAT_INPUT',
        'VAT_DUE', 'WHT_PAYABLE', 'WHT_RECEIVABLE', 'RETAINED_EARNINGS', 'GRNI', 'STOCK_ADJUSTMENT',
        'LANDED_COST_CLEARING', 'POS_CASH_OVER', 'POS_CASH_SHORT', 'FIXED_ASSETS', 'FIXED_ASSET_CLEARING',
        'ACCUMULATED_DEPRECIATION', 'DEPRECIATION_EXPENSE', 'GAIN_LOSS_ON_DISPOSAL', 'REVALUATION_RESERVE',
        'SALARY_EXPENSE', 'EMPLOYER_STATUTORY_EXPENSE', 'PAYE_PAYABLE', 'NSSF_PAYABLE', 'WCF_PAYABLE',
        'SDL_PAYABLE', 'HESLB_PAYABLE', 'NET_WAGES_PAYABLE', 'EMPLOYEE_LOAN_RECEIVABLE', 'WIP_INVENTORY',
        'FINISHED_GOODS', 'LABOUR_APPLIED', 'OVERHEAD_APPLIED', 'MANUFACTURING_VARIANCE',
        'REALIZED_FX_GAIN', 'REALIZED_FX_LOSS', 'UNREALIZED_FX_GAIN', 'UNREALIZED_FX_LOSS',
        'POS_TILL_EXPENSE', 'COMPLIMENTARY_EXPENSE',
        'TIPS_PAYABLE', 'CUSTOMER_DEPOSITS', 'SERVICE_CHARGE_REVENUE', 'FOOD_WASTE', 'STAFF_MEALS',
        -- V145
        'POINTS_PAYABLE', 'LOYALTY_EXPENSE', 'VOUCHERS_PAYABLE', 'EXPIRED_VOUCHER_INCOME'));

-- NOT VALID: new rows are checked, old rows are not read here, so tills are not held up.
ALTER TABLE sales_invoice_payments
    DROP CONSTRAINT chk_sales_invoice_payment_tender,
    ADD CONSTRAINT chk_sales_invoice_payment_tender CHECK (tender_type IN
        ('CASH','MOBILE_MONEY','CHEQUE','CARD','COMPLIMENTARY','DEPOSIT','VOUCHER','POINTS')) NOT VALID;
