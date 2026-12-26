-- ============================================================================
-- V127 — Links a product to its variant group (#489).
-- DDL approved by the owner 2026-12-26. Additive only, no backfill.
-- ============================================================================

-- link a product to its group. The products table itself gains NO column.
-- The foreign key takes SHARE ROW EXCLUSIVE on products: reads (tills) continue, writes wait.
SET LOCAL lock_timeout = '10s';

CREATE TABLE product_variants (
    product_id   BIGINT        PRIMARY KEY,                    -- a product is in at most one group
    company_id   BIGINT        NOT NULL,
    group_id     BIGINT        NOT NULL,
    variant_key  VARCHAR(200)  NOT NULL,                       -- sorted value ids, e.g. "12-31"
    version      BIGINT        NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by   BIGINT,
    updated_at   TIMESTAMPTZ,
    updated_by   BIGINT,
    CONSTRAINT uq_product_variant_combo   UNIQUE (group_id, variant_key),   -- no two "128GB Black"
    CONSTRAINT fk_product_variant_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_product_variant_group   FOREIGN KEY (group_id)   REFERENCES product_variant_groups (id)
);

CREATE TABLE product_variant_values (
    id                  BIGSERIAL  PRIMARY KEY,
    company_id          BIGINT     NOT NULL,
    product_id          BIGINT     NOT NULL,
    attribute_id        BIGINT     NOT NULL,
    attribute_value_id  BIGINT     NOT NULL,
    CONSTRAINT uq_product_variant_value         UNIQUE (product_id, attribute_id),  -- one colour per variant
    CONSTRAINT fk_product_variant_value_variant FOREIGN KEY (product_id) REFERENCES product_variants (product_id),
    CONSTRAINT fk_product_variant_value_value   FOREIGN KEY (attribute_value_id, attribute_id)
        REFERENCES product_attribute_values (id, attribute_id)                      -- "Black" must be a Colour
);
CREATE INDEX ix_product_variant_values_value ON product_variant_values (attribute_value_id);
