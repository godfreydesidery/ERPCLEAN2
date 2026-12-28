-- ============================================================================
-- V148 — Notification accounts, channel choice and alert settings (issue #575, step 1).
-- DDL approved by the owner 2026-12-28.
--
--   (1) notification_accounts          — sending accounts and their encrypted credentials.
--   (2) notification_channel_settings  — per tenant and channel: off, Orbix's account or its own.
--   (3) notification_type_recipients   — who gets an alert on a paid or outside channel.
--   (4) notification_types             — + required flag, minimum amount, daily time.
--   (5) notification_deliveries        — + the account a message was sent through.
--
-- Additive only: three new tables, new columns on two existing tables. No existing row is changed
-- by a backfill, and nothing is sent differently until the application uses these tables.
-- ============================================================================

SET LOCAL lock_timeout = '10s';   -- the ALTERs and FKs below lock existing tables briefly

-- (1) Sending accounts. organisation_id NULL = Orbix's own account, managed by root only.
--     company_id set = used by that company only. The application checks that the company belongs
--     to the organisation, and encrypts secrets with a key that is never stored in the database.
CREATE TABLE notification_accounts (
    id               BIGSERIAL    PRIMARY KEY,
    uid              VARCHAR(26)  NOT NULL,
    organisation_id  BIGINT,
    company_id       BIGINT,
    channel          VARCHAR(10)  NOT NULL,
    provider         VARCHAR(30)  NOT NULL,                      -- smtp | beem | meta
    name             VARCHAR(60)  NOT NULL,
    priority         INTEGER      NOT NULL DEFAULT 1,            -- 1 is tried first
    status           VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    settings         JSONB        NOT NULL DEFAULT '{}'::jsonb,  -- not secret: host, port, sender
    secrets          TEXT,                                       -- encrypted: v1:<key id>:<data>
    last_tested_at   TIMESTAMPTZ,                                -- last good test; cleared on change
    last_sent_at     TIMESTAMPTZ,
    last_failed_at   TIMESTAMPTZ,
    last_error       VARCHAR(500),
    version          BIGINT       NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by       BIGINT,
    updated_at       TIMESTAMPTZ,
    updated_by       BIGINT,
    CONSTRAINT uq_notification_account_uid     UNIQUE (uid),
    CONSTRAINT fk_notification_account_org     FOREIGN KEY (organisation_id) REFERENCES organisations(id),
    CONSTRAINT fk_notification_account_company FOREIGN KEY (company_id) REFERENCES companies(id),
    CONSTRAINT chk_notification_account_channel  CHECK (channel IN ('EMAIL','SMS','WHATSAPP')),
    CONSTRAINT chk_notification_account_status   CHECK (status IN ('DRAFT','ACTIVE','INACTIVE','ARCHIVED')),
    CONSTRAINT chk_notification_account_priority CHECK (priority >= 1),
    CONSTRAINT chk_notification_account_scope    CHECK (company_id IS NULL OR organisation_id IS NOT NULL),
    CONSTRAINT chk_notification_account_whatsapp CHECK (channel <> 'WHATSAPP' OR organisation_id IS NOT NULL),
    CONSTRAINT chk_notification_account_tested   CHECK (status <> 'ACTIVE' OR last_tested_at IS NOT NULL),
    CONSTRAINT chk_notification_account_archived CHECK (status <> 'ARCHIVED' OR secrets IS NULL)
);
CREATE INDEX ix_notification_accounts_chain
    ON notification_accounts (organisation_id, company_id, channel, priority);

-- (2) Each tenant's choice per channel. No row: EMAIL uses Orbix's account, SMS and WHATSAPP are
--     off. WhatsApp is never sent through Orbix: every client uses its own number.
CREATE TABLE notification_channel_settings (
    id               BIGSERIAL    PRIMARY KEY,
    uid              VARCHAR(26)  NOT NULL,
    organisation_id  BIGINT       NOT NULL,
    channel          VARCHAR(10)  NOT NULL,
    mode             VARCHAR(10)  NOT NULL,                      -- OFF | PLATFORM | OWN
    version          BIGINT       NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by       BIGINT,
    updated_at       TIMESTAMPTZ,
    updated_by       BIGINT,
    CONSTRAINT uq_notification_channel_setting_uid UNIQUE (uid),
    CONSTRAINT uq_notification_channel_setting     UNIQUE (organisation_id, channel),
    CONSTRAINT fk_notification_channel_setting_org FOREIGN KEY (organisation_id) REFERENCES organisations(id),
    CONSTRAINT chk_notification_channel_setting_channel  CHECK (channel IN ('EMAIL','SMS','WHATSAPP')),
    CONSTRAINT chk_notification_channel_setting_mode     CHECK (mode IN ('OFF','PLATFORM','OWN')),
    CONSTRAINT chk_notification_channel_setting_whatsapp CHECK (channel <> 'WHATSAPP' OR mode <> 'PLATFORM')
);

-- (3) Chosen recipients: one role or one user per row. No rows for an alert's EMAIL = everyone who
--     holds the alert's permission, as today. No rows for SMS or WHATSAPP = nobody, because each
--     message costs money. A chosen person must still hold the alert's permission.
CREATE TABLE notification_type_recipients (
    id                    BIGSERIAL    PRIMARY KEY,
    uid                   VARCHAR(26)  NOT NULL,
    notification_type_id  BIGINT       NOT NULL,
    channel               VARCHAR(10)  NOT NULL,
    role_id               BIGINT,
    user_id               BIGINT,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by            BIGINT,
    CONSTRAINT uq_notification_type_recipient_uid  UNIQUE (uid),
    CONSTRAINT fk_notification_type_recipient_type FOREIGN KEY (notification_type_id) REFERENCES notification_types(id),
    CONSTRAINT fk_notification_type_recipient_role FOREIGN KEY (role_id) REFERENCES roles(id),
    CONSTRAINT fk_notification_type_recipient_user FOREIGN KEY (user_id) REFERENCES app_users(id),
    CONSTRAINT chk_notification_type_recipient_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP')),
    CONSTRAINT chk_notification_type_recipient_one     CHECK (num_nonnulls(role_id, user_id) = 1)
);
CREATE UNIQUE INDEX uq_notification_type_recipient_role
    ON notification_type_recipients (notification_type_id, channel, role_id) WHERE role_id IS NOT NULL;
CREATE UNIQUE INDEX uq_notification_type_recipient_user
    ON notification_type_recipients (notification_type_id, channel, user_id) WHERE user_id IS NOT NULL;

-- (4) Alert settings, per company. default_channels (already there) holds the chosen channels.
ALTER TABLE notification_types
    ADD COLUMN required       BOOLEAN NOT NULL DEFAULT false,    -- true = users cannot mute it
    ADD COLUMN minimum_amount NUMERIC(19,2),                     -- NULL = no minimum
    ADD COLUMN daily_time     TIME,                              -- NULL = straight away; set = one daily summary
    ADD CONSTRAINT chk_notification_type_minimum_amount CHECK (minimum_amount IS NULL OR minimum_amount >= 0);

-- (5) Which account sent a message. NULL on old rows, in-app rows and the server's own mail settings.
--     NOT VALID skips checking old rows (all NULL), so a large log is not scanned under a lock.
ALTER TABLE notification_deliveries
    ADD COLUMN account_id BIGINT,
    ADD CONSTRAINT fk_notification_delivery_account
        FOREIGN KEY (account_id) REFERENCES notification_accounts(id) NOT VALID;
