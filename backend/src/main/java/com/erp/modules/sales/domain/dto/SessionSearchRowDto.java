package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.PosSessionStatus;
import java.math.BigDecimal;

/**
 * One session in the Session Report search. {@code salesAmount} is the Z-read total (paid sales
 * less item returns in the session); {@code salesCount} the number of paid sales.
 * {@code salesAmount} is null for an unsettled shift when the reader counts blind (#563 P7).
 */
public record SessionSearchRowDto(
        String uid,
        String sessionNumber,
        PosSessionStatus status,
        String branchName,
        String tillName,
        String cashierName,
        String openedAt,
        String closedAt,
        BigDecimal salesAmount,
        long salesCount
) {}
