-- V136: safe drops, float top-ups, counted money per payment type, and bank deposits
SET LOCAL lock_timeout = '10s';

ALTER TABLE pos_tills
    ADD COLUMN safe_account_id BIGINT,                 -- NULL = no safe: drops are not offered
    ADD CONSTRAINT fk_pos_till_safe_account FOREIGN KEY (safe_account_id) REFERENCES cash_bank_accounts (id);

ALTER TABLE pos_session_payouts
    ADD COLUMN safe_account_id BIGINT,                 -- the safe the cash went into
    ADD CONSTRAINT fk_pos_session_payout_safe FOREIGN KEY (safe_account_id) REFERENCES cash_bank_accounts (id),
    DROP CONSTRAINT chk_pos_session_payout_type,
    ADD CONSTRAINT chk_pos_session_payout_type CHECK (payout_type IN ('REFUND','PAID_OUT','EXPENSE','SAFE_DROP')),
    ADD CONSTRAINT chk_pos_session_payout_safe CHECK ((payout_type = 'SAFE_DROP') = (safe_account_id IS NOT NULL));

CREATE TABLE pos_session_top_ups (
    id                 BIGSERIAL     PRIMARY KEY,
    uid                VARCHAR(26)   NOT NULL,
    company_id         BIGINT        NOT NULL,
    branch_id          BIGINT        NOT NULL,
    pos_session_id     BIGINT        NOT NULL,
    safe_account_id    BIGINT        NOT NULL,         -- the safe the cash came from
    amount             NUMERIC(19,4) NOT NULL,
    note               VARCHAR(255),
    approved_by        BIGINT,
    journal_entry_uid  VARCHAR(26),
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by         BIGINT,
    CONSTRAINT uq_pos_session_top_up_uid     UNIQUE (uid),
    CONSTRAINT fk_pos_session_top_up_session FOREIGN KEY (pos_session_id)  REFERENCES pos_sessions (id),
    CONSTRAINT fk_pos_session_top_up_safe    FOREIGN KEY (safe_account_id) REFERENCES cash_bank_accounts (id),
    CONSTRAINT chk_pos_session_top_up_amount CHECK (amount > 0)
);
CREATE INDEX ix_pos_session_top_ups_session ON pos_session_top_ups (pos_session_id);

CREATE TABLE pos_session_counts (
    id               BIGSERIAL     PRIMARY KEY,
    uid              VARCHAR(26)   NOT NULL,
    company_id       BIGINT        NOT NULL,
    pos_session_id   BIGINT        NOT NULL,
    tender_type      VARCHAR(20)   NOT NULL,           -- CASH, MOBILE_MONEY, CARD ...
    denomination     NUMERIC(19,4),                    -- note or coin; NULL = one total
    quantity         INTEGER,
    counted_amount   NUMERIC(19,4) NOT NULL,
    expected_amount  NUMERIC(19,4),                    -- what the system had, on total rows
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by       BIGINT,
    CONSTRAINT uq_pos_session_count_uid     UNIQUE (uid),
    CONSTRAINT fk_pos_session_count_session FOREIGN KEY (pos_session_id) REFERENCES pos_sessions (id),
    CONSTRAINT chk_pos_session_count_amount CHECK (counted_amount >= 0),
    CONSTRAINT chk_pos_session_count_notes  CHECK (
        (denomination IS NULL AND quantity IS NULL) OR
        (denomination > 0 AND quantity > 0 AND counted_amount = denomination * quantity))
);
CREATE UNIQUE INDEX uq_pos_session_count_row
    ON pos_session_counts (pos_session_id, tender_type, COALESCE(denomination, 0));

ALTER TABLE pos_sessions ADD COLUMN variance_reason VARCHAR(255);

ALTER TABLE sales_settings
    ADD COLUMN pos_count_by_denomination BOOLEAN       NOT NULL DEFAULT false,
    ADD COLUMN pos_variance_tolerance    NUMERIC(19,4) NOT NULL DEFAULT 1000,
    ADD COLUMN pos_allow_self_reconcile  BOOLEAN       NOT NULL DEFAULT false,
    ADD CONSTRAINT chk_sales_settings_variance_tolerance CHECK (pos_variance_tolerance >= 0);

CREATE TABLE bank_deposits (
    id                 BIGSERIAL     PRIMARY KEY,
    uid                VARCHAR(26)   NOT NULL,
    company_id         BIGINT        NOT NULL,
    branch_id          BIGINT        NOT NULL,
    deposit_number     VARCHAR(30)   NOT NULL,
    deposit_date       DATE          NOT NULL,
    slip_number        VARCHAR(60)   NOT NULL,
    from_account_id    BIGINT        NOT NULL,         -- the safe or cash account
    bank_account_id    BIGINT        NOT NULL,
    amount             NUMERIC(19,4) NOT NULL,
    currency           VARCHAR(3)    NOT NULL,
    note               VARCHAR(255),
    cash_transfer_id   BIGINT        NOT NULL,         -- the posting in the cash book
    version            BIGINT        NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by         BIGINT,
    updated_at         TIMESTAMPTZ,
    updated_by         BIGINT,
    CONSTRAINT uq_bank_deposit_uid      UNIQUE (uid),
    CONSTRAINT uq_bank_deposit_number   UNIQUE (company_id, deposit_number),
    CONSTRAINT uq_bank_deposit_slip     UNIQUE (company_id, bank_account_id, slip_number),
    CONSTRAINT fk_bank_deposit_company  FOREIGN KEY (company_id)       REFERENCES companies (id),
    CONSTRAINT fk_bank_deposit_branch   FOREIGN KEY (branch_id)        REFERENCES branches (id),
    CONSTRAINT fk_bank_deposit_from     FOREIGN KEY (from_account_id)  REFERENCES cash_bank_accounts (id),
    CONSTRAINT fk_bank_deposit_bank     FOREIGN KEY (bank_account_id)  REFERENCES cash_bank_accounts (id),
    CONSTRAINT fk_bank_deposit_transfer FOREIGN KEY (cash_transfer_id) REFERENCES cash_transfers (id),
    CONSTRAINT chk_bank_deposit_amount  CHECK (amount > 0),
    CONSTRAINT chk_bank_deposit_accounts CHECK (from_account_id <> bank_account_id)
);
CREATE INDEX ix_bank_deposits_list ON bank_deposits (company_id, branch_id, deposit_date DESC);

CREATE TABLE bank_deposit_sessions (
    bank_deposit_id  BIGINT NOT NULL,
    pos_session_id   BIGINT NOT NULL,
    PRIMARY KEY (bank_deposit_id, pos_session_id),
    CONSTRAINT fk_bank_deposit_session_deposit FOREIGN KEY (bank_deposit_id) REFERENCES bank_deposits (id),
    CONSTRAINT fk_bank_deposit_session_session FOREIGN KEY (pos_session_id)  REFERENCES pos_sessions (id)
);
CREATE INDEX ix_bank_deposit_sessions_session ON bank_deposit_sessions (pos_session_id);
