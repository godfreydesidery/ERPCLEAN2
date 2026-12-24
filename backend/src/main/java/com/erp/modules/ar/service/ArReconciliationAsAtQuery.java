package com.erp.modules.ar.service;

import com.erp.modules.ar.domain.dto.ArReconciliationDto;
import com.erp.modules.ar.domain.dto.ArUnconvertedAmountDto;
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
 * The AR control reconciliation AS AT a date (G-59, INT-G18): the customer sub-ledger as it stood
 * at the end of {@code asAt} against the AR control account over the journals posted on or before
 * {@code asAt}.
 *
 * <p><b>Sub-ledger side — rolled back from today.</b> The open-item tables carry only today's
 * residue (outstanding / unallocated / unapplied), so the balance at a past date is today's figure
 * ({@link ArFxSplitQuery}, exactly what {@link ArReconciliationQuery} compares) less every
 * sub-ledger movement dated AFTER {@code asAt}. The movements are the ones the customer statement
 * ({@link ArCustomerLedgerQuery}) prints, plus refunds:
 * <ul>
 *   <li>invoice / opening balance, by {@code invoice_date}: + original amount</li>
 *   <li>receipt, by {@code receipt_date}: − amount</li>
 *   <li>receipt reversal (bounced cheque), by the reversal day in the company's zone: + amount</li>
 *   <li>credit note, by {@code note_date}: − amount</li>
 *   <li>write-off, by {@code write_off_date}: − amount</li>
 *   <li>refund of receipt or credit-note credit (an OUT cash-book row of type AR_RECEIPT that is not
 *       itself a reversal — the rows {@code CashTransactionRecorder.refundedAmount} sums), by its
 *       {@code txn_date}: + amount. Refunds are base currency only.</li>
 * </ul>
 * Rolling back rather than re-adding from zero means the as-at figure for today is, by
 * construction, the figure the current-state reconciliation shows.
 *
 * <p>Same reliability rule as {@link ArFxSplitQuery}: a base-currency movement counts at face; a
 * foreign movement with a stored rate counts at its stored base value; a foreign movement still
 * carrying the V62 fill ({@code fx_rate = 1}) adjusts that currency's line in {@code unconverted}
 * instead. On a reliable foreign receipt that was allocated at a different rate the base value used
 * is the receipt's own rate, not the invoice's carrying rate the GL relieves at: a past-date figure
 * can then differ from the GL by the realised FX on receipts dated after {@code asAt}. A
 * base-currency book has no such difference. {@code itemCount} on an unconverted line counts the
 * documents open TODAY in that currency (the as-at count is not recoverable).
 *
 * <p><b>GL side.</b> Closing balance of the account mapped to ACCOUNTS_RECEIVABLE (the seeded
 * "1200" only when nothing is mapped) in the as-at trial balance — every posted journal dated on or
 * before {@code asAt}, all branches.
 *
 * <p>Read-only; the caller's tenant scope is checked before anything is read. Kept apart from
 * {@link ArReconciliationQuery} on purpose: that class's company lookup is pinned in the ArchUnit
 * tenant-isolation freeze, and this one needs no company-repository read at all.
 */
@Component
@Transactional(readOnly = true)
public class ArReconciliationAsAtQuery {

    private final ArFxSplitQuery    fxSplit;
    private final TrialBalanceQuery trialBalance;
    private final GlConfigService   glConfigs;
    private final ScopeGuard        scopeGuard;
    private final JdbcTemplate      jdbc;
    private final CompanyCalendar   calendar;

    public ArReconciliationAsAtQuery(ArFxSplitQuery fxSplit,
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
    public ArReconciliationDto reconcile(Long companyId, LocalDate asAt) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        LocalDate end = asAt != null ? asAt : calendar.today(companyId);

        ArFxSplitQuery.Split today = fxSplit.split(companyId, null);
        List<Later> later = movementsAfter(companyId, end);
        Rolled rolled = rollBack(today, later);

        TrialBalanceRangeDto tb = trialBalance.computeRange(companyId, null, end, null);
        BigDecimal glControl = closingNet(tb, mappedControlAccountId(companyId),
                ArReconciliationQuery.DEFAULT_AR_CONTROL_CODE);

        return new ArReconciliationDto(companyId, rolled.baseTotal(), glControl,
                rolled.baseTotal().subtract(glControl), tb.baseCurrency(), rolled.unconverted(),
                end);
    }

    // -------------------------------------------------------------------------

    /** One (currency, reliability) group of sub-ledger movements dated after the as-at date. */
    record Later(String currency, boolean reliable, BigDecimal baseAmount, BigDecimal faceAmount) {}

    /** The as-at sub-ledger: reliable base total + per-currency unconverted amounts. */
    record Rolled(BigDecimal baseTotal, List<ArUnconvertedAmountDto> unconverted) {}

    /**
     * Today's split less the later movements. An unconverted currency whose as-at amount is zero is
     * dropped; one that was open at the date but is settled today appears with an item count of 0.
     */
    static Rolled rollBack(ArFxSplitQuery.Split today, List<Later> later) {
        BigDecimal base = today.baseTotal();
        Map<String, BigDecimal> foreign = new TreeMap<>();
        Map<String, Integer> counts = new TreeMap<>();
        for (ArUnconvertedAmountDto u : today.unconverted()) {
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
        List<ArUnconvertedAmountDto> unconverted = new ArrayList<>();
        foreign.forEach((cur, amt) -> {
            if (amt.signum() != 0) {
                unconverted.add(new ArUnconvertedAmountDto(cur, amt, counts.getOrDefault(cur, 0)));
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
                .filter(c -> c.configKey() == GlConfigKey.ACCOUNTS_RECEIVABLE)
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
                           x.original_amount AS face,
                           COALESCE(x.base_original_amount,
                                    ROUND(x.original_amount * x.fx_rate, co.mu)) AS stored_base
                    FROM ar_invoices x, co
                    WHERE x.company_id = ? AND x.invoice_date > ?
                    UNION ALL
                    SELECT x.currency, x.fx_rate, -x.amount, -ROUND(x.amount * x.fx_rate, co.mu)
                    FROM ar_receipts x, co
                    WHERE x.company_id = ? AND x.receipt_date > ?
                    UNION ALL
                    SELECT x.currency, x.fx_rate, x.amount, ROUND(x.amount * x.fx_rate, co.mu)
                    FROM ar_receipts x, co
                    WHERE x.company_id = ? AND x.reversed_at IS NOT NULL
                      AND CAST((x.reversed_at AT TIME ZONE ?) AS DATE) > ?
                    UNION ALL
                    SELECT x.currency, x.fx_rate, -x.amount,
                           -COALESCE(x.base_amount, ROUND(x.amount * x.fx_rate, co.mu))
                    FROM ar_credit_notes x, co
                    WHERE x.company_id = ? AND x.note_date > ?
                    UNION ALL
                    SELECT x.currency, x.fx_rate, -x.amount,
                           -COALESCE(x.base_amount, ROUND(x.amount * x.fx_rate, co.mu))
                    FROM ar_write_offs x, co
                    WHERE x.company_id = ? AND x.write_off_date > ?
                    UNION ALL
                    SELECT t.currency, CAST(1 AS NUMERIC), t.amount, t.amount
                    FROM cash_transactions t
                    WHERE t.company_id = ? AND t.txn_type = 'AR_RECEIPT' AND t.direction = 'OUT'
                      AND t.reversal_of_transaction_id IS NULL AND t.txn_date > ?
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
                companyId, d,
                companyId, d,
                companyId, d);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}
