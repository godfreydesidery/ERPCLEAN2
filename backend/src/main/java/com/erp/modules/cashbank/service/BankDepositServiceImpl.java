package com.erp.modules.cashbank.service;

import com.erp.modules.cashbank.domain.dto.BankDepositDto;
import com.erp.modules.cashbank.domain.dto.CashTransferDto;
import com.erp.modules.cashbank.domain.dto.DepositSessionDto;
import com.erp.modules.cashbank.domain.dto.RecordBankDepositRequest;
import com.erp.modules.cashbank.domain.dto.RecordTransferRequest;
import com.erp.modules.cashbank.domain.entity.BankDeposit;
import com.erp.modules.cashbank.domain.entity.CashBankAccount;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.cashbank.repository.BankDepositRepository;
import com.erp.modules.cashbank.repository.CashBankAccountRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.BranchReadScope;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bank deposits (ADR-0084 A-10). The money moves through {@link CashTransferService}, so there is one
 * posting and one pair of cash-book rows like any transfer; this adds the slip and the shifts. POS
 * shifts belong to the sales module and are read with company-scoped SQL.
 */
@Service
@Transactional
public class BankDepositServiceImpl implements BankDepositService {

    private static final int MAX_OPEN_SESSIONS = 200;

    private static final String DEPOSITS = """
             FROM bank_deposits d
             JOIN branches b            ON b.id = d.branch_id
             JOIN cash_bank_accounts f  ON f.id = d.from_account_id
             JOIN cash_bank_accounts k  ON k.id = d.bank_account_id
             JOIN cash_transfers t      ON t.id = d.cash_transfer_id
             LEFT JOIN app_users u      ON u.id = d.created_by
             WHERE d.company_id = ?""";

    private static final String DEPOSIT_COLUMNS = """
            SELECT d.*, b.name AS branch_name, f.uid AS from_uid, f.name AS from_name,
                   k.uid AS bank_uid, k.name AS bank_name, t.uid AS transfer_uid,
                   t.transfer_number, t.journal_entry_ref, u.display_name AS recorder,
                   (SELECT COUNT(*) FROM bank_deposit_sessions x WHERE x.bank_deposit_id = d.id)
                       AS session_count
            """;

    private static final String SESSIONS = """
            SELECT s.uid, s.session_number, t.name AS till_name, u.display_name AS cashier_name,
                   s.closed_at, s.counted_cash_amount,
                   (SELECT COALESCE(SUM(p.amount), 0) FROM pos_session_payouts p
                    WHERE p.pos_session_id = s.id AND p.payout_type = 'SAFE_DROP') AS dropped
            FROM pos_sessions s
            JOIN pos_tills t ON t.id = s.pos_till_id
            LEFT JOIN app_users u ON u.id = s.cashier_id
            WHERE s.company_id = ?
            """;

    private static final RowMapper<BankDepositDto> DEPOSIT = (rs, n) -> new BankDepositDto(
            rs.getLong("id"), rs.getString("uid"), rs.getLong("company_id"), rs.getLong("branch_id"),
            rs.getString("branch_name"), rs.getString("deposit_number"),
            rs.getObject("deposit_date", LocalDate.class), rs.getString("slip_number"),
            rs.getString("from_uid"), rs.getString("from_name"), rs.getString("bank_uid"),
            rs.getString("bank_name"), rs.getBigDecimal("amount"), rs.getString("currency"),
            rs.getString("note"), rs.getString("transfer_uid"), rs.getString("transfer_number"),
            rs.getString("journal_entry_ref"), rs.getTimestamp("created_at").toInstant(),
            rs.getString("recorder"), rs.getInt("session_count"), null);

    private static final RowMapper<DepositSessionDto> SESSION = (rs, n) -> new DepositSessionDto(
            rs.getString("uid"), rs.getString("session_number"), rs.getString("till_name"),
            rs.getString("cashier_name"),
            rs.getTimestamp("closed_at") == null ? null : rs.getTimestamp("closed_at").toInstant(),
            rs.getBigDecimal("counted_cash_amount"), rs.getBigDecimal("dropped"));

