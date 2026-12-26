-- V138: "missing stock" as a write-off reason
SET LOCAL lock_timeout = '10s';

ALTER TABLE stock_write_offs
    DROP CONSTRAINT chk_stock_write_off_reason,
    ADD CONSTRAINT chk_stock_write_off_reason CHECK (reason_code IN ('EXPIRY','DAMAGE','RECALL','SHRINKAGE','OTHER'));
