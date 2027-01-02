-- V154: how long a paid order stays on the kitchen screen, per branch (ADR-0091).
-- Structure only: no existing row is changed. Empty = the usual 120 minutes.
SET LOCAL lock_timeout = '10s';

ALTER TABLE restaurant_settings
    ADD COLUMN kitchen_paid_clear_minutes INTEGER
        CONSTRAINT chk_restaurant_settings_kitchen_clear
        CHECK (kitchen_paid_clear_minutes BETWEEN 5 AND 1440);
