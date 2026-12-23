package com.erp.modules.reporting.service;

import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.enums.AccountType;
import com.erp.modules.reporting.domain.dto.BranchComparisonDto;
import com.erp.modules.reporting.domain.dto.BranchPnlColumnDto;
import com.erp.modules.reporting.domain.dto.StatementHeaderDto;
import com.erp.modules.reporting.domain.enums.StatementSection;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds the branch P&amp;L comparison (G-60, PG-12) from ONE grouped read of the general ledger
 * by branch and account.
 *
 * <p>The sections follow the Income Statement exactly — the same {@link StatementClassifier} band
 * splits cost of sales from operating expenses, and year-end close journals are left out — so each
 * branch column equals that branch's own Income Statement, and (for a whole-company caller) the
 * branch columns plus the company-level column equal the company Income Statement.
 *
 * <p>Nothing is allocated. A line counts under the branch stamped on it; a line with no branch counts
 * under "Company-level (no branch)". Inventing an allocation key (by revenue, by headcount) would
 * produce a number no ledger line supports.
 *
 * <p>{@code assertCanActIn} and the branch scope are the orchestrating service's job.
 */
@Component
@Transactional(readOnly = true)
public class BranchComparisonBuilder {

    /** Heading of the column for postings that carry no branch. */
    public static final String COMPANY_LEVEL_COLUMN = "Company-level (no branch)";
    public static final String TOTAL_COLUMN         = "Total";

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    static final List<String> NOTES = List.of(
            "Each branch shows only the journals posted at that branch. Nothing is shared out: rent, "
                    + "salaries and other costs posted without a branch appear under Company-level.",
            "Branch columns plus the Company-level column add up to the company Income Statement "
                    + "for the same period.",
            "Stock transfers between branches move quantities but no ledger value, so a branch that "
                    + "sells transferred stock carries its cost of sales.");

    private final AccountMovementQuery movementQuery;
    private final StatementClassifier  classifier;
    private final JdbcTemplate         jdbc;

    public BranchComparisonBuilder(AccountMovementQuery movementQuery,
                                   StatementClassifier classifier,
                                   JdbcTemplate jdbc) {
        this.movementQuery = movementQuery;
        this.classifier    = classifier;
        this.jdbc          = jdbc;
    }

    /**
     * @param scope company-wide (every branch + the company-level column), a branch-limited
     *              caller's own branches, or one branch. Never the company-level slice alone.
     */
    public BranchComparisonDto build(Long companyId, String companyName, String currency,
                                     StatementScope scope, LocalDate from, LocalDate to) {
        Map<Long, ChartOfAccount> accounts = movementQuery.accountMapForCompany(companyId);
        List<Object[]> rows = movementQuery.periodMovementByBranchAndAccount(
                companyId, scope, from, to, true);

        // branchId (null = no branch) → [revenue, cogs, opex]
        Map<Long, BigDecimal[]> byBranch = new LinkedHashMap<>();
        BigDecimal[] unallocated = zero3();
        for (Object[] r : rows) {
            Long branchId = (Long) r[0];
            ChartOfAccount acct = accounts.get((Long) r[1]);
            if (acct == null) {
                continue;
            }
            BigDecimal debit  = (BigDecimal) r[2];
            BigDecimal credit = (BigDecimal) r[3];
            BigDecimal[] target = branchId == null
                    ? unallocated
                    : byBranch.computeIfAbsent(branchId, k -> zero3());
            accumulate(target, acct, debit, credit);
        }

        List<BranchRow> branches = branchesInScope(companyId, scope, byBranch);
        List<BranchPnlColumnDto> columns = new ArrayList<>();
        BigDecimal[] total = zero3();
        for (BranchRow b : branches) {
            BigDecimal[] f = byBranch.getOrDefault(b.id(), zero3());
            add(total, f);
            columns.add(column(b.uid(), b.code(), b.name(), false, f));
        }
        boolean showCompanyLevel = scope.isCompanyWide();
        if (showCompanyLevel) {
            add(total, unallocated);
        }

        BigDecimal totalRevenue = total[0];
        List<BranchPnlColumnDto> withShare = new ArrayList<>(columns.stream()
                .map(c -> withShare(c, totalRevenue))
                .sorted(Comparator.comparing(BranchPnlColumnDto::revenue).reversed()
                        .thenComparing(BranchPnlColumnDto::branchName))
                .toList());
        if (showCompanyLevel) {
            withShare.add(withShare(column(null, null, COMPANY_LEVEL_COLUMN, true, unallocated),
                    totalRevenue));
        }
        BranchPnlColumnDto totalColumn = withShare(column(null, null, TOTAL_COLUMN, false, total),
                totalRevenue);

        StatementHeaderDto header = new StatementHeaderDto(
                companyId, companyName, currency,
                from + " – " + to, null,
                from, to, null,
                Instant.now(), scope.branchUid(), scope.label());
        return new BranchComparisonDto(header, List.copyOf(withShare), totalColumn, NOTES);
    }

