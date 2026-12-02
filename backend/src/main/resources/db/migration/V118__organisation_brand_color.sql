-- Per-tenant brand colour for the web UI (premium look; DDL approved by the owner 2026-12-02).
--
-- Set ONLY by the platform operator: PUT /api/v1/organisations/uid/{uid}/brand-color, gated on the
-- platform-module code ORG.CREATE and re-checked in OrganisationServiceImpl.setBrandColor. A tenant's
-- own administrator cannot change it (owner ruling: Orbix sets each client's colour).
--
-- NULL = the product's default blue. Nullable with no default, so existing rows need no backfill;
-- the CHECK is satisfied by NULL. organisations holds a handful of rows, so the validation scan the
-- inline CHECK needs is instant - but ALTER TABLE still takes an ACCESS EXCLUSIVE lock, hence the
-- lock timeout (CI rule 3).
SET LOCAL lock_timeout = '10s';

ALTER TABLE organisations
    ADD COLUMN brand_color VARCHAR(7) NULL
    CONSTRAINT ck_organisations_brand_color CHECK (brand_color ~ '^#[0-9a-fA-F]{6}$');
