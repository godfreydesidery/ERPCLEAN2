-- G-18 / G-19: keep the buyer's details as they were on the day of sale, and why VAT was relieved.
SET LOCAL lock_timeout = '10s';
ALTER TABLE sales_invoices
  ADD COLUMN buyer_name      VARCHAR(200),
  ADD COLUMN buyer_tin       VARCHAR(60),
  ADD COLUMN buyer_vrn       VARCHAR(40),
  ADD COLUMN buyer_address   VARCHAR(500),
  ADD COLUMN vat_relief_kind VARCHAR(20),  -- EXEMPT_CUSTOMER or EXPORT
  ADD COLUMN vat_relief_ref  VARCHAR(80);  -- certificate or export document no.
