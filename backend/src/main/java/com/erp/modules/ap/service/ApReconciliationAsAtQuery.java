package com.erp.modules.ap.service;

import com.erp.modules.ap.domain.dto.ApReconciliationDto;
import com.erp.modules.ap.domain.dto.ApUnconvertedAmountDto;
import com.erp.modules.gl.domain.dto.GlConfigDto;
import com.erp.modules.gl.domain.dto.TrialBalanceRangeDto;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.gl.service.TrialBalanceQuery;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The AP control reconciliation AS AT a date (G-59, INT-G18): the supplier sub-ledger as it stood
 * at the end of {@code asAt} against the AP control account over the journals posted on or before
 * {@code asAt}. All figures positive = owed to suppliers.
 *
 * <p><b>Sub-ledger side — rolled back from today.</b> Today's figure ({@link ApFxSplitQuery},
 * exactly what {@link ApReconciliationQuery} compares) less every sub-ledger movement dated AFTER
 * {@code asAt} — the movements the supplier statement ({@link ApSupplierLedgerQuery}) prints:
 * <ul>
 *   <li>bill / opening balance once on the ledger (MATCHED, APPROVED, PARTIALLY_PAID, PAID), by
 *       {@code bill_date}: + gross amount</li>
 *   <li>payment, including a payment-run payment with no supplier on its header, by
 *       {@code payment_date}: − amount (WHT included: it is relieved from the bill)</li>
 *   <li>payment reversal (bounced cheque), by the reversal day in the company's zone: + amount</li>
 *   <li>debit note, by {@code note_date}: − amount</li>
 * </ul>
 * Rolling back rather than re-adding from zero means the as-at figure for today is, by
 * construction, the figure the current-state reconciliation shows.
 *
 * <p>Same reliability rule as {@link ApFxSplitQuery}. On a reliable foreign payment allocated at a
 * different rate the base value used is the payment's own rate, not the bill's carrying rate: a
 * past-date figure can then differ from the GL by the realised FX on payments dated after
 * {@code asAt}. A base-currency book has no such difference. {@code itemCount} on an unconverted
 * line counts the documents open TODAY in that currency.
 *
 * <p><b>GL side.</b> Closing balance of the account mapped to ACCOUNTS_PAYABLE (the seeded "2100"
 * only when nothing is mapped) in the as-at trial balance, sign flipped so a credit balance reads
 * positive.
 *
 * <p>Read-only; tenant scope is checked before anything is read. Kept apart from
 * {@link ApReconciliationQuery} because that class's company lookup is pinned in the ArchUnit
 * tenant-isolation freeze.
 */
@Component
@Transactional(readOnly = true)
public class ApReconciliationAsAtQuery {

    private final ApFxSplitQuery    fxSplit;
    private final TrialBalanceQuery trialBalance;
    private final GlConfigService   glConfigs;
    private final ScopeGuard        scopeGuard;
    private final JdbcTemplate      jdbc;
    private final CompanyCalendar   calendar;

    public ApReconciliationAsAtQuery(ApFxSplitQuery fxSplit,
                                     TrialBalanceQuery trialBalance,
                                     GlConfigService glConfigs,
                                     ScopeGuard scopeGuard,
                                     JdbcTemplate jdbc,
                                     CompanyCalendar calendar) {
        this.fxSplit      = fxSplit;
        this.trialBalance = trialBalance;
        this.glConfigs    = glConfigs;
        this.scopeGuard   = scopeGuard;
        this.jdbc         = jdbc;
        this.calendar     = calendar;
    }

    /**
     * @param companyId the company (tenant-checked here)
     * @param asAt      last day included; null = today in the company's time zone
     */
    public ApReconciliationDto reconcile(Long companyId, LocalDate asAt) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        LocalDate end = asAt != null ? asAt : calendar.today(companyId);

        ApFxSplitQuery.Split today = fxSplit.split(companyId, null);
        List<Later> later = movementsAfter(companyId, end);
        Rolled rolled = rollBack(today, later);

        TrialBalanceRangeDto tb = trialBalance.computeRange(companyId, null, end, null);
        // credit-normal liability: flip so a positive figure is the amount owed
        BigDecimal glControl = closingNet(tb, mappedControlAccountId(companyId),
                ApReconciliationQuery.DEFAULT_AP_CONTROL_CODE).negate();

