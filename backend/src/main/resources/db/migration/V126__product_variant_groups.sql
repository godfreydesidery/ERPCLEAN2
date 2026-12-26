-- ============================================================================
-- V126 — Product attributes, their values and variant groups (#489).
-- DDL approved by the owner 2026-12-26. Additive only, no backfill.
-- ============================================================================

-- attributes (Colour, Storage), their values, and variant groups. New tables only;
-- the foreign keys to companies briefly block writes to companies (reads continue).
SET LOCAL lock_timeout = '10s';

CREATE TABLE product_attributes (
    id          BIGSERIAL    PRIMARY KEY,
    uid         VARCHAR(26)  NOT NULL,
    company_id  BIGINT       NOT NULL,
    name        VARCHAR(40)  NOT NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    version     BIGINT       NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by  BIGINT,
    updated_at  TIMESTAMPTZ,
    updated_by  BIGINT,
    CONSTRAINT uq_product_attribute_uid    UNIQUE (uid),
    CONSTRAINT fk_product_attribute_co     FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT chk_product_attribute_name  CHECK (btrim(name) <> ''),
    CONSTRAINT chk_product_attribute_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'ARCHIVED'))
);
CREATE UNIQUE INDEX uq_product_attribute_name_ci ON product_attributes (company_id, lower(btrim(name)));

CREATE TABLE product_attribute_values (
    id            BIGSERIAL    PRIMARY KEY,
    uid           VARCHAR(26)  NOT NULL,
    company_id    BIGINT       NOT NULL,
    attribute_id  BIGINT       NOT NULL,
    value         VARCHAR(40)  NOT NULL,
    sort_order    SMALLINT     NOT NULL DEFAULT 0,             -- 64GB before 128GB
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    version       BIGINT       NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by    BIGINT,
    updated_at    TIMESTAMPTZ,
    updated_by    BIGINT,
    CONSTRAINT uq_product_attribute_value_uid  UNIQUE (uid),
    CONSTRAINT uq_product_attribute_value_attr UNIQUE (id, attribute_id),   -- target of the composite FK below
    CONSTRAINT fk_product_attribute_value_attr FOREIGN KEY (attribute_id) REFERENCES product_attributes (id),
    CONSTRAINT chk_product_attribute_value     CHECK (btrim(value) <> ''),
    CONSTRAINT chk_product_attribute_value_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'ARCHIVED'))
);
CREATE UNIQUE INDEX uq_product_attribute_value_ci ON product_attribute_values (attribute_id, lower(btrim(value)));

CREATE TABLE product_variant_groups (
    id          BIGSERIAL     PRIMARY KEY,
    uid         VARCHAR(26)   NOT NULL,
    company_id  BIGINT        NOT NULL,
    name        VARCHAR(160)  NOT NULL,                        -- "Samsung A15"
    status      VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    version     BIGINT        NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by  BIGINT,
    updated_at  TIMESTAMPTZ,
    updated_by  BIGINT,
    CONSTRAINT uq_product_variant_group_uid    UNIQUE (uid),
    CONSTRAINT fk_product_variant_group_co     FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT chk_product_variant_group_name  CHECK (btrim(name) <> ''),
    CONSTRAINT chk_product_variant_group_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'ARCHIVED'))
);
CREATE UNIQUE INDEX uq_product_variant_group_name_ci ON product_variant_groups (company_id, lower(btrim(name)));

-- Which attributes the group varies by, in naming order (Storage, then Colour).
CREATE TABLE product_variant_group_attributes (
    id            BIGSERIAL  PRIMARY KEY,
    company_id    BIGINT     NOT NULL,
    group_id      BIGINT     NOT NULL,
    attribute_id  BIGINT     NOT NULL,
    position      SMALLINT   NOT NULL,
    CONSTRAINT uq_product_variant_group_attr  UNIQUE (group_id, attribute_id),
    CONSTRAINT uq_product_variant_group_pos   UNIQUE (group_id, position),
    CONSTRAINT fk_product_variant_group_attr_group FOREIGN KEY (group_id)     REFERENCES product_variant_groups (id),
    CONSTRAINT fk_product_variant_group_attr_attr  FOREIGN KEY (attribute_id) REFERENCES product_attributes (id)
);