    private final BankDepositRepository deposits;
    private final CashBankAccountRepository accounts;
    private final CompanyRepository companies;
    private final CashTransferService transfers;
    private final CashBankNumberGenerator numbers;
    private final CompanyCalendar calendar;
    private final ScopeGuard scopeGuard;
    private final BranchReadGuard branchGuard;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public BankDepositServiceImpl(BankDepositRepository deposits, CashBankAccountRepository accounts,
                                  CompanyRepository companies, CashTransferService transfers,
                                  CashBankNumberGenerator numbers, CompanyCalendar calendar,
                                  ScopeGuard scopeGuard, BranchReadGuard branchGuard,
                                  AuditService audit, JdbcTemplate jdbc) {
        this.deposits = deposits;
        this.accounts = accounts;
        this.companies = companies;
        this.transfers = transfers;
        this.numbers = numbers;
        this.calendar = calendar;
        this.scopeGuard = scopeGuard;
        this.branchGuard = branchGuard;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    @Override
    public BankDepositDto record(RecordBankDepositRequest req) {
        CashBankAccount from = accounts.findByUid(req.fromAccountUid())
                .orElseThrow(() -> new NotFoundException("Cash account not found."));
        Long companyId = from.getCompanyId();
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        CashBankAccount bank = accounts.findByCompanyIdAndUid(companyId, req.bankAccountUid())
                .orElseThrow(() -> new NotFoundException("Bank account not found."));
        var company = companies.findScopedById(companyId)
                .orElseThrow(() -> new NotFoundException("Company not found."));
        checkAccounts(from, bank, company.getBaseCurrency());
        if (req.depositDate().isAfter(calendar.today(companyId))) {
            throw new IllegalArgumentException("The deposit date cannot be in the future.");
        }

        // The number's row lock makes deposits of one company wait for each other, so two people
        // cannot record the same slip or the same shift at once.
        String number = numbers.nextBankDeposit(companyId);
        String slip = req.slipNumber().trim();
        if (deposits.existsByCompanyIdAndBankAccountIdAndSlipNumberIgnoreCase(
                companyId, bank.getId(), slip)) {
            throw new ConflictException("A deposit with this slip number is already recorded for "
                    + bank.getName() + ". Check the slip number.");
        }
        List<Long> sessionIds = requireSessions(principal, companyId, req.sessionUids());

        CashTransferDto transfer = transfers.recordTransfer(new RecordTransferRequest(
                company.getUid(), from.getUid(), bank.getUid(), req.amount(), req.depositDate(),
                "Bank deposit " + number + ", slip " + slip));
        BankDeposit deposit = deposits.saveAndFlush(new BankDeposit(companyId,
                branchFor(principal, companyId, from), number, req.depositDate(), slip, from.getId(),
                bank.getId(), req.amount(), company.getBaseCurrency(),
                req.note() == null || req.note().isBlank() ? null : req.note().trim(),
                transfer.id(), principal != null ? principal.userId() : null));
        for (Long sessionId : sessionIds) {
            jdbc.update("INSERT INTO bank_deposit_sessions (bank_deposit_id, pos_session_id)"
                    + " VALUES (?, ?)", deposit.getId(), sessionId);
        }
        audit.record(AuditEvent.of(AuditActions.CASH_DEPOSIT_RECORD, "bank_deposits",
                deposit.getId(), deposit.getUid()).detail(Map.of(
                        "depositNumber", number,
                        "slipNumber", slip,
                        "amount", req.amount().toPlainString(),
                        "transferUid", transfer.uid(),
                        "shifts", String.valueOf(sessionIds.size()))));
        return load(companyId, deposit.getUid(), "");
    }

    @Override
    @Transactional(readOnly = true)
    public Page<BankDepositDto> list(Long companyId, Long branchId, LocalDate from, LocalDate to,
                                     Pageable pageable) {
        StringBuilder where = new StringBuilder(DEPOSITS)
                .append(scope(companyId, branchId).sql("d.branch_id"));
        List<Object> params = new ArrayList<>(List.of(companyId));
        if (from != null) {
            where.append(" AND d.deposit_date >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND d.deposit_date <= ?");
            params.add(to);
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*)" + where, Long.class, params.toArray());
        params.add(pageable.getPageSize());
        params.add(pageable.getOffset());
        List<BankDepositDto> rows = jdbc.query(DEPOSIT_COLUMNS + where
                + " ORDER BY d.deposit_date DESC, d.id DESC LIMIT ? OFFSET ?", DEPOSIT,
                params.toArray());
        return new PageImpl<>(rows, pageable, total == null ? 0 : total);
    }

    @Override
    @Transactional(readOnly = true)
    public BankDepositDto getByUid(String uid) {
        Long companyId = deposits.findCompanyIdByUid(uid)
                .orElseThrow(BankDepositServiceImpl::depositNotFound);
        return load(companyId, uid, scope(companyId, null).sql("d.branch_id"));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DepositSessionDto> openSessions(Long companyId, Long branchId) {
        return jdbc.query(SESSIONS + """
                AND s.status IN ('CLOSED', 'RECONCILED')
                AND NOT EXISTS (SELECT 1 FROM bank_deposit_sessions x WHERE x.pos_session_id = s.id)
                """ + scope(companyId, branchId).sql("s.branch_id")
                + " ORDER BY s.closed_at DESC, s.id DESC LIMIT " + MAX_OPEN_SESSIONS,
                SESSION, companyId);
    }

    // -------------------------------------------------------------------------

    private BranchReadScope scope(Long companyId, Long branchId) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        return branchGuard.readScope(principal, companyId, branchId);
    }

    private BankDepositDto load(Long companyId, String uid, String branchFilter) {
        BankDepositDto deposit = jdbc.query(DEPOSIT_COLUMNS + DEPOSITS + " AND d.uid = ?"
                + branchFilter, DEPOSIT, companyId, uid).stream().findFirst()
                .orElseThrow(BankDepositServiceImpl::depositNotFound);
        return deposit.withSessions(jdbc.query(SESSIONS + """
                AND s.id IN (SELECT x.pos_session_id FROM bank_deposit_sessions x
                             WHERE x.bank_deposit_id = ?)
                ORDER BY s.closed_at, s.id
                """, SESSION, companyId, deposit.id()));
    }

    private static NotFoundException depositNotFound() {
        return new NotFoundException("Bank deposit not found.");
    }

    private static void checkAccounts(CashBankAccount from, CashBankAccount bank, String currency) {
        if (!from.isActive() || from.getAccountType() != CashBankAccountType.CASH) {
            throw new IllegalArgumentException(
                    "Choose an active cash account, such as the safe, to take the money from.");
        }
        if (!bank.isActive() || bank.getAccountType() != CashBankAccountType.BANK) {
            throw new IllegalArgumentException("Choose an active bank account to deposit into.");
        }
        if (!currency.equals(from.getCurrency().value())
                || !currency.equals(bank.getCurrency().value())) {
            throw new IllegalArgumentException("Both accounts must be in " + currency
                    + ". A deposit in another currency cannot be recorded here.");
        }
    }

    /** The shifts named, each closed, in a branch the caller may see and in no other deposit. */
    private List<Long> requireSessions(RequestContext.Principal principal, Long companyId,
                                       List<String> uids) {
        List<Long> ids = new ArrayList<>();
        if (uids == null || uids.isEmpty()) {
            return ids;
        }
        String branches = branchGuard.readScope(principal, companyId, null).sql("s.branch_id");
        for (String uid : uids.stream().distinct().toList()) {
            Map<String, Object> s = jdbc.queryForList("""
                    SELECT s.id, s.session_number, s.status,
                           (SELECT d.deposit_number FROM bank_deposit_sessions x
                            JOIN bank_deposits d ON d.id = x.bank_deposit_id
                            WHERE x.pos_session_id = s.id LIMIT 1) AS deposit_number
                    FROM pos_sessions s
                    WHERE s.company_id = ? AND s.uid = ?""" + branches, companyId, uid)
                    .stream().findFirst()
                    .orElseThrow(() -> new NotFoundException("Shift not found."));
            if ("OPEN".equals(s.get("status"))) {
                throw new ConflictException("Shift " + s.get("session_number")
                        + " is still open. Close it before you deposit its cash.");
            }
            if (s.get("deposit_number") != null) {
                throw new ConflictException("Shift " + s.get("session_number")
                        + " is already in deposit " + s.get("deposit_number") + ".");
            }
            ids.add(((Number) s.get("id")).longValue());
        }
        return ids;
    }

    /** The branch the caller works in; for someone working in another company, the account's own. */
    private Long branchFor(RequestContext.Principal principal, Long companyId, CashBankAccount from) {
        if (principal != null && principal.branchId() != null
                && companyId.equals(principal.companyId())) {
            return principal.branchId();
        }
        if (from.getBranchId() != null) {
            return from.getBranchId();
        }
        throw new ConflictException("Choose a branch to work in, then record the deposit.");
    }
}