        return new ApReconciliationDto(companyId, rolled.baseTotal(), glControl,
                rolled.baseTotal().subtract(glControl), tb.baseCurrency(), rolled.unconverted(),
                end);
    }

    // -------------------------------------------------------------------------

    /** One (currency, reliability) group of sub-ledger movements dated after the as-at date. */
    record Later(String currency, boolean reliable, BigDecimal baseAmount, BigDecimal faceAmount) {}

    /** The as-at sub-ledger: reliable base total + per-currency unconverted amounts. */
    record Rolled(BigDecimal baseTotal, List<ApUnconvertedAmountDto> unconverted) {}

    /**
     * Today's split less the later movements. An unconverted currency whose as-at amount is zero is
     * dropped; one that was open at the date but is settled today appears with an item count of 0.
     */
    static Rolled rollBack(ApFxSplitQuery.Split today, List<Later> later) {
        BigDecimal base = today.baseTotal();
        Map<String, BigDecimal> foreign = new TreeMap<>();
        Map<String, Integer> counts = new TreeMap<>();
        for (ApUnconvertedAmountDto u : today.unconverted()) {
            foreign.merge(u.currency(), u.amount(), BigDecimal::add);
            counts.merge(u.currency(), u.itemCount(), Integer::sum);
        }
        for (Later l : later) {
            if (l.reliable()) {
                base = base.subtract(nz(l.baseAmount()));
            } else {
                foreign.merge(l.currency(), nz(l.faceAmount()).negate(), BigDecimal::add);
            }
        }
        List<ApUnconvertedAmountDto> unconverted = new ArrayList<>();
        foreign.forEach((cur, amt) -> {
            if (amt.signum() != 0) {
                unconverted.add(new ApUnconvertedAmountDto(cur, amt, counts.getOrDefault(cur, 0)));
            }
        });
        return new Rolled(base, unconverted);
    }

    /** Net (debit − credit) of the control account's closing balance; zero when it has none. */
    static BigDecimal closingNet(TrialBalanceRangeDto tb, Long mappedAccountId, String defaultCode) {
        return tb.rows().stream()
                .filter(r -> mappedAccountId != null
                        ? mappedAccountId.equals(r.accountId())
                        : defaultCode.equals(r.accountCode()))
                .map(r -> nz(r.closingDebit()).subtract(nz(r.closingCredit())))
                .findFirst()
                .orElse(BigDecimal.ZERO);
    }

    private Long mappedControlAccountId(Long companyId) {
        return glConfigs.list(companyId).stream()
                .filter(c -> c.configKey() == GlConfigKey.ACCOUNTS_PAYABLE)
                .map(GlConfigDto::accountId)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private List<Later> movementsAfter(Long companyId, LocalDate asAt) {
        String sql = """
                WITH co AS (
                    SELECT c.base_currency AS base,
                           COALESCE((SELECT cur.minor_units FROM currencies cur
                                     WHERE cur.code = c.base_currency), 2) AS mu
                    FROM companies c WHERE c.id = ?
                ), m AS (
                    SELECT x.currency, x.fx_rate,
                           x.gross_amount AS face,
                           COALESCE(x.base_gross_amount,
                                    ROUND(x.gross_amount * x.fx_rate, co.mu)) AS stored_base
                    FROM supplier_bills x, co
                    WHERE x.company_id = ?
                      AND x.status IN ('MATCHED','APPROVED','PARTIALLY_PAID','PAID')
                      AND x.bill_date > ?
                    UNION ALL
                    SELECT x.currency, x.fx_rate, -x.amount, -ROUND(x.amount * x.fx_rate, co.mu)
                    FROM ap_payments x, co
                    WHERE x.company_id = ? AND x.payment_date > ?
                    UNION ALL
                    SELECT x.currency, x.fx_rate, x.amount, ROUND(x.amount * x.fx_rate, co.mu)
                    FROM ap_payments x, co
                    WHERE x.company_id = ? AND x.reversed_at IS NOT NULL
                      AND CAST((x.reversed_at AT TIME ZONE ?) AS DATE) > ?
                    UNION ALL
                    SELECT x.currency, x.fx_rate, -x.amount,
                           -COALESCE(x.base_amount, ROUND(x.amount * x.fx_rate, co.mu))
                    FROM ap_debit_notes x, co
                    WHERE x.company_id = ? AND x.note_date > ?
                )
                SELECT m.currency,
                       (m.currency = co.base OR m.fx_rate <> 1) AS reliable,
                       SUM(CASE WHEN m.currency = co.base THEN m.face ELSE m.stored_base END)
                           AS base_amount,
                       SUM(m.face) AS face_amount
                FROM m, co
                GROUP BY m.currency, (m.currency = co.base OR m.fx_rate <> 1)
                """;
        Date d = Date.valueOf(asAt);
        String tz = calendar.zoneOf(companyId).getId();
        return jdbc.query(sql,
                (rs, n) -> new Later(rs.getString("currency"), rs.getBoolean("reliable"),
                        rs.getBigDecimal("base_amount"), rs.getBigDecimal("face_amount")),
                companyId,
                companyId, d,
                companyId, d,
                companyId, tz, d,
                companyId, d);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}
