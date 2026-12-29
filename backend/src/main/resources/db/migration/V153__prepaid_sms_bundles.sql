-- ============================================================================
-- V153 - Prepaid SMS bundles, step 3 (issue #580, with #575).
-- DDL approved by the owner 2026-12-29.
--
--   (1) sms_bundles               : the bundles on sale and their prices. Starts empty.
--   (2) subscription_invoices     : + the kind SMS, and how many messages the invoice buys.
--   (3) notification_credits      : each tenant's balance now.
--   (4) notification_credit_moves : every change to a balance except sending. Never edited.
--
-- Messages sent are already counted per day in notification_daily_usage (V149), so a balance can be
-- checked at any time: the sum of its moves, less the messages used through the platform's account.
-- Existing invoices are not changed.
-- ============================================================================

SET LOCAL lock_timeout = '10s';   -- subscription_invoices and the referenced tables are locked briefly

-- (1) A new price applies to new invoices only. A bundle is hidden, never deleted.
CREATE TABLE sms_bundles (
    id             BIGSERIAL     PRIMARY KEY,
    uid            VARCHAR(26)   NOT NULL,
    name           VARCHAR(60)   NOT NULL,                 -- e.g. "1,000 SMS"
    messages       INTEGER       NOT NULL,
    price          NUMERIC(19,2) NOT NULL,                 -- before VAT
    currency_code  VARCHAR(3)    NOT NULL,
    active         BOOLEAN       NOT NULL DEFAULT true,
    version        BIGINT        NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by     BIGINT,
    updated_at     TIMESTAMPTZ,
    updated_by     BIGINT,
    CONSTRAINT uq_sms_bundle_uid      UNIQUE (uid),
    CONSTRAINT chk_sms_bundle_size    CHECK (messages BETWEEN 1 AND 10000000),
    CONSTRAINT chk_sms_bundle_price   CHECK (price > 0)
);

-- (2) An SMS invoice keeps the number of messages it was sold with, whatever happens to the bundle.
ALTER TABLE subscription_invoices
    ADD COLUMN sms_messages INTEGER,
    DROP CONSTRAINT chk_subscription_invoice_kind,
    ADD CONSTRAINT chk_subscription_invoice_kind CHECK (
        (kind = 'SUBSCRIPTION' AND plan_code IS NOT NULL AND billing_cycle IS NOT NULL
                               AND period_start IS NOT NULL AND period_end IS NOT NULL) OR
        (kind IN ('ONE_OFF','SMS') AND plan_code IS NULL AND billing_cycle IS NULL
                               AND period_start IS NULL AND period_end IS NULL)),
    ADD CONSTRAINT chk_subscription_invoice_sms CHECK (
        (kind = 'SMS' AND sms_messages IS NOT NULL AND sms_messages > 0) OR
        (kind <> 'SMS' AND sms_messages IS NULL));

-- (3) One row per tenant and channel. Sending takes 1 only while the balance is at least 1. The
--     balance goes below zero only when a payment is cancelled after its messages were used.
CREATE TABLE notification_credits (
    id               BIGSERIAL    PRIMARY KEY,
    organisation_id  BIGINT       NOT NULL,
    channel          VARCHAR(10)  NOT NULL,
    balance          INTEGER      NOT NULL DEFAULT 0,
    warn_at          INTEGER      NOT NULL DEFAULT 0,      -- warn at this balance: 20% of the last bundle
    warned_at        TIMESTAMPTZ,                          -- set once per bundle; cleared by a top-up
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_notification_credit          UNIQUE (organisation_id, channel),
    CONSTRAINT fk_notification_credit_org      FOREIGN KEY (organisation_id) REFERENCES organisations(id),
    CONSTRAINT chk_notification_credit_channel CHECK (channel = 'SMS'),
    CONSTRAINT chk_notification_credit_warn    CHECK (warn_at >= 0)
);

-- (4) The unique key on the payment means one payment can never add its messages twice.
CREATE TABLE notification_credit_moves (
    id               BIGSERIAL    PRIMARY KEY,
    uid              VARCHAR(26)  NOT NULL,
    organisation_id  BIGINT       NOT NULL,
    channel          VARCHAR(10)  NOT NULL,
    kind             VARCHAR(12)  NOT NULL,                -- PURCHASE | REVERSAL | ADJUSTMENT
    messages         INTEGER      NOT NULL,                -- added, or taken away when negative
    payment_id       BIGINT,                               -- the payment that bought them
    reason           VARCHAR(300),                         -- the operator's reason for an adjustment
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by       BIGINT,
    CONSTRAINT uq_notification_credit_move_uid     UNIQUE (uid),
    CONSTRAINT uq_notification_credit_move_payment UNIQUE (payment_id, kind),
    CONSTRAINT fk_notification_credit_move_org
        FOREIGN KEY (organisation_id) REFERENCES organisations(id),
    CONSTRAINT fk_notification_credit_move_payment
        FOREIGN KEY (payment_id) REFERENCES subscription_payments(id),
    CONSTRAINT chk_notification_credit_move_channel CHECK (channel = 'SMS'),
    CONSTRAINT chk_notification_credit_move_kind CHECK (
        (kind = 'PURCHASE'   AND messages > 0  AND payment_id IS NOT NULL) OR
        (kind = 'REVERSAL'   AND messages < 0  AND payment_id IS NOT NULL) OR
        (kind = 'ADJUSTMENT' AND messages <> 0 AND payment_id IS NULL AND reason IS NOT NULL))
);
CREATE INDEX ix_notification_credit_moves_org
    ON notification_credit_moves (organisation_id, created_at DESC);
