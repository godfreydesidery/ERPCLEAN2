-- V141: table bookings with deposits, delivery orders, and one till that works without internet
SET LOCAL lock_timeout = '10s';

CREATE TABLE restaurant_reservations (
    id                       BIGSERIAL     PRIMARY KEY,
    uid                      VARCHAR(26)   NOT NULL,
    company_id               BIGINT        NOT NULL,
    branch_id                BIGINT        NOT NULL,
    reservation_number       VARCHAR(30)   NOT NULL,
    guest_name               VARCHAR(120)  NOT NULL,
    guest_phone              VARCHAR(30),
    party_size               SMALLINT      NOT NULL,
    reserved_from            TIMESTAMPTZ   NOT NULL,
    reserved_until           TIMESTAMPTZ   NOT NULL,
    note                     VARCHAR(255),
    status                   VARCHAR(12)   NOT NULL DEFAULT 'BOOKED',
    restaurant_order_id      BIGINT,                                   -- the order opened on arrival
    cancelled_at             TIMESTAMPTZ,
    cancelled_by             BIGINT,
    cancel_reason            VARCHAR(255),
    version                  BIGINT        NOT NULL DEFAULT 0,
    created_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by               BIGINT,
    updated_at               TIMESTAMPTZ,
    updated_by               BIGINT,
    CONSTRAINT uq_restaurant_reservation_uid     UNIQUE (uid),
    CONSTRAINT uq_restaurant_reservation_number  UNIQUE (company_id, reservation_number),
    CONSTRAINT fk_restaurant_reservation_company FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT fk_restaurant_reservation_branch  FOREIGN KEY (branch_id)  REFERENCES branches (id),
    CONSTRAINT fk_restaurant_reservation_order   FOREIGN KEY (restaurant_order_id) REFERENCES restaurant_orders (id),
    CONSTRAINT chk_restaurant_reservation_party  CHECK (party_size > 0),
    CONSTRAINT chk_restaurant_reservation_time   CHECK (reserved_until > reserved_from),
    CONSTRAINT chk_restaurant_reservation_status CHECK (status IN ('BOOKED','SEATED','CANCELLED','NO_SHOW')),
    CONSTRAINT chk_restaurant_reservation_seated CHECK (status <> 'SEATED' OR restaurant_order_id IS NOT NULL)
);
CREATE INDEX ix_restaurant_reservations_day ON restaurant_reservations (branch_id, reserved_from);
CREATE INDEX ix_restaurant_reservations_order ON restaurant_reservations (restaurant_order_id)
    WHERE restaurant_order_id IS NOT NULL;

CREATE TABLE restaurant_reservation_tables (
    restaurant_reservation_id  BIGINT NOT NULL,
    restaurant_table_id        BIGINT NOT NULL,
    PRIMARY KEY (restaurant_reservation_id, restaurant_table_id),
    CONSTRAINT fk_reservation_table_reservation FOREIGN KEY (restaurant_reservation_id) REFERENCES restaurant_reservations (id),
    CONSTRAINT fk_reservation_table_table       FOREIGN KEY (restaurant_table_id)       REFERENCES restaurant_tables (id)
);
CREATE INDEX ix_reservation_tables_table ON restaurant_reservation_tables (restaurant_table_id);

-- Every deposit event is a new row: taken, used on a bill, given back, or kept after a no-show.
CREATE TABLE restaurant_deposits (
    id                         BIGSERIAL     PRIMARY KEY,
    uid                        VARCHAR(26)   NOT NULL,
    company_id                 BIGINT        NOT NULL,
    branch_id                  BIGINT        NOT NULL,
    restaurant_reservation_id  BIGINT        NOT NULL,
    entry_type                 VARCHAR(10)   NOT NULL,
    pos_session_id             BIGINT,
    tender_type                VARCHAR(20),
    cash_bank_account_id       BIGINT,
    sales_invoice_id           BIGINT,
    amount                     NUMERIC(19,4) NOT NULL,
    currency                   VARCHAR(3)    NOT NULL,
    reference                  VARCHAR(80),
    reason                     VARCHAR(255),
    approved_by                BIGINT,
    idempotency_key            VARCHAR(64),
    journal_entry_uid          VARCHAR(26),
    created_at                 TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by                 BIGINT,
    CONSTRAINT uq_restaurant_deposit_uid         UNIQUE (uid),
    CONSTRAINT uq_restaurant_deposit_key         UNIQUE (company_id, idempotency_key),
    CONSTRAINT fk_restaurant_deposit_company     FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT fk_restaurant_deposit_branch      FOREIGN KEY (branch_id)  REFERENCES branches (id),
    CONSTRAINT fk_restaurant_deposit_reservation FOREIGN KEY (restaurant_reservation_id) REFERENCES restaurant_reservations (id),
    CONSTRAINT fk_restaurant_deposit_session     FOREIGN KEY (pos_session_id)       REFERENCES pos_sessions (id),
    CONSTRAINT fk_restaurant_deposit_account     FOREIGN KEY (cash_bank_account_id) REFERENCES cash_bank_accounts (id),
    CONSTRAINT fk_restaurant_deposit_invoice     FOREIGN KEY (sales_invoice_id)     REFERENCES sales_invoices (id),
    CONSTRAINT chk_restaurant_deposit_amount     CHECK (amount > 0),
    CONSTRAINT chk_restaurant_deposit_type       CHECK (entry_type IN ('TAKEN','USED','REFUNDED','KEPT')),
    CONSTRAINT chk_restaurant_deposit_money      CHECK (
        entry_type NOT IN ('TAKEN','REFUNDED') OR
        (pos_session_id IS NOT NULL AND cash_bank_account_id IS NOT NULL AND tender_type IN ('CASH','MOBILE_MONEY','CARD'))),
    CONSTRAINT chk_restaurant_deposit_used       CHECK ((entry_type = 'USED') = (sales_invoice_id IS NOT NULL))
);
CREATE INDEX ix_restaurant_deposits_reservation ON restaurant_deposits (restaurant_reservation_id);
CREATE INDEX ix_restaurant_deposits_session     ON restaurant_deposits (pos_session_id) WHERE pos_session_id IS NOT NULL;

