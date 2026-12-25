package com.erp.modules.fixedassets.domain.dto;

import com.erp.modules.fixedassets.domain.enums.DepreciationMethod;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * G-52 / F-26: take on an asset that was already owned and depreciated before go-live.
 *
 * @param remainingLifePeriods  months of life left at go-live (0 = fully depreciated, still in use)
 * @param accumulatedDepreciation depreciation charged before go-live (0 when none)
 * @param depreciationStartDate the first period depreciation continues in (after go-live)
 */
public record TakeOnAssetRequest(
        Long companyId,
        Long branchId,
        Long categoryId,
        String name,
        BigDecimal cost,
        BigDecimal accumulatedDepreciation,
        BigDecimal salvageValue,
        DepreciationMethod depreciationMethod,
        int remainingLifePeriods,
        BigDecimal reducingRate,
        LocalDate acquisitionDate,
        LocalDate depreciationStartDate,
        String location,
        String assetTag
) {}
