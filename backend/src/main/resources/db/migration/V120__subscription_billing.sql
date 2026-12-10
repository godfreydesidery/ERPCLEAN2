-- ============================================================================
-- V120 — Subscription billing (ADR-0075). DDL approved by the owner 2026-12-10.
--
--   (1) subscription_prices            — the operator's price list, per plan / add-on and cycle.
--   (2) organisation_subscriptions     — + a negotiated (contract) price for one tenant.
--   (3) subscription_invoices          — numbered invoices, seller and buyer copied at issue.
--   (4) subscription_invoice_lines     — the plan, then each add-on (or one contract line).
--   (5) subscription_payments          — + the invoice a payment settles.
--   (6) subscription_upgrade_requests  — tenant admins asking the operator for more.
--
-- Additive only. Two existing tables are touched, both tiny and both owned by ADR-0069:
-- organisation_subscriptions gains three nullable columns and two CHECKs every existing row passes
-- (the new columns are NULL), subscription_payments gains one nullable column. No backfill. The status of
-- a subscription stays computed from its dates (ADR-0069 D-6); invoices only move paid_until.
-- ============================================================================

SET LOCAL lock_timeout = '10s';   -- ALTERs and FKs below lock existing tables briefly

-- (1) Price list: one price per plan/add-on and billing cycle, excluding VAT. Operator-editable.
CREATE TABLE subscription_prices (
    id             BIGSERIAL PRIMARY KEY,
    uid            VARCHAR(26)   NOT NULL,
    item_code      VARCHAR(20)   NOT NULL,   -- BASIC|STANDARD|PREMIUM|ENTERPRISE|RESTAURANT|ORBIXHQ|MOBILE_POS
    billing_cycle  VARCHAR(20)   NOT NULL,   -- MONTHLY|QUARTERLY|HALF_YEARLY|ANNUAL
    currency_code  VARCHAR(3)    NOT NULL,
    amount         NUMERIC(19,2) NOT NULL,   -- excluding VAT
    version        BIGINT        NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by     BIGINT,
    updated_at     TIMESTAMPTZ,
    updated_by     BIGINT,
    CONSTRAINT uq_subscription_price_uid  UNIQUE (uid),
    CONSTRAINT uq_subscription_price_item UNIQUE (item_code, billing_cycle),
    CONSTRAINT chk_subscription_price_item CHECK (item_code IN
        ('BASIC','STANDARD','PREMIUM','ENTERPRISE','RESTAURANT','ORBIXHQ','MOBILE_POS')),
    CONSTRAINT chk_subscription_price_cycle CHECK (billing_cycle IN
        ('MONTHLY','QUARTERLY','HALF_YEARLY','ANNUAL')),
    CONSTRAINT chk_subscription_price_amount CHECK (amount >= 0)
);

-- (2) A negotiated price for one tenant (Enterprise / custom deals): per billing period, excl. VAT,
--     replaces the price list for that tenant. NULL = use the price list.
ALTER TABLE organisation_subscriptions
    ADD COLUMN contract_amount   NUMERIC(19,2),
    ADD COLUMN contract_currency VARCHAR(3),
    ADD CONSTRAINT chk_org_subscription_contract CHECK (
        (contract_amount IS NULL AND contract_currency IS NULL) OR
        (contract_amount IS NOT NULL AND contract_amount >= 0 AND contract_currency IS NOT NULL));

-- (2b) A per-tenant products cap override (owner ruling 2026-12-10: plans limit products). NULL = the
--      plan's cap, as for the other max_*_override columns. Every existing row is NULL.
ALTER TABLE organisation_subscriptions
    ADD COLUMN max_products_override INTEGER,
    ADD CONSTRAINT chk_org_subscription_products_override CHECK (
        max_products_override IS NULL OR max_products_override >= 0);

