-- ============================================================================
-- V151 - Tenant invoice emails, step 1 (issue #580).
-- DDL approved by the owner 2026-12-29.
--
--   (1) subscription_payment_methods : the platform's bank and mobile money details.
--   (2) organisation_subscriptions   : + one billing email per tenant.
--   (3) subscription_billing_emails  : each invoice or payment email, and what happened to it.
--
-- Additive only: two new tables and one column that is empty on every existing row.
-- ============================================================================

SET LOCAL lock_timeout = '10s';   -- the ALTER and foreign keys lock existing tables briefly

-- (1) How tenants pay the platform. Every active row that fits the invoice's currency is shown.
CREATE TABLE subscription_payment_methods (
    id             BIGSERIAL    PRIMARY KEY,
    uid            VARCHAR(26)  NOT NULL,
    kind           VARCHAR(20)  NOT NULL,                  -- BANK | MOBILE_MONEY
    provider_name  VARCHAR(120) NOT NULL,                  -- the bank, or the mobile money service
    account_name   VARCHAR(120) NOT NULL,                  -- the name the payer should see
    account_no     VARCHAR(60)  NOT NULL,                  -- account, phone or till number
    bank_branch    VARCHAR(120),
    swift_bic      VARCHAR(11),
    currency_code  VARCHAR(3),                             -- NULL = any currency
    instructions   VARCHAR(300),                           -- e.g. use the invoice number as reference
    sort_order     INTEGER      NOT NULL DEFAULT 0,
    active         BOOLEAN      NOT NULL DEFAULT true,
    version        BIGINT       NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by     BIGINT,
    updated_at     TIMESTAMPTZ,
    updated_by     BIGINT,
    CONSTRAINT uq_subscription_payment_method_uid  UNIQUE (uid),
    CONSTRAINT chk_subscription_payment_method_kind CHECK (kind IN ('BANK','MOBILE_MONEY')),
    CONSTRAINT chk_subscription_payment_method_bank CHECK (
        kind = 'BANK' OR (bank_branch IS NULL AND swift_bic IS NULL))
);

-- (2) Where this tenant's invoices go. NULL = its administrators.
ALTER TABLE organisation_subscriptions
    ADD COLUMN billing_email VARCHAR(160);

-- (3) One row per address and sending. "Send again" adds new rows. The unique key stops a repeated
--     event from emailing the same address twice.
CREATE TABLE subscription_billing_emails (
    id               BIGSERIAL    PRIMARY KEY,
    uid              VARCHAR(26)  NOT NULL,
    organisation_id  BIGINT       NOT NULL,
    kind             VARCHAR(10)  NOT NULL,                -- INVOICE | PAYMENT
    invoice_id       BIGINT,                               -- NULL for a payment made without an invoice
    payment_id       BIGINT,                               -- set for PAYMENT only
    event_uid        VARCHAR(26)  NOT NULL,                -- the event that asked for this email
    sent_to          VARCHAR(160) NOT NULL,
    status           VARCHAR(10)  NOT NULL DEFAULT 'PENDING', -- PENDING | SENT | FAILED | UNKNOWN
    problem          VARCHAR(200),                         -- plain reason, safe to show
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by       BIGINT,                               -- NULL = sent automatically
    finished_at      TIMESTAMPTZ,
    CONSTRAINT uq_subscription_billing_email_uid  UNIQUE (uid),
    CONSTRAINT uq_subscription_billing_email_once UNIQUE (event_uid, sent_to),
    CONSTRAINT fk_subscription_billing_email_org
        FOREIGN KEY (organisation_id) REFERENCES organisations(id),
    CONSTRAINT fk_subscription_billing_email_invoice
        FOREIGN KEY (invoice_id) REFERENCES subscription_invoices(id),
    CONSTRAINT fk_subscription_billing_email_payment
        FOREIGN KEY (payment_id) REFERENCES subscription_payments(id),
    CONSTRAINT chk_subscription_billing_email_kind CHECK (
        (kind = 'INVOICE' AND invoice_id IS NOT NULL AND payment_id IS NULL) OR
        (kind = 'PAYMENT' AND payment_id IS NOT NULL)),
    CONSTRAINT chk_subscription_billing_email_status CHECK (
        status IN ('PENDING','SENT','FAILED','UNKNOWN'))
);
CREATE INDEX ix_subscription_billing_emails_invoice ON subscription_billing_emails (invoice_id);
CREATE INDEX ix_subscription_billing_emails_payment ON subscription_billing_emails (payment_id);
CREATE INDEX ix_subscription_billing_emails_org
    ON subscription_billing_emails (organisation_id, created_at DESC);
