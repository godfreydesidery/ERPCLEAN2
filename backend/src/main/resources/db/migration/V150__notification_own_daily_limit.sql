-- ============================================================================
-- V150 - A tenant's own daily message limit (issue #575).
-- DDL approved by the owner 2026-12-28.
--
-- Counts what the tenant sends through its OWN accounts, per channel and day.
-- NULL = the application's default: 200 a day for SMS, no limit for email.
--
-- Additive only: one new column, empty on every existing row.
-- ============================================================================

SET LOCAL lock_timeout = '10s';   -- the ALTER locks the table briefly

ALTER TABLE notification_channel_settings
    ADD COLUMN own_daily_limit INTEGER,
    ADD CONSTRAINT chk_notification_channel_setting_own_limit
        CHECK (own_daily_limit IS NULL OR own_daily_limit >= 1);