CREATE TABLE restaurant_riders (
    id          BIGSERIAL     PRIMARY KEY,
    uid         VARCHAR(26)   NOT NULL,
    company_id  BIGINT        NOT NULL,
    branch_id   BIGINT        NOT NULL,
    name        VARCHAR(120)  NOT NULL,
    phone       VARCHAR(30),
    status      VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    version     BIGINT        NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by  BIGINT,
    updated_at  TIMESTAMPTZ,
    updated_by  BIGINT,
    CONSTRAINT uq_restaurant_rider_uid     UNIQUE (uid),
    CONSTRAINT uq_restaurant_rider_name    UNIQUE (branch_id, name),
    CONSTRAINT fk_restaurant_rider_company FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT fk_restaurant_rider_branch  FOREIGN KEY (branch_id)  REFERENCES branches (id),
    CONSTRAINT chk_restaurant_rider_status CHECK (status IN ('ACTIVE','INACTIVE','ARCHIVED'))
);

CREATE TABLE restaurant_deliveries (
    id                   BIGSERIAL     PRIMARY KEY,
    uid                  VARCHAR(26)   NOT NULL,
    company_id           BIGINT        NOT NULL,
    branch_id            BIGINT        NOT NULL,
    restaurant_order_id  BIGINT        NOT NULL,
    phone                VARCHAR(30)   NOT NULL,
    address              VARCHAR(500)  NOT NULL,
    fee_amount           NUMERIC(19,4) NOT NULL DEFAULT 0,
    rider_id             BIGINT,
    status               VARCHAR(12)   NOT NULL DEFAULT 'PREPARING',
    sent_out_at          TIMESTAMPTZ,
    delivered_at         TIMESTAMPTZ,
    returned_at          TIMESTAMPTZ,
    return_reason        VARCHAR(255),
    version              BIGINT        NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by           BIGINT,
    updated_at           TIMESTAMPTZ,
    updated_by           BIGINT,
    CONSTRAINT uq_restaurant_delivery_uid     UNIQUE (uid),
    CONSTRAINT uq_restaurant_delivery_order   UNIQUE (restaurant_order_id),
    CONSTRAINT fk_restaurant_delivery_company FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT fk_restaurant_delivery_branch  FOREIGN KEY (branch_id)  REFERENCES branches (id),
    CONSTRAINT fk_restaurant_delivery_order   FOREIGN KEY (restaurant_order_id) REFERENCES restaurant_orders (id),
    CONSTRAINT fk_restaurant_delivery_rider   FOREIGN KEY (rider_id)   REFERENCES restaurant_riders (id),
    CONSTRAINT chk_restaurant_delivery_fee    CHECK (fee_amount >= 0),
    CONSTRAINT chk_restaurant_delivery_status CHECK (status IN ('PREPARING','OUT','DELIVERED','RETURNED')),
    CONSTRAINT chk_restaurant_delivery_rider  CHECK (status = 'PREPARING' OR rider_id IS NOT NULL)
);
CREATE INDEX ix_restaurant_deliveries_rider ON restaurant_deliveries (rider_id, status);

ALTER TABLE restaurant_orders
    DROP CONSTRAINT chk_restaurant_order_type,
    ADD CONSTRAINT chk_restaurant_order_type CHECK (order_type IN ('DINE_IN','TAKEAWAY','DELIVERY')),
    ADD COLUMN opened_offline     BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN offline_client_key VARCHAR(64),
    ADD CONSTRAINT chk_restaurant_order_offline_key CHECK (opened_offline = false OR offline_client_key IS NOT NULL);
CREATE UNIQUE INDEX ux_restaurant_orders_offline_key ON restaurant_orders (company_id, offline_client_key)
    WHERE offline_client_key IS NOT NULL;

ALTER TABLE pos_tills ADD COLUMN restaurant_offline_main BOOLEAN NOT NULL DEFAULT false;
CREATE UNIQUE INDEX ux_pos_tills_restaurant_offline_main ON pos_tills (branch_id) WHERE restaurant_offline_main;
