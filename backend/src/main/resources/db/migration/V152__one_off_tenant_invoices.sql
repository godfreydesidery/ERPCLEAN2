-- ============================================================================
-- V152 - One-off tenant invoices with part payments, step 2 (issue #580).
-- DDL approved by the owner 2026-12-29.
--
--   (1) subscription_invoices       : + kind. A one-off invoice has no plan and no period.
--   (2) subscription_invoice_lines  : + quantity and unit price (e.g. 3 tablets at 450,000).
--   (3) subscription_payments       : several payments on one one-off invoice; cancel a wrong one.
--   (4) subscription_billing_emails : + the kind REMINDER.
--
-- Every existing invoice becomes SUBSCRIPTION and keeps its rules. No row is rewritten or deleted.
-- ============================================================================

SET LOCAL lock_timeout = '10s';   -- all four tables exist and are locked briefly

-- (1) Two kinds of invoice in one number series.
ALTER TABLE subscription_invoices
    ADD COLUMN kind VARCHAR(20) NOT NULL DEFAULT 'SUBSCRIPTION',   -- SUBSCRIPTION | ONE_OFF
    ALTER COLUMN plan_code     DROP NOT NULL,
    ALTER COLUMN billing_cycle DROP NOT NULL,
    ALTER COLUMN period_start  DROP NOT NULL,
    ALTER COLUMN period_end    DROP NOT NULL,
    ADD CONSTRAINT chk_subscription_invoice_kind CHECK (
        (kind = 'SUBSCRIPTION' AND plan_code IS NOT NULL AND billing_cycle IS NOT NULL
                               AND period_start IS NOT NULL AND period_end IS NOT NULL) OR
        (kind = 'ONE_OFF'      AND plan_code IS NULL AND billing_cycle IS NULL
                               AND period_start IS NULL AND period_end IS NULL));

-- Still only one open subscription invoice per tenant, but any number of open one-off invoices.
DROP INDEX uq_subscription_invoice_one_open;
CREATE UNIQUE INDEX uq_subscription_invoice_one_open
    ON subscription_invoices (organisation_id)
    WHERE status = 'OPEN' AND kind = 'SUBSCRIPTION';

-- (2) Both are empty on subscription lines, which carry an amount only.
ALTER TABLE subscription_invoice_lines
    ADD COLUMN quantity   NUMERIC(12,2),
    ADD COLUMN unit_price NUMERIC(19,2),
    ADD CONSTRAINT chk_subscription_invoice_line_quantity CHECK (
        (quantity IS NULL AND unit_price IS NULL) OR
        (quantity IS NOT NULL AND unit_price IS NOT NULL
            AND quantity > 0 AND unit_price >= 0
            AND amount = round(quantity * unit_price, 2)));

-- (3) A payment on a one-off invoice does not extend the subscription, so it has no paid-until date.
--     The balance is the total less the payments that are not cancelled; it is not stored twice.
ALTER TABLE subscription_payments
    ALTER COLUMN paid_until DROP NOT NULL,
    ADD COLUMN cancelled_at  TIMESTAMPTZ,
    ADD COLUMN cancelled_by  BIGINT,
    ADD COLUMN cancel_reason VARCHAR(300),
    ADD CONSTRAINT chk_subscription_payment_purpose CHECK (
        paid_until IS NOT NULL OR (invoice_id IS NOT NULL AND amount > 0)),
    -- Only a payment on a one-off invoice can be cancelled, and never without a reason.
    ADD CONSTRAINT chk_subscription_payment_cancel CHECK (
        (cancelled_at IS NULL AND cancelled_by IS NULL AND cancel_reason IS NULL) OR
        (cancelled_at IS NOT NULL AND cancel_reason IS NOT NULL AND paid_until IS NULL));

-- A subscription invoice still takes exactly one payment; a one-off invoice takes several.
DROP INDEX uq_subscription_payment_invoice;
CREATE UNIQUE INDEX uq_subscription_payment_invoice
    ON subscription_payments (invoice_id)
    WHERE invoice_id IS NOT NULL AND paid_until IS NOT NULL;
CREATE INDEX ix_subscription_payments_invoice ON subscription_payments (invoice_id);

-- (4) Reminders about one-off invoices appear in the same list, with the same results.
ALTER TABLE subscription_billing_emails
    DROP CONSTRAINT chk_subscription_billing_email_kind,
    ADD CONSTRAINT chk_subscription_billing_email_kind CHECK (
        (kind IN ('INVOICE','REMINDER') AND invoice_id IS NOT NULL AND payment_id IS NULL) OR
        (kind = 'PAYMENT' AND payment_id IS NOT NULL));