    // -------------------------------------------------------------------------

    /** Adds one account's movement to [revenue, cogs, opex] in the Income Statement's sign. */
    private void accumulate(BigDecimal[] target, ChartOfAccount acct,
                            BigDecimal debit, BigDecimal credit) {
        if (acct.getAccountType() == AccountType.INCOME) {
            target[0] = target[0].add(credit.subtract(debit));
        } else if (acct.getAccountType() == AccountType.EXPENSE) {
            BigDecimal net = debit.subtract(credit);
            if (classifier.classify(acct.getAccountType(), acct.getAccountCode())
                    == StatementSection.COST_OF_SALES) {
                target[1] = target[1].add(net);
            } else {
                target[2] = target[2].add(net);
            }
        }
    }

    private static BranchPnlColumnDto column(String uid, String code, String name,
                                             boolean unallocated, BigDecimal[] f) {
        BigDecimal revenue = f[0];
        BigDecimal gross   = f[0].subtract(f[1]);
        BigDecimal net     = gross.subtract(f[2]);
        return new BranchPnlColumnDto(uid, code, name, unallocated,
                revenue, f[1], gross, pct(gross, revenue), f[2], net, null);
    }

    private static BranchPnlColumnDto withShare(BranchPnlColumnDto c, BigDecimal totalRevenue) {
        return new BranchPnlColumnDto(c.branchUid(), c.branchCode(), c.branchName(),
                c.unallocated(), c.revenue(), c.costOfSales(), c.grossProfit(),
                c.grossMarginPct(), c.operatingExpenses(), c.netProfit(),
                pct(c.revenue(), totalRevenue));
    }

    /** part ÷ whole × 100 to two places; null when the whole is zero (never a fake 0 %). */
    static BigDecimal pct(BigDecimal part, BigDecimal whole) {
        if (whole == null || whole.signum() == 0) {
            return null;
        }
        return part.multiply(HUNDRED).divide(whole, 2, RoundingMode.HALF_UP);
    }

    /**
     * The branch columns: every ACTIVE branch inside the scope, plus any other branch of the
     * company that has postings in the period (an inactive branch's history still counts). Read
     * with scalar SQL to stay inside the module boundary; scoped to the company always.
     */
    private List<BranchRow> branchesInScope(Long companyId, StatementScope scope,
                                            Map<Long, BigDecimal[]> withActivity) {
        List<BranchRow> all = jdbc.query(
                "SELECT id, uid, code, name, status FROM branches WHERE company_id = ? ORDER BY code",
                (rs, n) -> new BranchRow(rs.getLong("id"), rs.getString("uid"),
                        rs.getString("code"), rs.getString("name"), rs.getString("status")),
                companyId);
        List<BranchRow> out = new ArrayList<>();
        for (BranchRow b : all) {
            if (!inScope(scope, b.id())) {
                continue;
            }
            if ("ACTIVE".equals(b.status()) || withActivity.containsKey(b.id())) {
                out.add(b);
            }
        }
        return out;
    }

    private static boolean inScope(StatementScope scope, Long branchId) {
        if (scope.isCompanyWide()) {
            return true;
        }
        if (scope.unassignedOnly()) {
            return false;
        }
        if (scope.branchIds() != null) {
            return scope.branchIds().contains(branchId);
        }
        return branchId.equals(scope.branchId());
    }

    private static BigDecimal[] zero3() {
        return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }

    private static void add(BigDecimal[] into, BigDecimal[] f) {
        for (int i = 0; i < into.length; i++) {
            into[i] = into[i].add(f[i]);
        }
    }

    private record BranchRow(Long id, String uid, String code, String name, String status) {}
}
