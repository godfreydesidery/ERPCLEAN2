-- ============================================================================
-- V149 - Platform controls for notifications (issue #575).
-- DDL approved by the owner 2026-12-28.
--
--   (1) notification_platform_limits : stop switches and daily limits, set by the platform only.
--   (2) notification_daily_usage     : messages per tenant, channel and day.
--
-- Additive only: two new tables. No existing table or row is changed.
-- ============================================================================

SET LOCAL lock_timeout = '10s';   -- the foreign keys below lock organisations briefly

-- (1) organisation_id NULL = the rule for the whole platform; set = one tenant.
--     stopped on the platform row stops the channel for everyone. On a tenant's row it stops
--     only what that tenant sends through the platform's accounts.
--     daily_limit counts messages sent through the platform's accounts, per tenant and day.
--       On the platform row: the limit for every tenant without its own. NULL = built-in default.
--       On a tenant's row:   that tenant's own limit. NULL = use the platform row.
CREATE TABLE notification_platform_limits (
    id               BIGSERIAL    PRIMARY KEY,
    uid              VARCHAR(26)  NOT NULL,
    organisation_id  BIGINT,
    channel          VARCHAR(10)  NOT NULL,
    stopped          BOOLEAN      NOT NULL DEFAULT false,
    stop_reason      VARCHAR(200),                               -- platform's own note
    daily_limit      INTEGER,
    version          BIGINT       NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by       BIGINT,
    updated_at       TIMESTAMPTZ,
    updated_by       BIGINT,
    CONSTRAINT uq_notification_platform_limit_uid UNIQUE (uid),
    CONSTRAINT fk_notification_platform_limit_org FOREIGN KEY (organisation_id) REFERENCES organisations(id),
    CONSTRAINT chk_notification_platform_limit_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP')),
    CONSTRAINT chk_notification_platform_limit_daily   CHECK (daily_limit IS NULL OR daily_limit >= 1),
    CONSTRAINT chk_notification_platform_limit_reason  CHECK (NOT stopped OR stop_reason IS NOT NULL)
);
CREATE UNIQUE INDEX uq_notification_platform_limit_default
    ON notification_platform_limits (channel) WHERE organisation_id IS NULL;
CREATE UNIQUE INDEX uq_notification_platform_limit_tenant
    ON notification_platform_limits (organisation_id, channel) WHERE organisation_id IS NOT NULL;

-- (2) One row per tenant, channel, day and account owner. used is raised in one step before
--     sending, so two messages sent together cannot both take the last place. It is given back
--     when the provider clearly refuses the message.
CREATE TABLE notification_daily_usage (
    id               BIGSERIAL    PRIMARY KEY,
    organisation_id  BIGINT       NOT NULL,
    channel          VARCHAR(10)  NOT NULL,
    usage_date       DATE         NOT NULL,
    account_owner    VARCHAR(10)  NOT NULL,                      -- PLATFORM | OWN
    used             INTEGER      NOT NULL DEFAULT 0,            -- sent, or possibly sent
    refused          INTEGER      NOT NULL DEFAULT 0,            -- refused by the provider
    held_back        INTEGER      NOT NULL DEFAULT 0,            -- not sent: daily limit or stopped
    CONSTRAINT uq_notification_daily_usage UNIQUE (usage_date, organisation_id, channel, account_owner),
    CONSTRAINT fk_notification_daily_usage_org FOREIGN KEY (organisation_id) REFERENCES organisations(id),
    CONSTRAINT chk_notification_daily_usage_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP')),
    CONSTRAINT chk_notification_daily_usage_owner   CHECK (account_owner IN ('PLATFORM','OWN')),
    CONSTRAINT chk_notification_daily_usage_counts  CHECK (used >= 0 AND refused >= 0 AND held_back >= 0)
);
