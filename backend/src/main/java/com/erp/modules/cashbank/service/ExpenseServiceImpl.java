package com.erp.modules.cashbank.service;

import com.erp.modules.cashbank.domain.dto.CashTransactionDto;
import com.erp.modules.cashbank.domain.dto.ExpenseDto;
import com.erp.modules.cashbank.domain.dto.RecordDirectEntryRequest;
import com.erp.modules.cashbank.domain.dto.RecordExpenseRequest;
import com.erp.modules.cashbank.domain.enums.CashTxnDirection;
import com.erp.modules.cashbank.domain.enums.ExpenseKind;
import com.erp.modules.gl.service.ExpenseGlAccounts;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.PermissionChecks;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ExpenseServiceImpl implements ExpenseService {

    private static final int MAX_LISTED = 100;

    /** An expense is a direct entry out of cash or bank against an expense account. */
    private static final String SELECT = """
            SELECT t.uid, t.txn_number, t.txn_date, t.amount, t.currency, t.memo,
                   a.uid AS account_uid, a.name AS account_name,
                   g.account_code AS gl_code, g.name AS gl_name
            FROM cash_transactions t
            JOIN cash_bank_accounts a ON a.id = t.cash_bank_account_id
            JOIN chart_of_accounts g ON g.id = t.counter_gl_account_id
            WHERE t.company_id = ? AND t.direction = 'OUT' AND t.txn_type = 'DIRECT_ENTRY'
              AND g.account_type = 'EXPENSE'
            """;

    private final CashDirectEntryService entries;
    private final ExpenseGlAccounts      expenseAccounts;
    private final CompanyRepository      companies;
    private final ScopeGuard             scopeGuard;
    private final BranchReadGuard        branchGuard;
    private final JdbcTemplate           jdbc;
    private final PermissionChecks       permissions;

    public ExpenseServiceImpl(CashDirectEntryService entries, ExpenseGlAccounts expenseAccounts,
                              CompanyRepository companies, ScopeGuard scopeGuard,
                              BranchReadGuard branchGuard, JdbcTemplate jdbc,
                              PermissionChecks permissions) {
        this.permissions     = permissions;
        this.entries         = entries;
        this.expenseAccounts = expenseAccounts;
        this.companies       = companies;
        this.scopeGuard      = scopeGuard;
        this.branchGuard     = branchGuard;
        this.jdbc            = jdbc;
    }

    @Override
    public ExpenseDto record(RecordExpenseRequest req) {
        Company company = companies.findByUid(req.companyUid())
                .orElseThrow(() -> new NotFoundException("Company not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), company.getId());
        String zone = company.getTimeZone() != null ? company.getTimeZone() : "Africa/Dar_es_Salaam";
        if (req.paidOn().isAfter(LocalDate.now(ZoneId.of(zone)))) {
            throw new IllegalArgumentException("The date paid cannot be in the future.");
        }
        String note = req.note() == null ? "" : req.note().trim();
        String memo = note.isEmpty() ? req.kind().label() : req.kind().label() + ": " + note;
        assertNotJustRecorded(company.getId(), req, memo);

        CashTransactionDto entry = entries.recordDirectEntry(new RecordDirectEntryRequest(
                req.companyUid(), req.cashBankAccountUid(), CashTxnDirection.OUT, req.amount(),
                req.paidOn(), accountFor(company.getId(), req.kind()), memo, req.vatAmount()));
        String paidFrom = jdbc.queryForObject("SELECT name FROM cash_bank_accounts WHERE id = ?",
                String.class, entry.cashBankAccountId());
        return new ExpenseDto(entry.uid(), entry.txnNumber(), req.kind(), req.kind().label(),
                entry.amount(), entry.currency(), entry.txnDate(), req.cashBankAccountUid(), paidFrom,
                note.isEmpty() ? null : note);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExpenseDto> recent(Long companyId, int limit) {
        RequestContext.Principal caller = RequestContext.get();
        scopeGuard.assertCanActIn(caller, companyId);
        String own = permissions.has("CASH.VIEW") ? "" : " AND t.created_by = " + caller.userId();
        return jdbc.query(SELECT + own
                        + branchGuard.readScope(caller, companyId, null).sql("t.branch_id")
                        + " ORDER BY t.txn_date DESC, t.id DESC LIMIT ?",
                rowMapper(), companyId, Math.max(1, Math.min(limit, MAX_LISTED)));
    }

    private String accountFor(Long companyId, ExpenseKind kind) {
        Optional<String> uid = kind.createdName() == null
                ? expenseAccounts.standard(companyId, kind.accountCode())
                : expenseAccounts.findOrAdd(companyId, kind.accountCode(), kind.createdName());
        return uid.orElseThrow(() -> new ConflictException("There is no account to book \""
                + kind.label() + "\" to. Ask your accountant to record it with Cash / Bank Entry."));
    }

    /** A second tap, or a retry after a lost connection, must not record the same expense twice. */
    private void assertNotJustRecorded(Long companyId, RecordExpenseRequest req, String memo) {
        RequestContext.Principal caller = RequestContext.get();
        List<String> same = jdbc.queryForList("""
                SELECT t.txn_number FROM cash_transactions t
                JOIN cash_bank_accounts a ON a.id = t.cash_bank_account_id
                WHERE t.company_id = ? AND a.uid = ? AND t.direction = 'OUT'
                  AND t.txn_type = 'DIRECT_ENTRY' AND t.amount = ? AND t.txn_date = ? AND t.memo = ?
                  AND t.created_by = ? AND t.created_at > now() - INTERVAL '2 minutes'
                """, String.class, companyId, req.cashBankAccountUid(), req.amount(), req.paidOn(), memo,
                caller != null ? caller.userId() : null);
        if (!same.isEmpty()) {
            throw new ConflictException("You recorded the same expense a moment ago (" + same.get(0)
                    + "). If this is another one, say so in the note.");
        }
    }

    private static RowMapper<ExpenseDto> rowMapper() {
        return (rs, n) -> {
            String glName = rs.getString("gl_name");
            ExpenseKind kind = ExpenseKind.of(rs.getString("gl_code"), glName);
            String memo = rs.getString("memo");
            return new ExpenseDto(rs.getString("uid"), rs.getString("txn_number"), kind,
                    kind != null ? kind.label() : glName, rs.getBigDecimal("amount"),
                    rs.getString("currency"), rs.getObject("txn_date", LocalDate.class),
                    rs.getString("account_uid"), rs.getString("account_name"), noteOf(kind, memo));
        };
    }

    /** The note as it was typed: the memo without the kind this service put in front of it. */
    private static String noteOf(ExpenseKind kind, String memo) {
        if (kind == null || memo == null) {
            return memo;
        }
        if (memo.equals(kind.label())) {
            return null;
        }
        String prefix = kind.label() + ": ";
        return memo.startsWith(prefix) ? memo.substring(prefix.length()) : memo;
    }
}
