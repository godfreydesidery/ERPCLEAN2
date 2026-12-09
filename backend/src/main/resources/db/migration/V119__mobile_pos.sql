-- ADR-0074 — Mobile POS ("Quick sale") in the OrbixHQ app. DDL approved by the owner 2026-12-09.
-- Additive only: a defaulted column and a nullable column; no backfill.
SET LOCAL lock_timeout = '10s';

-- D-1: the Mobile POS add-on switch (off for every tenant until the operator turns it on)
ALTER TABLE organisation_subscriptions
    ADD COLUMN addon_mobile_pos BOOLEAN NOT NULL DEFAULT false;

-- D-2/D-3: a till that belongs to one phone user (NULL = an ordinary counter till, as today)
ALTER TABLE pos_tills
    ADD COLUMN mobile_user_id BIGINT REFERENCES app_users(id);

-- D-3: one mobile till per user per branch
CREATE UNIQUE INDEX ux_pos_tills_mobile_user_branch
    ON pos_tills (branch_id, mobile_user_id)
    WHERE mobile_user_id IS NOT NULL;
