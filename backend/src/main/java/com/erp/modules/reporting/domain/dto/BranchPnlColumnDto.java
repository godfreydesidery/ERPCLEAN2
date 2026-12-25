package com.erp.modules.reporting.domain.dto;

import java.math.BigDecimal;

/**
 * One column of the branch P&amp;L comparison (G-60): a branch, the company-level entries that
 * carry no branch, or the total.
 *
 * <p>Every figure is read from the general ledger's branch dimension ({@code journal_lines.branch_id})
 * exactly as posted. Nothing is allocated: an expense shows under a branch only when it was posted
 * with that branch.
 *
 * @param branchUid         the branch, or null for the company-level column and the total
 * @param branchCode        the branch code, or null
 * @param branchName        what the column is headed: the branch name, "Company-level (no branch)"
 *                          or "Total"
 * @param unallocated       true for the company-level column (postings with no branch)
 * @param grossMarginPct    gross profit ÷ revenue × 100, or null when there is no revenue
 * @param revenueSharePct   this column's revenue ÷ the total revenue × 100, or null when the total
 *                          revenue is zero
 */
public record BranchPnlColumnDto(
        String     branchUid,
        String     branchCode,
        String     branchName,
        boolean    unallocated,
        BigDecimal revenue,
        BigDecimal costOfSales,
        BigDecimal grossProfit,
        BigDecimal grossMarginPct,
        BigDecimal operatingExpenses,
        BigDecimal netProfit,
        BigDecimal revenueSharePct
) {}
