package com.erp.modules.hr.service;

import com.erp.modules.gl.domain.dto.GlConfigDto;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.hr.domain.dto.PayrollGlReconLineDto;
import com.erp.modules.hr.domain.dto.PayrollGlReconRunDto;
import com.erp.modules.hr.domain.dto.PayrollGlReconciliationDto;
import com.erp.modules.hr.domain.dto.PayrollLiabilityRollForwardDto;
import com.erp.modules.hr.domain.enums.PayrollRunStatus;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payroll-to-GL reconciliation (G-59, INT-G18): for every payroll run in a pay-date window, what its
 * payroll lines say the GL should carry, against what its PAYROLL journals actually carry, account
 * by account; and a roll-forward of each payroll liability account over the window.
 *
 * <p><b>Expected side.</b> Rebuilt from {@code payroll_lines} / {@code payroll_line_items} with the
 * same shape {@code PayrollPostingHandler} posts: DR salary expense (gross), DR employer statutory
 * expense (NSSF employer + WCF + SDL), CR PAYE, CR NSSF (employee + employer), CR WCF, CR SDL, CR
 * HESLB, CR each DEDUCTION item's own GL account, CR net wages payable. Amounts land on the accounts
 * mapped under Posting Accounts TODAY — a mapping changed after a run was posted shows as a
 * difference on both the old and the new account, which is what an auditor needs to see.
 *
 * <p><b>Actual side.</b> Every journal with {@code source_type = PAYROLL} and {@code source_ref} =
 * the run's uid: the posting, and for a reversed run the reversal too, so a REVERSED run is expected
 * to net to nothing. Statutory payments and wage disbursements are cash journals, not payroll ones,
 * and belong to the liability roll-forward instead.
 *
 * <p>Runs listed: POSTED, PAID and REVERSED. DRAFT, CALCULATED and APPROVED runs have posted
 * nothing by design; they are counted, not listed.
 *
 * <p>Read-only scalar SQL over the HR tables and the GL journal tables (no GL entity import —
 * module-boundary rule); the account mappings come from {@link GlConfigService}, the same
 * non-throwing list the statutory-payment screen reads.
 */
@Component
@Transactional(readOnly = true)
public class PayrollGlReconciliationQuery {

    /** Runs that have reached the ledger (or been taken back out of it). */
    static final Set<PayrollRunStatus> LISTED =
            EnumSet.of(PayrollRunStatus.POSTED, PayrollRunStatus.PAID, PayrollRunStatus.REVERSED);

    private static final String DEFAULT_CURRENCY = "TZS";
    private static final String DEBIT  = "DEBIT";
    private static final String CREDIT = "CREDIT";

    /** One payroll figure and where it is posted. Order = the order lines are listed in. */
    enum Component {
        GROSS_PAY(GlConfigKey.SALARY_EXPENSE, DEBIT, "Gross pay (salary expense)"),
        EMPLOYER_STATUTORY(GlConfigKey.EMPLOYER_STATUTORY_EXPENSE, DEBIT,
                "Employer statutory cost (NSSF employer, WCF, SDL)"),
        PAYE(GlConfigKey.PAYE_PAYABLE, CREDIT, "PAYE payable"),
        NSSF(GlConfigKey.NSSF_PAYABLE, CREDIT, "NSSF payable (employee and employer)"),
        WCF(GlConfigKey.WCF_PAYABLE, CREDIT, "WCF payable"),
        SDL(GlConfigKey.SDL_PAYABLE, CREDIT, "SDL payable"),
        HESLB(GlConfigKey.HESLB_PAYABLE, CREDIT, "HESLB payable"),
        DEDUCTIONS(null, CREDIT, "Other deductions (loans, voluntary deductions)"),
        NET_WAGES(GlConfigKey.NET_WAGES_PAYABLE, CREDIT, "Net wages payable");

        final GlConfigKey key;
        final String side;
        final String label;

        Component(GlConfigKey key, String side, String label) {
            this.key = key;
            this.side = side;
            this.label = label;
        }
    }

    /** The liabilities rolled forward, in display order. */
    private static final List<Component> LIABILITIES = List.of(Component.PAYE, Component.NSSF,
            Component.WCF, Component.SDL, Component.HESLB, Component.NET_WAGES);

    private final NamedParameterJdbcTemplate jdbc;
    private final ScopeGuard                 scopeGuard;
    private final GlConfigService            glConfigs;

