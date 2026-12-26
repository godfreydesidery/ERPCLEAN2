package com.erp.modules.sales.service;

import com.erp.modules.cashbank.domain.dto.CashAccountGlResolutionDto;
import com.erp.modules.cashbank.domain.entity.CashBankAccount;
import com.erp.modules.cashbank.repository.CashBankAccountRepository;
import com.erp.modules.cashbank.service.CashBankAccountResolver;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.repository.GlConfigRepository;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.sales.domain.dto.PosTenderAccountDto;
import com.erp.modules.sales.domain.dto.SetPosTenderAccountRequest;
import com.erp.modules.sales.domain.entity.PosTenderAccount;
import com.erp.modules.sales.domain.entity.PosTill;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.PosTenderAccountRepository;
import com.erp.modules.sales.repository.PosTillRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PosTenderAccountServiceImpl implements PosTenderAccountService {

    /** CASH stays with the drawer, COMPLIMENTARY has its own expense account. */
    private static final Set<TenderType> MAPPABLE =
            EnumSet.of(TenderType.CARD, TenderType.MOBILE_MONEY, TenderType.CHEQUE);

    private final PosTenderAccountRepository settings;
    private final CashBankAccountRepository cashAccounts;
    private final CashBankAccountResolver accountResolver;
    private final GlConfigRepository glConfigs;
    private final CompanyRepository companies;
    private final BranchRepository branches;
    private final PosTillRepository tills;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;

    public PosTenderAccountServiceImpl(PosTenderAccountRepository settings,
                                       CashBankAccountRepository cashAccounts,
                                       CashBankAccountResolver accountResolver,
                                       GlConfigRepository glConfigs,
                                       CompanyRepository companies, BranchRepository branches,
                                       PosTillRepository tills, ScopeGuard scopeGuard,
                                       AuditService audit) {
        this.settings = settings;
        this.cashAccounts = cashAccounts;
        this.accountResolver = accountResolver;
        this.glConfigs = glConfigs;
        this.companies = companies;
        this.branches = branches;
        this.tills = tills;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PosTenderAccountDto> list(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        List<PosTenderAccount> rows = settings.findByCompanyId(companyId);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, CashBankAccount> accountById = cashAccounts.findByCompanyId(companyId).stream()
                .collect(Collectors.toMap(CashBankAccount::getId, Function.identity()));
        Map<Long, PosTill> tillById = tills.findByCompanyIdAndIdIn(companyId, rows.stream()
                        .map(PosTenderAccount::getPosTillId).filter(Objects::nonNull).toList())
                .stream().collect(Collectors.toMap(PosTill::getId, Function.identity()));
        Map<Long, Branch> branchById = branches.findByCompanyIdOrderByName(companyId).stream()
                .collect(Collectors.toMap(Branch::getId, Function.identity()));
        return rows.stream()
                .sorted(Comparator.comparing(PosTenderAccount::getTenderType)
                        .thenComparing(PosTenderAccount::specificity)
                        .thenComparing(PosTenderAccount::getId))
                .map(r -> toDto(r, branchById.get(r.getBranchId()), tillById.get(r.getPosTillId()),
                        accountById.get(r.getCashBankAccountId())))
                .toList();
    }

    @Override
    public PosTenderAccountDto set(SetPosTenderAccountRequest req) {
        var company = companies.findByUid(req.companyUid())
                .orElseThrow(() -> new NotFoundException("Company not found."));
        Long companyId = company.getId();
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        if (!MAPPABLE.contains(req.tenderType())) {
            throw new IllegalArgumentException(
                    "Only card, mobile money and cheque payments can have their own account.");
        }

        PosTill till = null;
        Branch branch = null;
        if (hasText(req.tillUid())) {
            till = tills.findByUid(req.tillUid())
                    .filter(t -> companyId.equals(t.getCompanyId()))
                    .orElseThrow(() -> new NotFoundException("Till not found."));
        }
        if (till != null || hasText(req.branchUid())) {
            Long tillBranchId = till == null ? null : till.getBranchId();
            branch = branches.findByCompanyIdOrderByName(companyId).stream()
                    .filter(b -> tillBranchId != null ? b.getId().equals(tillBranchId)
                            : b.getUid().equals(req.branchUid()))
                    .findFirst()
                    .orElseThrow(() -> new NotFoundException("Branch not found."));
        }
        CashBankAccount account = cashAccounts
                .findByCompanyIdAndUid(companyId, req.cashBankAccountUid())
                .orElseThrow(() -> new NotFoundException("Cash/bank account not found."));
        requireUsable(companyId, company.getBaseCurrency(), account);

        Long branchId = branch == null ? null : branch.getId();
        Long tillId = till == null ? null : till.getId();
        PosTenderAccount row = settings.findByCompanyIdAndTenderType(companyId, req.tenderType())
                .stream()
                .filter(r -> Objects.equals(r.getBranchId(), branchId)
                        && Objects.equals(r.getPosTillId(), tillId))
                .findFirst().orElse(null);
        Long before = row == null ? null : row.getCashBankAccountId();
        if (row == null) {
            row = new PosTenderAccount(companyId, branchId, tillId, req.tenderType(),
                    account.getId(), actorId());
        } else {
            row.changeAccount(account.getId(), actorId());
        }
        row = settings.save(row);

        Map<String, Object> detail = describe(row);
        detail.put("accountUid", account.getUid());
        if (before != null) {
            detail.put("previousAccountId", String.valueOf(before));
        }
        audit.record(AuditEvent.of(AuditActions.POS_TENDER_ACCOUNT_SET, "pos_tender_accounts",
                row.getId(), row.getUid()).detail(detail));
        return toDto(row, branch, till, account);
    }

    @Override
    public void clear(String uid) {
        PosTenderAccount row = settings.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("Setting not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), row.getCompanyId());
        settings.delete(row);
        Map<String, Object> detail = describe(row);
        detail.put("previousAccountId", String.valueOf(row.getCashBankAccountId()));
        audit.record(AuditEvent.of(AuditActions.POS_TENDER_ACCOUNT_CLEAR, "pos_tender_accounts",
                row.getId(), row.getUid()).detail(detail));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> accountFor(Long companyId, Long branchId, Long tillId, TenderType tender,
                                     Long namedByTill) {
        // First, so that cash can never leave the drawer's account, whatever a client sends.
        if (tender == null || !MAPPABLE.contains(tender)) {
            return Optional.empty();
        }
        if (namedByTill != null) {
            Optional<Long> named = cashAccounts.findByCompanyIdAndId(companyId, namedByTill)
                    .filter(CashBankAccount::isActive).map(CashBankAccount::getId);
            if (named.isPresent()) {
                return named;
            }
        }
        return settings.findByCompanyIdAndTenderType(companyId, tender).stream()
                .filter(r -> r.covers(branchId, tillId))
                .max(Comparator.comparingInt(PosTenderAccount::specificity))
                .map(PosTenderAccount::getCashBankAccountId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> receiptAccountUidFor(Long companyId, Long branchId, Long tillId,
                                                 TenderType tender) {
        return accountFor(companyId, branchId, tillId, tender, null)
                .flatMap(id -> cashAccounts.findByCompanyIdAndId(companyId, id))
                .filter(CashBankAccount::isActive)
                .flatMap(a -> accountResolver.findSaleTenderGlAccount(companyId, a.getId()))
                .map(CashAccountGlResolutionDto::cashBankAccountUid);
    }

    // -------------------------------------------------------------------------

    private void requireUsable(Long companyId, String baseCurrency, CashBankAccount account) {
        if (!account.isActive()) {
            throw new IllegalArgumentException(
                    "This account is inactive. Activate it first, or choose another.");
        }
        if (account.getCurrency() == null || !account.getCurrency().value().equals(baseCurrency)) {
            throw new IllegalArgumentException(
                    "Choose an account in the company's own currency (" + baseCurrency + ").");
        }
        if (accountResolver.findSaleTenderGlAccount(companyId, account.getId()).isEmpty()) {
            throw new IllegalArgumentException("This account's ledger account is switched off."
                    + " Switch it on first, or choose another.");
        }
        boolean isDrawerCash = glConfigs.findByCompanyIdAndConfigKey(companyId, GlConfigKey.CASH)
                .map(c -> account.getGlAccountId().equals(c.getAccountId())).orElse(false);
        if (isDrawerCash) {
            throw new IllegalArgumentException("This is the account cash sales already go to."
                    + " Choose the bank or mobile money account instead.");
        }
    }

    private static Map<String, Object> describe(PosTenderAccount row) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("tenderType", row.getTenderType().name());
        detail.put("branchId", row.getBranchId() == null ? "all" : String.valueOf(row.getBranchId()));
        detail.put("tillId", row.getPosTillId() == null ? "all" : String.valueOf(row.getPosTillId()));
        return detail;
    }

    private PosTenderAccountDto toDto(PosTenderAccount r, Branch branch, PosTill till,
                                             CashBankAccount account) {
        return new PosTenderAccountDto(r.getUid(), r.getTenderType(),
                branch == null ? null : branch.getUid(), branch == null ? null : branch.getName(),
                till == null ? null : till.getUid(), till == null ? null : till.getName(),
                account == null ? null : account.getUid(),
                account == null ? null : account.getCode(),
                account == null ? null : account.getName(),
                accountResolver.findSaleTenderGlAccount(r.getCompanyId(), r.getCashBankAccountId())
                        .isEmpty());
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }
}
