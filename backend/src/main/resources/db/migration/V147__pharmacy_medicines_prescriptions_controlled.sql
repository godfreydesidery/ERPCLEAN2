-- V147: medicine details, patients, prescriptions, dispensing and controlled-medicine checks
SET LOCAL lock_timeout = '10s';

ALTER TABLE sales_settings
    ADD COLUMN prescription_action      VARCHAR(10) NOT NULL DEFAULT 'OFF',
    ADD COLUMN controlled_second_person BOOLEAN     NOT NULL DEFAULT false,
    ADD CONSTRAINT chk_sales_settings_prescription_action
        CHECK (prescription_action IN ('OFF','RECORD','REQUIRE'));

CREATE TABLE product_medicines (
    product_id        BIGINT        PRIMARY KEY,
    company_id        BIGINT        NOT NULL,
    generic_name      VARCHAR(200),
    strength          VARCHAR(80),
    dosage_form       VARCHAR(40),
    medicine_class    VARCHAR(12)   NOT NULL DEFAULT 'GENERAL',
    controlled_since  TIMESTAMPTZ,                    -- never cleared: keeps the register visible
    version           BIGINT        NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by        BIGINT,
    updated_at        TIMESTAMPTZ,
    updated_by        BIGINT,
    CONSTRAINT fk_product_medicine_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT chk_product_medicine_class  CHECK (medicine_class IN ('GENERAL','PRESCRIPTION','CONTROLLED')),
    CONSTRAINT chk_product_medicine_since  CHECK (medicine_class <> 'CONTROLLED' OR controlled_since IS NOT NULL)
);
CREATE INDEX ix_product_medicines_generic
    ON product_medicines (company_id, lower(btrim(generic_name)));

CREATE TABLE patients (
    id           BIGSERIAL     PRIMARY KEY,
    uid          VARCHAR(26)   NOT NULL,
    company_id   BIGINT        NOT NULL,
    full_name    VARCHAR(200)  NOT NULL,
    phone        VARCHAR(40),
    birth_date   DATE,
    status       VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    version      BIGINT        NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by   BIGINT,
    updated_at   TIMESTAMPTZ,
    updated_by   BIGINT,
    CONSTRAINT uq_patient_uid     UNIQUE (uid),
    CONSTRAINT fk_patient_company FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT chk_patient_name   CHECK (btrim(full_name) <> ''),
    CONSTRAINT chk_patient_status CHECK (status IN ('ACTIVE','INACTIVE','ARCHIVED'))
);
CREATE INDEX ix_patients_name  ON patients (company_id, lower(full_name));
CREATE INDEX ix_patients_phone ON patients (company_id, phone) WHERE phone IS NOT NULL;

CREATE TABLE prescriptions (
    id                    BIGSERIAL     PRIMARY KEY,
    uid                   VARCHAR(26)   NOT NULL,
    company_id            BIGINT        NOT NULL,
    branch_id             BIGINT        NOT NULL,
    prescription_number   VARCHAR(40)   NOT NULL,     -- ours, RX-0001
    paper_number          VARCHAR(60),                -- as written on the paper
    patient_id            BIGINT        NOT NULL,
    patient_name          VARCHAR(200)  NOT NULL,     -- as it was that day
    prescriber_name       VARCHAR(200)  NOT NULL,
    prescriber_reg_no     VARCHAR(60),
    facility_name         VARCHAR(200),
    prescribed_on         DATE          NOT NULL,
    valid_until           DATE,
    repeats_allowed       SMALLINT      NOT NULL DEFAULT 0,
    repeat_interval_days  SMALLINT,
    status                VARCHAR(12)   NOT NULL DEFAULT 'ACTIVE',
    cancel_reason         VARCHAR(255),
    version               BIGINT        NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by            BIGINT,
    updated_at            TIMESTAMPTZ,
    updated_by            BIGINT,
    CONSTRAINT uq_prescription_uid      UNIQUE (uid),
    CONSTRAINT uq_prescription_number   UNIQUE (company_id, prescription_number),
    CONSTRAINT fk_prescription_company  FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT fk_prescription_branch   FOREIGN KEY (branch_id)  REFERENCES branches (id),
    CONSTRAINT fk_prescription_patient  FOREIGN KEY (patient_id) REFERENCES patients (id),
    CONSTRAINT chk_prescription_valid   CHECK (valid_until IS NULL OR valid_until >= prescribed_on),
    CONSTRAINT chk_prescription_repeats CHECK (repeats_allowed BETWEEN 0 AND 24
        AND (repeat_interval_days IS NULL OR repeat_interval_days > 0)),
    CONSTRAINT chk_prescription_status  CHECK (status IN ('ACTIVE','CANCELLED'))
);
CREATE INDEX ix_prescriptions_patient ON prescriptions (patient_id, prescribed_on DESC);
CREATE INDEX ix_prescriptions_list    ON prescriptions (company_id, branch_id, created_at DESC);

CREATE TABLE prescription_lines (
    id               BIGSERIAL     PRIMARY KEY,
    uid              VARCHAR(26)   NOT NULL,
    company_id       BIGINT        NOT NULL,
    prescription_id  BIGINT        NOT NULL,
    line_no          SMALLINT      NOT NULL,
    product_id       BIGINT        NOT NULL,
    product_name     VARCHAR(200)  NOT NULL,
    directions       VARCHAR(255),
    qty_in_base      NUMERIC(19,6) NOT NULL,          -- for one fill, repeats not included
    allow_equal      BOOLEAN       NOT NULL DEFAULT true,
    CONSTRAINT uq_prescription_line_uid     UNIQUE (uid),
    CONSTRAINT uq_prescription_line_no      UNIQUE (prescription_id, line_no),
    CONSTRAINT fk_prescription_line_doc     FOREIGN KEY (prescription_id) REFERENCES prescriptions (id),
    CONSTRAINT fk_prescription_line_product FOREIGN KEY (product_id)      REFERENCES products (id),
    CONSTRAINT chk_prescription_line_qty    CHECK (qty_in_base > 0)
);

