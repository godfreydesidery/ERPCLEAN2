-- V135: near-expiry alert, and "issue to project" allowed again (V59 dropped it from the list by mistake)
SET LOCAL lock_timeout = '10s';

ALTER TABLE notification_types DROP CONSTRAINT chk_notification_type_key;
ALTER TABLE notification_types ADD CONSTRAINT chk_notification_type_key CHECK (type_key IN (
    'LOW_STOCK','INVOICE_OVERDUE','PAYMENT_RECEIVED','APPROVAL_PENDING',
    'GOODS_RECEIVED','DELIVERY_CONFIRMED','NEAR_EXPIRY'));

ALTER TABLE stock_movements DROP CONSTRAINT chk_stock_movement_type;
ALTER TABLE stock_movements ADD CONSTRAINT chk_stock_movement_type CHECK (movement_type IN (
    'GOODS_RECEIPT','SALE_ISSUE','SALE_REVERSAL','GOODS_RECEIPT_REVERSAL','ADJUSTMENT','OPENING_BALANCE',
    'PURCHASE_RETURN','TRANSFER_OUT','TRANSFER_IN','PRODUCTION_ISSUE','PRODUCTION_RECEIPT',
    'PRODUCTION_ISSUE_REVERSAL','PRODUCTION_RECEIPT_REVERSAL','ISSUE_TO_PROJECT'));

-- Existing companies get the alert; new companies get it from the seeder in the code.
INSERT INTO notification_types (uid, company_id, type_key, display_name, description,
    audience_permission, branch_scoped, default_channels, severity,
    title_template, body_template, link_route_template, company_enabled, status)
SELECT 'NT' || lpad(c.id::text,6,'0') || substr(md5('NEAR_EXPIRY'),1,12), c.id, 'NEAR_EXPIRY',
    'Stock near expiry', 'A batch in stock has expired or expires within the warning period.',
    'INVENTORY.EXPIRY.VIEW', true, 'IN_APP', 'WARNING',
    'Near expiry: {productName}', 'Batch {lotNumber} of {productName} expires on {expiryDate}. In stock: {qtyOnHand}.',
    '/stock/batches', true, 'ACTIVE'
FROM companies c
ON CONFLICT (company_id, type_key) DO NOTHING;
