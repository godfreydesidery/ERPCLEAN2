package com.erp.modules.reporting.domain.dto;

import java.util.List;

/**
 * Branch P&amp;L side by side for one period (G-60, PG-12): revenue, cost of sales, gross margin,
 * operating expenses and net profit per branch, plus a company-level column for postings that
 * carry no branch, and the total.
 *
 * <p>For a caller who sees the whole company, the columns plus the company-level column add up to
 * the company Income Statement for the same period. A branch-limited caller sees only their own
 * branches and no company-level column (owner ruling 2026-10-10); their total is the sum of those
 * branches.
 *
 * @param columns ranked by revenue, highest first; the company-level column, when present, last
 * @param total   the sum of {@code columns}
 * @param notes   how to read the figures (what "no branch" means, that nothing is allocated)
 */
public record BranchComparisonDto(
        StatementHeaderDto       header,
        List<BranchPnlColumnDto> columns,
        BranchPnlColumnDto       total,
        List<String>             notes
) {}
