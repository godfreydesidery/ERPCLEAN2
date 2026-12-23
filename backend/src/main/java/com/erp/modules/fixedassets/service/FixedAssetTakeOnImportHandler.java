package com.erp.modules.fixedassets.service;

import com.erp.modules.fixedassets.domain.dto.FixedAssetDto;
import com.erp.modules.fixedassets.domain.dto.TakeOnAssetRequest;
import com.erp.modules.fixedassets.domain.entity.AssetCategory;
import com.erp.modules.fixedassets.domain.enums.DepreciationMethod;
import com.erp.modules.fixedassets.repository.AssetCategoryRepository;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.platform.bulk.BulkImportHandler;
import com.erp.platform.bulk.ColumnSpec;
import com.erp.platform.bulk.ImportContext;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportOption;
import com.erp.platform.bulk.ImportParsers;
import com.erp.platform.bulk.ImportRow;
import com.erp.platform.bulk.RowOutcome;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fixed-asset take-on import (G-52 / F-26): the asset register at go-live, one row per asset with
 * its cost, the depreciation already charged and the months of life left. Each asset goes straight
 * into service with its accumulated depreciation, and depreciation continues from the first month
 * after go-live on the remaining amount over the remaining life.
 *
 * <p><b>No journal.</b> The cost and accumulated depreciation reach the GL through the opening trial
 * balance (its asset and accumulated-depreciation lines), never through a capitalisation posting —
 * which would book them a second time and leave Fixed Asset Clearing to journal by hand. The
 * opening trial balance checks those accounts against this register.
 *
 * <p>All or nothing per file.
 */
@Component
@Transactional
public class FixedAssetTakeOnImportHandler implements BulkImportHandler {

    static final String COL_NAME = "Asset Name";
    static final String COL_CATEGORY = "Category Code";
    static final String COL_COST = "Cost";
    static final String COL_ACCUM = "Accumulated Depreciation";
    static final String COL_ACQUIRED = "Acquisition Date";
    static final String COL_REMAINING = "Remaining Life (months)";
    static final String COL_SALVAGE = "Salvage Value";
    static final String COL_METHOD = "Method";
    static final String COL_RATE = "Reducing Rate %";
    static final String COL_BRANCH = "Branch Code";
    static final String COL_LOCATION = "Location";
    static final String COL_TAG = "Asset Tag";

    static final String OPT_GO_LIVE = "goLiveDate";

    private final FixedAssetService assets;
    private final AssetCategoryRepository categories;
    private final BranchRepository branches;

    public FixedAssetTakeOnImportHandler(FixedAssetService assets, AssetCategoryRepository categories,
                                         BranchRepository branches) {
        this.assets = assets;
        this.categories = categories;
        this.branches = branches;
    }

    @Override
    public String key() {
        return "fixed-asset-take-on";
    }

    @Override
    public String displayName() {
        return "Fixed assets take-on (go-live)";
    }

    @Override
    public String permissionCode() {
        return "FA.REGISTER.MANAGE";
    }

    @Override
    public boolean atomic() {
        return true;
    }

    @Override
    public String guidance() {
        return "One row per asset you already own. Assets go straight into service with the "
                + "depreciation already charged, and depreciation continues from the month after "
                + "go-live. Nothing is posted to the GL here: put the asset cost and accumulated "
                + "depreciation in the opening trial balance, which checks them against this list.";
    }

    @Override
    public List<ImportOption> options(Long companyId) {
        return List.of(ImportOption.date(OPT_GO_LIVE, "Go-live date", true,
                "Depreciation continues from the first day of the following month."));
    }