    public PayrollGlReconciliationQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard,
                                        GlConfigService glConfigs) {
        this.jdbc       = new NamedParameterJdbcTemplate(jdbc);
        this.scopeGuard = scopeGuard;
        this.glConfigs  = glConfigs;
    }

    public PayrollGlReconciliationDto reconcile(Long companyId, LocalDate fromDate, LocalDate toDate) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        if (fromDate == null || toDate == null) {
            throw new IllegalArgumentException("Choose the dates this reconciliation should cover.");
        }
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("The end date cannot be before the start date.");
        }
        MapSqlParameterSource p = new MapSqlParameterSource()
                .addValue("c", companyId)
                .addValue("from", fromDate)
                .addValue("to", toDate);

        Map<Component, Long> mapped = mappedAccounts(companyId);
        List<RunTotals> all = jdbc.query("""
                SELECT r.id, r.uid, r.run_number, r.period_year, r.period_month, r.pay_date,
                       r.status, r.gl_entry_uid,
                       COUNT(l.id)                               AS employee_count,
                       COALESCE(SUM(l.gross_amount), 0)          AS gross,
                       COALESCE(SUM(l.paye_amount), 0)           AS paye,
                       COALESCE(SUM(l.nssf_employee_amount), 0)  AS nssf_ee,
                       COALESCE(SUM(l.nssf_employer_amount), 0)  AS nssf_er,
                       COALESCE(SUM(l.wcf_employer_amount), 0)   AS wcf,
                       COALESCE(SUM(l.sdl_employer_amount), 0)   AS sdl,
                       COALESCE(SUM(l.heslb_amount), 0)          AS heslb,
                       COALESCE(SUM(l.net_amount), 0)            AS net
                FROM payroll_runs r
                LEFT JOIN payroll_lines l ON l.payroll_run_id = r.id AND l.company_id = r.company_id
                WHERE r.company_id = :c AND r.pay_date >= :from AND r.pay_date <= :to
                GROUP BY r.id, r.uid, r.run_number, r.period_year, r.period_month, r.pay_date,
                         r.status, r.gl_entry_uid
                ORDER BY r.pay_date, r.run_number
                """, p, (rs, n) -> new RunTotals(
                        rs.getLong("id"), rs.getString("uid"), rs.getString("run_number"),
                        rs.getInt("period_year"), rs.getInt("period_month"),
                        rs.getObject("pay_date", LocalDate.class),
                        PayrollRunStatus.valueOf(rs.getString("status")),
                        rs.getString("gl_entry_uid"), rs.getInt("employee_count"),
                        rs.getBigDecimal("gross"), rs.getBigDecimal("paye"),
                        rs.getBigDecimal("nssf_ee"), rs.getBigDecimal("nssf_er"),
                        rs.getBigDecimal("wcf"), rs.getBigDecimal("sdl"),
                        rs.getBigDecimal("heslb"), rs.getBigDecimal("net")));

        List<RunTotals> listed = new ArrayList<>();
        int pending = 0;
        for (RunTotals r : all) {
            if (LISTED.contains(r.status())) {
                listed.add(r);
            } else {
                pending++;
            }
        }

        // Deduction items per run and GL account (null account = nowhere to post it).
        Map<Long, Map<Long, BigDecimal>> deductions = new HashMap<>();
        jdbc.query("""
                SELECT l.payroll_run_id, i.gl_account_id, SUM(i.amount) AS amount
                FROM payroll_line_items i
                JOIN payroll_lines l ON l.id = i.payroll_line_id
                JOIN payroll_runs r  ON r.id = l.payroll_run_id
                WHERE r.company_id = :c AND r.pay_date >= :from AND r.pay_date <= :to
                  AND i.company_id = :c AND i.item_kind = 'DEDUCTION' AND i.amount > 0
                GROUP BY l.payroll_run_id, i.gl_account_id
                """, p, rs -> {
                    long account = rs.getLong("gl_account_id");
                    deductions.computeIfAbsent(rs.getLong("payroll_run_id"), k -> new LinkedHashMap<>())
                            .merge(rs.wasNull() ? null : account, rs.getBigDecimal("amount"),
                                    BigDecimal::add);
                });

        // What the PAYROLL journals of these runs carry, per run and account (net debit).
        Map<String, Map<Long, BigDecimal>> glByRun = new HashMap<>();
        Map<String, Integer> journalsByRun = new HashMap<>();
        List<String> uids = listed.stream().map(RunTotals::uid).toList();
        if (!uids.isEmpty()) {
            MapSqlParameterSource q = new MapSqlParameterSource("c", companyId).addValue("uids", uids);
            jdbc.query("""
                    SELECT e.source_ref, l.account_id,
                           SUM(l.debit_amount) - SUM(l.credit_amount) AS net
                    FROM journal_entries e
                    JOIN journal_lines l ON l.entry_id = e.id
                    WHERE e.company_id = :c AND e.source_type = 'PAYROLL' AND e.source_ref IN (:uids)
                    GROUP BY e.source_ref, l.account_id
                    """, q, rs -> {
                        glByRun.computeIfAbsent(rs.getString("source_ref"), k -> new LinkedHashMap<>())
                                .merge(rs.getLong("account_id"), rs.getBigDecimal("net"),
                                        BigDecimal::add);
                    });
            jdbc.query("""
                    SELECT e.source_ref, COUNT(*) AS n
                    FROM journal_entries e
                    WHERE e.company_id = :c AND e.source_type = 'PAYROLL' AND e.source_ref IN (:uids)
                    GROUP BY e.source_ref
                    """, q, rs -> {
                        journalsByRun.put(rs.getString("source_ref"), rs.getInt("n"));
                    });
        }

        // Names for every account that will be printed.
        Set<Long> accountIds = new LinkedHashSet<>(mapped.values());
        deductions.values().forEach(m -> m.keySet().forEach(id -> {
            if (id != null) {
                accountIds.add(id);
            }
        }));
        glByRun.values().forEach(m -> accountIds.addAll(m.keySet()));
        Map<Long, String[]> names = accountNames(companyId, accountIds);

        List<PayrollGlReconRunDto> runs = new ArrayList<>(listed.size());
        int withDifferences = 0;
        for (RunTotals r : listed) {
            Map<Long, BigDecimal> runDeductions = deductions.getOrDefault(r.id(), Map.of());
            PayrollGlReconRunDto dto = tieOut(r, runDeductions, mapped,
                    glByRun.getOrDefault(r.uid(), Map.of()),
                    journalsByRun.getOrDefault(r.uid(), 0), names);
            if (!dto.reconciled()) {
                withDifferences++;
            }
            runs.add(dto);
        }

        return new PayrollGlReconciliationDto(companyId, fromDate, toDate, baseCurrency(companyId),
                runs, withDifferences, pending, rollForward(companyId, fromDate, toDate, mapped, names),
                Instant.now().toString());
    }

    // -------------------------------------------------------------------------

    /** One run's totals, summed from its payroll lines. */
    record RunTotals(Long id, String uid, String runNumber, int periodYear, int periodMonth,
                     LocalDate payDate, PayrollRunStatus status, String glEntryUid,
                     int employeeCount, BigDecimal gross, BigDecimal paye, BigDecimal nssfEmployee,
                     BigDecimal nssfEmployer, BigDecimal wcf, BigDecimal sdl, BigDecimal heslb,
                     BigDecimal net) {}

    /** An account line being built: expected and actual, both as net debit. */
    private static final class Acc {
        final Long accountId;
        final String side;
        final List<String> components = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        BigDecimal expected = BigDecimal.ZERO;
        BigDecimal gl = BigDecimal.ZERO;

        Acc(Long accountId, String side) {
            this.accountId = accountId;
            this.side = side;
        }

        void add(String component, String label, BigDecimal netDebit) {
            if (!components.contains(component)) {
                components.add(component);
                labels.add(label);
            }
            expected = expected.add(netDebit);
        }
    }

    /**
     * The tie-out of one run. Package-private and static so the arithmetic is unit-testable without
     * a database.
     *
     * @param deductions DEDUCTION item totals by GL account (null key = no account)
     * @param mapped     component → mapped account id (absent = not mapped)
     * @param gl         net debit per account over the run's PAYROLL journals
     * @param names      account id → {code, name}
     */
    static PayrollGlReconRunDto tieOut(RunTotals r, Map<Long, BigDecimal> deductions,
                                       Map<Component, Long> mapped, Map<Long, BigDecimal> gl,
                                       int journalCount, Map<Long, String[]> names) {
        Map<String, Acc> accounts = new LinkedHashMap<>();
        BigDecimal deductionTotal = BigDecimal.ZERO;
        for (BigDecimal v : deductions.values()) {
            deductionTotal = deductionTotal.add(nz(v));
        }

        boolean reversed = r.status() == PayrollRunStatus.REVERSED;
        if (!reversed) {
            expect(accounts, mapped, Component.GROSS_PAY, nz(r.gross()));
            expect(accounts, mapped, Component.EMPLOYER_STATUTORY,
                    nz(r.nssfEmployer()).add(nz(r.wcf())).add(nz(r.sdl())));
            expect(accounts, mapped, Component.PAYE, nz(r.paye()));
            expect(accounts, mapped, Component.NSSF, nz(r.nssfEmployee()).add(nz(r.nssfEmployer())));
            expect(accounts, mapped, Component.WCF, nz(r.wcf()));
            expect(accounts, mapped, Component.SDL, nz(r.sdl()));
            expect(accounts, mapped, Component.HESLB, nz(r.heslb()));
            for (Map.Entry<Long, BigDecimal> d : deductions.entrySet()) {
                if (nz(d.getValue()).signum() == 0) {
                    continue;
                }
                String key = d.getKey() != null ? "A" + d.getKey() : "U" + Component.DEDUCTIONS;
                accounts.computeIfAbsent(key, k -> new Acc(d.getKey(), CREDIT))
                        .add(Component.DEDUCTIONS.name(), Component.DEDUCTIONS.label,
                                nz(d.getValue()).negate());
            }
            expect(accounts, mapped, Component.NET_WAGES, nz(r.net()));
        }

        for (Map.Entry<Long, BigDecimal> g : gl.entrySet()) {
            BigDecimal net = nz(g.getValue());
            Acc acc = accounts.get("A" + g.getKey());
            if (acc == null) {
                if (net.signum() == 0) {
                    continue;
                }
                acc = new Acc(g.getKey(), net.signum() > 0 ? DEBIT : CREDIT);
                acc.add("OTHER", "Not expected from this run's payroll lines", BigDecimal.ZERO);
                accounts.put("A" + g.getKey(), acc);
            }
            acc.gl = acc.gl.add(net);
        }

        List<PayrollGlReconLineDto> lines = new ArrayList<>();
        BigDecimal totalDifference = BigDecimal.ZERO;
        for (Acc a : accounts.values()) {
            if (a.expected.signum() == 0 && a.gl.signum() == 0) {
                continue;
            }
            BigDecimal payroll = DEBIT.equals(a.side) ? a.expected : a.expected.negate();
            BigDecimal posted  = DEBIT.equals(a.side) ? a.gl : a.gl.negate();
            BigDecimal diff = payroll.subtract(posted);
            totalDifference = totalDifference.add(diff.abs());
            String[] n = a.accountId != null ? names.get(a.accountId) : null;
            lines.add(new PayrollGlReconLineDto(String.join(", ", a.components),
                    String.join("; ", a.labels), a.side, a.accountId,
                    n != null ? n[0] : null, n != null ? n[1] : null, payroll, posted, diff));
        }

        boolean reconciled = totalDifference.signum() == 0;
        String note = null;
        if (reversed) {
            note = journalCount == 1
                    ? "This run was reversed, but its reversal is not in the ledger yet."
                    : "This run was reversed. Its posting and the reversal should cancel out.";
        } else if (journalCount == 0) {
            note = "No ledger journal was found for this run. Check Posting Exceptions and re-post it.";
        } else if (lines.stream().anyMatch(l -> l.accountId() == null)) {
            note = "Some payroll amounts have no GL account set up, so they could not be posted.";
        }

        return new PayrollGlReconRunDto(r.uid(), r.runNumber(), r.periodYear(), r.periodMonth(),
                r.payDate(), r.status(), r.employeeCount(), nz(r.gross()), nz(r.paye()),
                nz(r.nssfEmployee()), nz(r.nssfEmployer()), nz(r.wcf()), nz(r.sdl()),
                nz(r.heslb()), deductionTotal, nz(r.net()), r.glEntryUid(), journalCount, lines,
                totalDifference, reconciled, note);
    }

    /** Adds one component's amount (positive on its own side) to its mapped account's line. */
    private static void expect(Map<String, Acc> accounts, Map<Component, Long> mapped,
                               Component c, BigDecimal amount) {
        if (amount.signum() == 0) {
            return;
        }
        Long accountId = mapped.get(c);
        String key = accountId != null ? "A" + accountId : "U" + c.name();
        accounts.computeIfAbsent(key, k -> new Acc(accountId, c.side))
                .add(c.name(), c.label, DEBIT.equals(c.side) ? amount : amount.negate());
    }

    private List<PayrollLiabilityRollForwardDto> rollForward(Long companyId, LocalDate from,
                                                             LocalDate to,
                                                             Map<Component, Long> mapped,
                                                             Map<Long, String[]> names) {
        // One row per liability ACCOUNT (two liabilities mapped to one account share it).
        Map<Long, List<Component>> byAccount = new LinkedHashMap<>();
        for (Component c : LIABILITIES) {
            Long id = mapped.get(c);
            if (id != null) {
                byAccount.computeIfAbsent(id, k -> new ArrayList<>()).add(c);
            }
        }
        if (byAccount.isEmpty()) {
            return List.of();
        }
        Map<Long, BigDecimal[]> sums = new HashMap<>();
        jdbc.query("""
                SELECT l.account_id,
                       COALESCE(SUM(CASE WHEN e.posting_date < :from
                                         THEN l.credit_amount - l.debit_amount END), 0) AS opening,
                       COALESCE(SUM(CASE WHEN e.posting_date >= :from AND e.source_type = 'PAYROLL'
                                         THEN l.credit_amount - l.debit_amount END), 0) AS payroll,
                       COALESCE(SUM(CASE WHEN e.posting_date >= :from AND e.source_type <> 'PAYROLL'
                                         THEN l.credit_amount - l.debit_amount END), 0) AS other
                FROM journal_lines l
                JOIN journal_entries e ON e.id = l.entry_id
                WHERE l.company_id = :c AND e.company_id = :c
                  AND l.account_id IN (:ids) AND e.posting_date <= :to
                GROUP BY l.account_id
                """, new MapSqlParameterSource("c", companyId).addValue("from", from)
                        .addValue("to", to).addValue("ids", byAccount.keySet()),
                rs -> {
                    sums.put(rs.getLong("account_id"), new BigDecimal[] {
                            rs.getBigDecimal("opening"), rs.getBigDecimal("payroll"),
                            rs.getBigDecimal("other")});
                });

        List<PayrollLiabilityRollForwardDto> out = new ArrayList<>();
        byAccount.forEach((id, components) -> {
            BigDecimal[] s = sums.getOrDefault(id,
                    new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            String[] n = names.get(id);
            out.add(new PayrollLiabilityRollForwardDto(
                    String.join(", ", components.stream().map(Enum::name).toList()),
                    String.join("; ", components.stream().map(c -> c.label).toList()),
                    id, n != null ? n[0] : null, n != null ? n[1] : null,
                    nz(s[0]), nz(s[1]), nz(s[2]), nz(s[0]).add(nz(s[1])).add(nz(s[2]))));
        });
        return out;
    }

    /** Component → mapped account, from the non-throwing mapping list. */
    private Map<Component, Long> mappedAccounts(Long companyId) {
        Map<GlConfigKey, Long> byKey = new EnumMap<>(GlConfigKey.class);
        for (GlConfigDto c : glConfigs.list(companyId)) {
            if (c.accountId() != null) {
                byKey.putIfAbsent(c.configKey(), c.accountId());
            }
        }
        Map<Component, Long> out = new EnumMap<>(Component.class);
        for (Component c : Component.values()) {
            if (c.key != null && byKey.containsKey(c.key)) {
                out.put(c, byKey.get(c.key));
            }
        }
        return out;
    }

    private Map<Long, String[]> accountNames(Long companyId, Set<Long> ids) {
        Map<Long, String[]> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        jdbc.query("SELECT id, account_code, name FROM chart_of_accounts"
                        + " WHERE company_id = :c AND id IN (:ids)",
                new MapSqlParameterSource("c", companyId).addValue("ids", ids),
                rs -> {
                    out.put(rs.getLong("id"),
                            new String[] {rs.getString("account_code"), rs.getString("name")});
                });
        return out;
    }

    private String baseCurrency(Long companyId) {
        List<String> found = jdbc.queryForList(
                "SELECT base_currency FROM companies WHERE id = :c",
                new MapSqlParameterSource("c", companyId), String.class);
        return found.isEmpty() || found.get(0) == null ? DEFAULT_CURRENCY : found.get(0);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}
