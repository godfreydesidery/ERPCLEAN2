package com.erp.modules.sales.service;

import com.erp.modules.sales.repository.PosTenderAccountRepository;
import com.erp.modules.sales.repository.SalesInvoicePaymentRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * ACC-05 / ARC-01: does a cash/bank account take sale tenders? Since a tender that names its
 * cash/bank account posts to that account's own GL link (not the company CASH mapping), such an
 * account receives sales takings in the GL that its cash book never sees — so Cash &amp; Bank must
 * refuse an end-of-day count on it, exactly as it already refuses one on the GL CASH account.
 * Company-scoped: the account id is matched only within {@code companyId}.
 */
@Component
public class SaleTenderAccountQuery {

    private final SalesInvoicePaymentRepository payments;
    private final PosTenderAccountRepository settings;
    private final JdbcTemplate jdbc;

    public SaleTenderAccountQuery(SalesInvoicePaymentRepository payments,
                                  PosTenderAccountRepository settings, JdbcTemplate jdbc) {
        this.payments = payments;
        this.settings = settings;
        this.jdbc = jdbc;
    }

    /** True when any sale tender in {@code companyId} names {@code cashBankAccountId}. */
    @Transactional(readOnly = true)
    public boolean takesSaleTenders(Long companyId, Long cashBankAccountId) {
        if (companyId == null || cashBankAccountId == null) {
            return false;
        }
        return payments.existsByCompanyIdAndCashBankAccountId(companyId, cashBankAccountId);
    }

    /**
     * ADR-0084 A-9: closed shifts still to be reconciled whose cash is on this account — the shifts
     * of tills it backs, and of every till when it is the account all till cash is posted to.
     */
    @Transactional(readOnly = true)
    public int closedShiftsNotReconciled(Long companyId, Long cashBankAccountId) {
        Integer n = jdbc.queryForObject("""
                SELECT COUNT(*) FROM pos_sessions s
                JOIN pos_tills t ON t.id = s.pos_till_id
                WHERE s.company_id = ? AND s.status = 'CLOSED'
                  AND (t.cash_bank_account_id = ? OR EXISTS (
                        SELECT 1 FROM cash_bank_accounts a
                        JOIN gl_configs g ON g.company_id = a.company_id AND g.config_key = 'CASH'
                                         AND g.account_id = a.gl_account_id
                        WHERE a.company_id = s.company_id AND a.id = ?))
                """, Integer.class, companyId, cashBankAccountId, cashBankAccountId);
        return n == null ? 0 : n;
    }

    /** ADR-0077: true when the tills are set to send card, mobile money or cheque takings here. */
    @Transactional(readOnly = true)
    public boolean isTillTakingsAccount(Long companyId, Long cashBankAccountId) {
        return settings.existsByCompanyIdAndCashBankAccountId(companyId, cashBankAccountId);
    }
}
