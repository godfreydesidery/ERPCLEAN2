-- V137: payments and journals that wait for a second person
SET LOCAL lock_timeout = '10s';

CREATE TABLE pending_operations (
    id              BIGSERIAL     PRIMARY KEY,
    uid             VARCHAR(26)   NOT NULL,
    company_id      BIGINT        NOT NULL,
    branch_id       BIGINT        NOT NULL,
    document_type   VARCHAR(60)   NOT NULL,            -- SUPPLIER_PAYMENT, PAYMENT_RUN, MANUAL_JOURNAL
    payload         JSONB         NOT NULL,            -- what was entered, posted only once approved
    summary         VARCHAR(500)  NOT NULL,
    amount          NUMERIC(19,4) NOT NULL,
    currency        VARCHAR(3)    NOT NULL,
    status          VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    posted_uid      VARCHAR(26),                       -- the payment or journal it became
    posted_at       TIMESTAMPTZ,
    posted_by       BIGINT,
    version         BIGINT        NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by      BIGINT        NOT NULL,
    updated_at      TIMESTAMPTZ,
    updated_by      BIGINT,
    CONSTRAINT uq_pending_operation_uid     UNIQUE (uid),
    CONSTRAINT fk_pending_operation_company FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT fk_pending_operation_branch  FOREIGN KEY (branch_id)  REFERENCES branches (id),
    CONSTRAINT chk_pending_operation_amount CHECK (amount >= 0),
    CONSTRAINT chk_pending_operation_status CHECK (status IN ('PENDING','POSTED','REJECTED','CANCELLED')),
    CONSTRAINT chk_pending_operation_posted CHECK ((status = 'POSTED') = (posted_uid IS NOT NULL))
);
CREATE INDEX ix_pending_operations_list ON pending_operations (company_id, status, created_at DESC);

-- The "approval waiting" alert was addressed to a permission that does not exist, so nobody got it.
UPDATE notification_types SET audience_permission = 'APPROVALS.DECIDE'
WHERE type_key = 'APPROVAL_PENDING' AND audience_permission = 'PURCHASE.PO.APPROVE';
