-- V142: ledger accounts for tips, deposits, service charge, waste and staff meals; tip and deposit
-- payouts at the till; a booking deposit as a way to pay a bill
SET LOCAL lock_timeout = '10s';

ALTER TABLE gl_configs
    DROP CONSTRAINT chk_gl_config_key,
    ADD CONSTRAINT chk_gl_config_key CHECK (config_key IN (
        'SALES_REVENUE', 'VAT_PAYABLE', 'ACCOUNTS_RECEIVABLE', 'CASH', 'INVENTORY', 'COGS',
        'ACCOUNTS_PAYABLE', 'BAD_DEBT_EXPENSE', 'OPENING_BALANCE_EQUITY', 'PURCHASES', 'VAT_INPUT',
        'VAT_DUE', 'WHT_PAYABLE', 'WHT_RECEIVABLE', 'RETAINED_EARNINGS', 'GRNI', 'STOCK_ADJUSTMENT',
        'LANDED_COST_CLEARING', 'POS_CASH_OVER', 'POS_CASH_SHORT', 'FIXED_ASSETS', 'FIXED_ASSET_CLEARING',
        'ACCUMULATED_DEPRECIATION', 'DEPRECIATION_EXPENSE', 'GAIN_LOSS_ON_DISPOSAL', 'REVALUATION_RESERVE',
        'SALARY_EXPENSE', 'EMPLOYER_STATUTORY_EXPENSE', 'PAYE_PAYABLE', 'NSSF_PAYABLE', 'WCF_PAYABLE',
        'SDL_PAYABLE', 'HESLB_PAYABLE', 'NET_WAGES_PAYABLE', 'EMPLOYEE_LOAN_RECEIVABLE', 'WIP_INVENTORY',
        'FINISHED_GOODS', 'LABOUR_APPLIED', 'OVERHEAD_APPLIED', 'MANUFACTURING_VARIANCE',
        'REALIZED_FX_GAIN', 'REALIZED_FX_LOSS', 'UNREALIZED_FX_GAIN', 'UNREALIZED_FX_LOSS',
        'POS_TILL_EXPENSE', 'COMPLIMENTARY_EXPENSE',
        -- V142
        'TIPS_PAYABLE', 'CUSTOMER_DEPOSITS', 'SERVICE_CHARGE_REVENUE', 'FOOD_WASTE', 'STAFF_MEALS'));

ALTER TABLE pos_session_payouts
    ADD COLUMN tip_waiter_id BIGINT,                                   -- whose tips were paid out
    ADD CONSTRAINT fk_pos_session_payout_tip_waiter FOREIGN KEY (tip_waiter_id) REFERENCES app_users (id),
    DROP CONSTRAINT chk_pos_session_payout_type,
    ADD CONSTRAINT chk_pos_session_payout_type CHECK (
        payout_type IN ('REFUND','PAID_OUT','EXPENSE','SAFE_DROP','TIP_PAYOUT','DEPOSIT_REFUND')),
    ADD CONSTRAINT chk_pos_session_payout_tip CHECK ((payout_type = 'TIP_PAYOUT') = (tip_waiter_id IS NOT NULL));
CREATE INDEX ix_pos_session_payouts_tip_waiter ON pos_session_payouts (company_id, tip_waiter_id)
    WHERE tip_waiter_id IS NOT NULL;

-- NOT VALID: new rows are checked, old rows are not read here, so tills are not held up.
ALTER TABLE sales_invoice_payments
    DROP CONSTRAINT chk_sales_invoice_payment_tender,
    ADD CONSTRAINT chk_sales_invoice_payment_tender CHECK (
        tender_type IN ('CASH','MOBILE_MONEY','CHEQUE','CARD','COMPLIMENTARY','DEPOSIT')) NOT VALID;
