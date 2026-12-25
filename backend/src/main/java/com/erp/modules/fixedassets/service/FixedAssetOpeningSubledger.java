package com.erp.modules.fixedassets.service;

import com.erp.modules.fixedassets.domain.entity.AssetCategory;
import com.erp.modules.fixedassets.repository.AssetCategoryRepository;
import com.erp.modules.fixedassets.repository.FixedAssetRepository;
import com.erp.modules.gl.domain.dto.SubledgerOpening;
import com.erp.modules.gl.service.OpeningSubledgerBalanceProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * G-52: the asset register behind the fixed-asset and accumulated-depreciation accounts, for the
 * opening trial balance tie. Accounts come from the asset categories; totals from the in-service
 * register (cost as a debit, accumulated depreciation as a credit).
 */
@Component
public class FixedAssetOpeningSubledger implements OpeningSubledgerBalanceProvider {

    private final FixedAssetRepository assets;
    private final AssetCategoryRepository categories;

    public FixedAssetOpeningSubledger(FixedAssetRepository assets, AssetCategoryRepository categories) {
        this.assets = assets;
        this.categories = categories;
    }

    @Override
    public List<SubledgerOpening> openings(Long companyId) {
        List<AssetCategory> cats = categories.findByCompanyId(companyId);
        Set<Long> costAccounts = cats.stream().map(AssetCategory::getAssetAccountId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> accumAccounts = cats.stream().map(AssetCategory::getAccumDepAccountId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<SubledgerOpening> out = new ArrayList<>();
        if (!costAccounts.isEmpty()) {
            out.add(new SubledgerOpening("Fixed asset register (cost)", costAccounts,
                    assets.sumCarryingCostInService(companyId)));
        }
        if (!accumAccounts.isEmpty()) {
            out.add(new SubledgerOpening("Fixed asset register (accumulated depreciation)", accumAccounts,
                    assets.sumAccumulatedDepreciationInService(companyId).negate()));
        }
        return out;
    }
}
