package com.erp.modules.ar.service;

import com.erp.modules.ar.domain.dto.ArReconciliationDto;
import com.erp.modules.gl.domain.dto.GlConfigDto;
import com.erp.modules.gl.domain.dto.TrialBalanceDto;
import com.erp.modules.gl.domain.dto.TrialBalanceRowDto;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.gl.service.TrialBalanceQuery;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sub-ledger total vs GL 1200 reconciliation (ADR-0014 D-8, FR-AR-18, ADR-0040 D-6).
 *
 * <p>The control account is the one mapped to {@link GlConfigKey#ACCOUNTS_RECEIVABLE} under
 * General Ledger, Posting Accounts — the same account every AR posting debits or credits. "1200"
 * (the seeded default) is used only when the company has no mapping at all (INT-G18): a company
 * that re-mapped its AR control account used to be compared against the wrong account.
 *
 * <p>subLedgerTotal = Σ outstanding (OPEN/PARTIAL)
 *                   − Σ unallocated receipts
 *                   − Σ unapplied credit notes   ← D-6 addition
 *
 * <p>Proof: raise posts CR AR for full CN base; apply posts nothing → at every committed state
 * the GL 1200 balance = Σ invoice postings − Σ receipt cash CR − Σ CN raise CR.
 * The sub-ledger must mirror this: outstanding − unallocated_receipts − unapplied_CNs.
 *
 * <p>Owner ruling 2026-10-02: compared in BASE currency using stored base amounts for reliable
 * rows (see {@link ArFxSplitQuery}); V62-filled foreign rows are excluded and listed per currency
 * in {@code unconverted}.
 */
@Component
@Transactional(readOnly = true)
public class ArReconciliationQuery {

    /** The seeded default AR control code — used only when the company has no mapping. */
    static final String DEFAULT_AR_CONTROL_CODE = "1200";

    private final ArFxSplitQuery fxSplit;
    private final CompanyRepository companies;
    private final TrialBalanceQuery trialBalance;
    private final ScopeGuard scopeGuard;
    private final GlConfigService glConfigs;

    public ArReconciliationQuery(ArFxSplitQuery fxSplit,
                                  CompanyRepository companies,
                                  TrialBalanceQuery trialBalance,
                                  ScopeGuard scopeGuard,
                                  GlConfigService glConfigs) {
        this.fxSplit        = fxSplit;
        this.companies      = companies;
        this.trialBalance   = trialBalance;
        this.scopeGuard     = scopeGuard;
        this.glConfigs      = glConfigs;
    }

    public ArReconciliationDto reconcile(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        String currency = companies.findById(companyId)
                .map(c -> c.getBaseCurrency())
                .orElseThrow(() -> new NotFoundException("Company not found."));

        // outstanding − unallocated receipts − unapplied CNs (ADR-0040 D-6: raise posts CR AR
        // full; apply posts nothing) — in BASE currency over reliable rows only. Foreign rows
        // still carrying the V62 fill (fx_rate = 1) have no trustworthy base value: they are
        // excluded from the comparison and reported per currency (owner ruling 2026-10-02).
        ArFxSplitQuery.Split split = fxSplit.split(companyId, null);
        BigDecimal subLedger   = split.baseTotal();

        // AR control balance from the trial balance (net = debit - credit for an asset account)
        TrialBalanceDto tb = trialBalance.compute(companyId);
        BigDecimal glControl = controlNet(tb, mappedControlAccountId(companyId));

        BigDecimal difference = subLedger.subtract(glControl);

        return new ArReconciliationDto(companyId, subLedger, glControl, difference, currency,
                split.unconverted());
    }

    /** The account mapped to ACCOUNTS_RECEIVABLE for the company; null when none is mapped. */
    private Long mappedControlAccountId(Long companyId) {
        return glConfigs.list(companyId).stream()
                .filter(c -> c.configKey() == GlConfigKey.ACCOUNTS_RECEIVABLE)
                .map(GlConfigDto::accountId)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    /**
     * Net (debit − credit) of the control account's trial-balance row: the mapped account when
     * there is one, else the seeded default code. Zero when the account has no postings.
     */
    static BigDecimal controlNet(TrialBalanceDto tb, Long mappedAccountId) {
        return tb.rows().stream()
                .filter(r -> mappedAccountId != null
                        ? mappedAccountId.equals(r.accountId())
                        : DEFAULT_AR_CONTROL_CODE.equals(r.accountCode()))
                .map(TrialBalanceRowDto::net)
                .findFirst()
                .orElse(BigDecimal.ZERO);
    }
}
