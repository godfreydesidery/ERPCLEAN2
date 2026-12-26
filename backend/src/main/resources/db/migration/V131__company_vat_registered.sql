-- G-19: is this company registered for VAT? Every existing company stays registered.
SET LOCAL lock_timeout = '10s';
ALTER TABLE companies
  ADD COLUMN vat_registered BOOLEAN NOT NULL DEFAULT TRUE;
