package com.erp.modules.fixedassets.service;

import com.erp.modules.fixedassets.domain.dto.FixedAssetReconciliationDto;
import com.erp.modules.fixedassets.domain.entity.AssetCategory;
import com.erp.modules.fixedassets.repository.AssetCategoryRepository;
import com.erp.modules.fixedassets.repository.FixedAssetRepository;
import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.repository.GlConfigRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * FA-to-GL reconciliation (ADR-0030 D-9, BR-FA-08).
 * Compares the register sums (Σ carrying_cost / Σ accumulated_depreciation WHERE IN_SERVICE)
 * to the GL account balances for FIXED_ASSETS and ACCUMULATED_DEPRECIATION.
 */
@Component
public class FixedAssetReconQuery {

    private final FixedAssetRepository    assets;
    private final AssetCategoryRepository categories;
    private final GlConfigRepository      glConfigs;
    private final JournalLineRepository   journalLines;
    private final ScopeGuard              scopeGuard;

    public FixedAssetReconQuery(FixedAssetRepository assets,
                                 AssetCategoryRepository categories,
                                 GlConfigRepository glConfigs,
                                 JournalLineRepository journalLines,
                                 ScopeGuard scopeGuard) {
        this.assets       = assets;
        this.categories   = categories;
        this.glConfigs    = glConfigs;
        this.journalLines = journalLines;
        this.scopeGuard   = scopeGuard;
    }

    @Transactional(readOnly = true)
    public FixedAssetReconciliationDto reconcile(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        BigDecimal registerCost = assets.sumCarryingCostInService(companyId);
        BigDecimal registerAccum = assets.sumAccumulatedDepreciationInService(companyId);

        // Postings go to each CATEGORY's own accounts, so reconcile against all of them (every
        // category, whatever its status - an inactive category may still hold a balance). The
        // company-level mapping is only the fallback for a company with no categories.
        List<AssetCategory> cats = categories.findByCompanyId(companyId);
        Set<Long> assetAccountIds = new LinkedHashSet<>();
        Set<Long> accumDepAccountIds = new LinkedHashSet<>();
        for (AssetCategory c : cats) {
            assetAccountIds.add(c.getAssetAccountId());
            accumDepAccountIds.add(c.getAccumDepAccountId());
        }
        if (cats.isEmpty()) {
            assetAccountIds.add(resolveAccountId(companyId, GlConfigKey.FIXED_ASSETS));
            accumDepAccountIds.add(resolveAccountId(companyId, GlConfigKey.ACCUMULATED_DEPRECIATION));
        }

        // Asset accounts are debit-normal: SUM(debit) - SUM(credit)
        BigDecimal glCostBalance = sumBalances(companyId, assetAccountIds);

        // Accumulated depreciation is a credit-normal contra-asset; negate for positive presentation
        BigDecimal glAccumBalance = sumBalances(companyId, accumDepAccountIds).negate();

        boolean costTies     = registerCost.compareTo(glCostBalance) == 0;
        boolean accumDepTies = registerAccum.compareTo(glAccumBalance) == 0;

        return new FixedAssetReconciliationDto(
                registerCost,
                glCostBalance,
                costTies,
                registerAccum,
                glAccumBalance,
                accumDepTies);
    }

    private BigDecimal sumBalances(Long companyId, Set<Long> accountIds) {
        BigDecimal total = BigDecimal.ZERO;
        for (Long id : accountIds) {
            BigDecimal b = journalLines.accountBalance(companyId, id);
            if (b != null) {
                total = total.add(b);
            }
        }
        return total;
    }

    private Long resolveAccountId(Long companyId, GlConfigKey key) {
        return glConfigs.findByCompanyIdAndConfigKey(companyId, key)
                .map(c -> c.getAccountId())
                .orElseThrow(() -> new NotFoundException(
                        "General ledger account mapping is not configured."));
    }
}
