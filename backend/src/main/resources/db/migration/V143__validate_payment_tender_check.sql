-- V143: check the old payment rows. This takes a light lock that lets tills keep selling.
SET LOCAL lock_timeout = '10s';

ALTER TABLE sales_invoice_payments VALIDATE CONSTRAINT chk_sales_invoice_payment_tender;