    @Override
    public List<ColumnSpec> columns(Long companyId) {
        List<String> methods = Arrays.stream(DepreciationMethod.values()).map(Enum::name).toList();
        return List.of(
                ColumnSpec.of(COL_NAME, true, "Asset name."),
                ColumnSpec.of(COL_CATEGORY, true, "Existing asset category code."),
                ColumnSpec.number(COL_COST, true, "Original cost."),
                ColumnSpec.number(COL_ACCUM, false, "Depreciation charged up to go-live. Blank = 0."),
                ColumnSpec.of(COL_ACQUIRED, true, "Date bought, e.g. 2022-03-15 or 15/03/2022."),
                ColumnSpec.number(COL_REMAINING, true,
                        "Months of useful life left at go-live. 0 only when fully depreciated."),
                ColumnSpec.number(COL_SALVAGE, false, "Value at the end of its life. Blank = 0."),
                ColumnSpec.choice(COL_METHOD, false, "Blank = the category's method.", methods),
                ColumnSpec.number(COL_RATE, false, "Yearly rate for reducing balance. Blank = the category's rate."),
                ColumnSpec.of(COL_BRANCH, false, "Branch code. Blank = your active branch."),
                ColumnSpec.of(COL_LOCATION, false, "Where it is kept."),
                ColumnSpec.of(COL_TAG, false, "Asset tag or label number."));
    }

    @Override
    public RowOutcome process(Long companyId, ImportRow row, ImportMode mode, ImportContext ctx) {
        LocalDate goLive = ImportParsers.parseDateText(ctx.param(OPT_GO_LIVE), "The go-live date");
        if (goLive == null) {
            throw new IllegalArgumentException("Enter the go-live date.");
        }
        String name = ImportParsers.requireText(row, COL_NAME).trim();
        String categoryCode = ImportParsers.requireText(row, COL_CATEGORY).trim();
        AssetCategory category = categories.findByCompanyIdAndCode(companyId, categoryCode)
                .filter(c -> c.getStatus() == MasterStatus.ACTIVE)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Asset category '" + categoryCode + "' was not found or is not active."));
        BigDecimal cost = ImportParsers.parseDecimal(row, COL_COST);
        if (cost == null) {
            throw new IllegalArgumentException("'" + COL_COST + "' is required.");
        }
        BigDecimal accum = ImportParsers.parseDecimal(row, COL_ACCUM);
        BigDecimal salvage = ImportParsers.parseDecimal(row, COL_SALVAGE);
        LocalDate acquired = ImportParsers.parseDate(row, COL_ACQUIRED);
        if (acquired == null) {
            throw new IllegalArgumentException("'" + COL_ACQUIRED + "' is required.");
        }
        if (acquired.isAfter(goLive)) {
            throw new IllegalArgumentException("Bought after the go-live date — register it as a new asset instead.");
        }
        Integer remaining = ImportParsers.parseInt(row, COL_REMAINING);
        if (remaining == null) {
            throw new IllegalArgumentException("'" + COL_REMAINING + "' is required.");
        }
        DepreciationMethod method = ImportParsers.parseEnum(DepreciationMethod.class, row, COL_METHOD,
                category.getDefaultMethod());
        BigDecimal rate = ImportParsers.parseDecimal(row, COL_RATE);
        if (rate == null && method == DepreciationMethod.REDUCING_BALANCE) {
            rate = category.getDefaultReducingRate();
        }
        Long branchId = resolveBranch(companyId, row.get(COL_BRANCH).trim());

        FixedAssetDto asset = assets.takeOn(new TakeOnAssetRequest(companyId, branchId, category.getId(),
                name, cost, accum, salvage, method, remaining, rate, acquired,
                goLive.plusMonths(1).withDayOfMonth(1), blankToNull(row.get(COL_LOCATION)),
                blankToNull(row.get(COL_TAG))));
        return RowOutcome.create(row.rowNumber(), asset.assetNumber()).withMessage(name
                + (remaining > 0 ? " — depreciates over " + remaining + " more months." : " — fully depreciated."));
    }

    private Long resolveBranch(Long companyId, String code) {
        if (code.isEmpty()) {
            RequestContext.Principal p = RequestContext.get();
            if (p == null || p.branchId() == null) {
                throw new IllegalArgumentException("Enter a branch code, or switch to a branch first.");
            }
            return p.branchId();
        }
        return branches.findByCompanyIdOrderByName(companyId).stream()
                .filter(b -> b.getCode() != null && b.getCode().equalsIgnoreCase(code))
                .map(Branch::getId)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Branch '" + code.toUpperCase(Locale.ROOT) + "' is not a branch of this company."));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
