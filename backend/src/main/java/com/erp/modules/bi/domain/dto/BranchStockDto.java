package com.erp.modules.bi.domain.dto;

import java.math.BigDecimal;

/**
 * Stock in the branches a branch-limited caller works in, from the Stock Value report. There is no
 * GL tie here: the stock account is kept for the whole company, not per branch.
 *
 * @param saleValue     null when nothing in stock has a selling price
 * @param unvaluedItems items in stock with no cost, left out of {@code costValue}
 * @param unpricedItems items in stock with no selling price, left out of {@code saleValue}
 */
public record BranchStockDto(BigDecimal costValue, BigDecimal saleValue,
                             int unvaluedItems, int unpricedItems) {}