-- (3) Invoices. Seller and buyer details are copied at issue, so later edits never change an issued
--     tax document. At most one OPEN invoice per tenant.
CREATE SEQUENCE subscription_invoice_no_seq;
CREATE TABLE subscription_invoices (
    id               BIGSERIAL PRIMARY KEY,
    uid              VARCHAR(26)   NOT NULL,
    invoice_no       VARCHAR(20)   NOT NULL,     -- SUB-000001
    organisation_id  BIGINT        NOT NULL,
    plan_code        VARCHAR(20)   NOT NULL,
    billing_cycle    VARCHAR(20)   NOT NULL,
    period_start     DATE          NOT NULL,
    period_end       DATE          NOT NULL,     -- becomes paid-until when paid
    issued_on        DATE          NOT NULL,
    due_on           DATE          NOT NULL,
    currency_code    VARCHAR(3)    NOT NULL,
    subtotal         NUMERIC(19,2) NOT NULL,
    vat_rate         NUMERIC(5,2)  NOT NULL,     -- 18.00
    vat_amount       NUMERIC(19,2) NOT NULL,
    total            NUMERIC(19,2) NOT NULL,
    status           VARCHAR(10)   NOT NULL,     -- OPEN | PAID | VOID
    paid_on          DATE,
    void_reason      VARCHAR(300),
    voided_at        TIMESTAMPTZ,
    voided_by        BIGINT,
    seller_name      VARCHAR(200),
    seller_tin       VARCHAR(60),
    seller_vrn       VARCHAR(40),
    buyer_name       VARCHAR(200),
    buyer_tin        VARCHAR(60),
    buyer_vrn        VARCHAR(40),
    version          BIGINT        NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by       BIGINT,
    updated_at       TIMESTAMPTZ,
    updated_by       BIGINT,
    CONSTRAINT uq_subscription_invoice_uid UNIQUE (uid),
    CONSTRAINT uq_subscription_invoice_no  UNIQUE (invoice_no),
    CONSTRAINT fk_subscription_invoice_org FOREIGN KEY (organisation_id) REFERENCES organisations(id),
    CONSTRAINT chk_subscription_invoice_status CHECK (status IN ('OPEN','PAID','VOID')),
    CONSTRAINT chk_subscription_invoice_period CHECK (period_end >= period_start),
    CONSTRAINT chk_subscription_invoice_amounts CHECK (
        subtotal >= 0 AND vat_rate >= 0 AND vat_amount >= 0 AND total = subtotal + vat_amount)
);
CREATE INDEX ix_subscription_invoices_org ON subscription_invoices (organisation_id, period_start DESC);
CREATE UNIQUE INDEX uq_subscription_invoice_one_open
    ON subscription_invoices (organisation_id) WHERE status = 'OPEN';

-- (4) Invoice lines: the plan, then each add-on (or one line for a contract price).
CREATE TABLE subscription_invoice_lines (
    id           BIGSERIAL PRIMARY KEY,
    invoice_id   BIGINT        NOT NULL,
    line_no      INTEGER       NOT NULL,
    item_code    VARCHAR(20)   NOT NULL,
    description  VARCHAR(200)  NOT NULL,
    amount       NUMERIC(19,2) NOT NULL,
    CONSTRAINT fk_subscription_invoice_line FOREIGN KEY (invoice_id) REFERENCES subscription_invoices(id),
    CONSTRAINT uq_subscription_invoice_line UNIQUE (invoice_id, line_no),
    CONSTRAINT chk_subscription_invoice_line_amount CHECK (amount >= 0)
);

-- (5) A payment may settle one invoice (payments recorded so far keep none). One payment per invoice.
ALTER TABLE subscription_payments ADD COLUMN invoice_id BIGINT
    REFERENCES subscription_invoices(id);
CREATE UNIQUE INDEX uq_subscription_payment_invoice
    ON subscription_payments (invoice_id) WHERE invoice_id IS NOT NULL;

-- (6) Upgrade requests from tenant admins, listed for the operator on Platform → Tenants.
CREATE TABLE subscription_upgrade_requests (
    id               BIGSERIAL PRIMARY KEY,
    uid              VARCHAR(26)  NOT NULL,
    organisation_id  BIGINT       NOT NULL,
    module_code      VARCHAR(40),                 -- the module they were looking at, if any
    note             VARCHAR(500),
    status           VARCHAR(10)  NOT NULL DEFAULT 'OPEN',  -- OPEN | DONE | DECLINED
    requested_by     BIGINT       NOT NULL,
    handled_by       BIGINT,
    handled_at       TIMESTAMPTZ,
    handled_note     VARCHAR(500),
    version          BIGINT       NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_subscription_upgrade_uid UNIQUE (uid),
    CONSTRAINT fk_subscription_upgrade_org FOREIGN KEY (organisation_id) REFERENCES organisations(id),
    CONSTRAINT chk_subscription_upgrade_status CHECK (status IN ('OPEN','DONE','DECLINED'))
);
CREATE INDEX ix_subscription_upgrade_open ON subscription_upgrade_requests (status, created_at);