-- Append-only: a void or a return adds a REVERSAL row
CREATE TABLE medicine_dispenses (
    id                     BIGSERIAL     PRIMARY KEY,
    uid                    VARCHAR(26)   NOT NULL,
    company_id             BIGINT        NOT NULL,
    branch_id              BIGINT        NOT NULL,
    entry_kind             VARCHAR(10)   NOT NULL,
    reverses_id            BIGINT,
    source_uid             VARCHAR(26)   NOT NULL,    -- the invoice, or the return that reversed it
    sales_invoice_line_id  BIGINT        NOT NULL,
    product_id             BIGINT        NOT NULL,
    medicine_class         VARCHAR(12)   NOT NULL,    -- as it was at the sale
    qty_in_base            NUMERIC(19,6) NOT NULL,    -- + dispensed, - reversed
    prescription_line_id   BIGINT,
    no_rx_reason           VARCHAR(255),
    authorised_by          BIGINT,                    -- who allowed it without a prescription
    witnessed_by           BIGINT,
    collected_by_name      VARCHAR(200),
    collected_by_id_no     VARCHAR(60),
    dispensed_at           TIMESTAMPTZ   NOT NULL,
    dispensed_by           BIGINT,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by             BIGINT,
    CONSTRAINT uq_medicine_dispense_uid      UNIQUE (uid),
    CONSTRAINT fk_medicine_dispense_reverses FOREIGN KEY (reverses_id)           REFERENCES medicine_dispenses (id),
    CONSTRAINT fk_medicine_dispense_inv_line FOREIGN KEY (sales_invoice_line_id) REFERENCES sales_invoice_lines (id),
    CONSTRAINT fk_medicine_dispense_product  FOREIGN KEY (product_id)            REFERENCES products (id),
    CONSTRAINT fk_medicine_dispense_rx_line  FOREIGN KEY (prescription_line_id)  REFERENCES prescription_lines (id),
    CONSTRAINT chk_medicine_dispense_class   CHECK (medicine_class IN ('PRESCRIPTION','CONTROLLED')),
    CONSTRAINT chk_medicine_dispense_rx      CHECK (prescription_line_id IS NOT NULL OR no_rx_reason IS NOT NULL),
    CONSTRAINT chk_medicine_dispense_kind    CHECK (
        (entry_kind = 'DISPENSE' AND qty_in_base > 0 AND reverses_id IS NULL) OR
        (entry_kind = 'REVERSAL' AND qty_in_base < 0 AND reverses_id IS NOT NULL))
);
CREATE UNIQUE INDEX uq_medicine_dispense_reversal
    ON medicine_dispenses (reverses_id, source_uid) WHERE reverses_id IS NOT NULL;
CREATE INDEX ix_medicine_dispenses_rx_line  ON medicine_dispenses (prescription_line_id) WHERE prescription_line_id IS NOT NULL;
CREATE INDEX ix_medicine_dispenses_inv_line ON medicine_dispenses (sales_invoice_line_id);
CREATE INDEX ix_medicine_dispenses_product  ON medicine_dispenses (company_id, branch_id, product_id, dispensed_at);

-- Append-only: the shelf counted against the register by two people
CREATE TABLE controlled_drug_checks (
    id            BIGSERIAL     PRIMARY KEY,
    uid           VARCHAR(26)   NOT NULL,
    company_id    BIGINT        NOT NULL,
    branch_id     BIGINT        NOT NULL,
    location_id   BIGINT        NOT NULL,
    product_id    BIGINT        NOT NULL,
    lot_number    VARCHAR(60),                        -- NULL = stock with no batch
    book_qty      NUMERIC(19,6) NOT NULL,
    counted_qty   NUMERIC(19,6) NOT NULL,
    note          VARCHAR(500),
    counted_by    BIGINT        NOT NULL,
    witnessed_by  BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by    BIGINT,
    CONSTRAINT uq_controlled_drug_check_uid      UNIQUE (uid),
    CONSTRAINT fk_controlled_drug_check_location FOREIGN KEY (location_id) REFERENCES stock_locations (id),
    CONSTRAINT fk_controlled_drug_check_product  FOREIGN KEY (product_id)  REFERENCES products (id),
    CONSTRAINT chk_controlled_drug_check_qty     CHECK (counted_qty >= 0),
    CONSTRAINT chk_controlled_drug_check_people  CHECK (witnessed_by IS NULL OR witnessed_by <> counted_by)
);
CREATE INDEX ix_controlled_drug_checks_list ON controlled_drug_checks (company_id, branch_id, product_id, created_at DESC);

ALTER TABLE pos_offline_reviews
    DROP CONSTRAINT chk_pos_offline_review_kind,
    ADD CONSTRAINT chk_pos_offline_review_kind CHECK (kind IN (
        'PRICE_DIFFERENCE','NEGATIVE_STOCK','CLOSED_PERIOD','BELOW_COST','HELD','NO_PRESCRIPTION'));
