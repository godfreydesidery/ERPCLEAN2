package com.erp.modules.tax.service;

import com.erp.modules.tax.domain.dto.VatPriorPeriodDto;
import com.erp.modules.tax.domain.dto.VatPriorPeriodDto.Line;
import com.erp.modules.tax.domain.entity.VatReturn;
import com.erp.modules.tax.domain.enums.VatReturnStatus;
import com.erp.modules.tax.repository.VatReturnRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.common.money.CurrencyMinorUnits;
import com.erp.platform.common.repository.Lookups;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * G-20 / F-17 / TZ-G11 — documents dated into an already-FILED VAT month land on a later return.
 *
 * <p>Each return windows on its own month, so a document dated in a month whose return was already
 * filed when it was entered (a back-dated credit note, a bill keyed or matched after filing, an
 * offline sale synced late) used to reach no return at all, and its VAT stayed on the control
 * account. The rule now (standard practice, and BR-VAT-10 "corrected via the next period"):
 *
 * <blockquote>A document is carried by the <b>first return filed after it was entered</b>, as a
 * prior-period line that keeps its original date.</blockquote>
 *
 * <p>Derived, never stored (no schema): for return P, with Q the return immediately before it,
 * a document is carried by P when
 * <ol>
 *   <li>it is dated before P's period, in a month whose return R was FILED before the document was
 *       entered — so R never had it ({@link #SKEW}: the same two-minute allowance the schedules'
 *       filed cut-off uses, so a filed schedule and the prior-period lines partition exactly);</li>
 *   <li>Q is FILED and the document was entered after Q was filed — so Q did not carry it (a DRAFT Q
 *       carries it first: it must be filed before P can be);</li>
 *   <li>P is a DRAFT, or the document was entered before P was filed — so P's frozen figures had it.</li>
 * </ol>
 * Filing is sequential (a return files only after the previous one), so the windows of consecutive
 * returns are disjoint: no document is counted twice.
 *
 * <p>Returns filed before this rule existed carried nothing; each one filed with the rule records
 * the marker {@link #MARKER} in its filing audit entry (same transaction as the filing). A return
 * whose previous return predates the rule does NOT sweep everything that was ever missed — those
 * documents may already have been corrected with a manual adjustment, and counting them again would
 * overstate the return — they are listed separately ({@code notCarried}) for the accountant to review.
 *
 * <p>The documents and arithmetic are the same as {@link VatReturnComputationReader} (base currency
 * per document at its stamped rate; credit / debit notes negative). Scalar SQL across the sales /
 * AR / AP / cash tables, like {@link VatReturnScheduleQuery} (ADR-0017 D-10). Every join is
 * company-scoped.
 */
@Component
@Transactional(readOnly = true)
public class VatPriorPeriodQuery {

    /** Key written into the VAT_RETURN_FILE audit detail by a filing that carried prior periods. */
    public static final String MARKER = "priorPeriodCarry";

    /** App-clock (filed_at) vs database-clock (created_at) allowance — see the schedules' cut-off. */
    static final long SKEW = 120;

    private static final Timestamp NEVER_BEFORE = Timestamp.valueOf("1900-01-01 00:00:00");
    private static final Timestamp NEVER_AFTER  = Timestamp.valueOf("9999-12-31 00:00:00");
    private static final Date      FIRST_DAY    = Date.valueOf("1900-01-01");

    /** Posted supplier bills — the computation reader's status set (BR-VAT-04). */
    private static final String POSTED_BILL = "('MATCHED','APPROVED','PARTIALLY_PAID','PAID')";

    private final VatReturnRepository returns;
    private final JdbcTemplate        jdbc;
    private final ScopeGuard          scopeGuard;
    private final CurrencyMinorUnits  minorUnits;
    private final CompanyCalendar     calendar;

    public VatPriorPeriodQuery(VatReturnRepository returns, JdbcTemplate jdbc,
                               ScopeGuard scopeGuard, CurrencyMinorUnits minorUnits,
                               CompanyCalendar calendar) {
        this.returns    = returns;
        this.jdbc       = jdbc;
        this.scopeGuard = scopeGuard;
        this.minorUnits = minorUnits;
        this.calendar   = calendar;
    }

    /** The carried totals and lines of a return (an internal read — the caller scoped the return). */
    public record Carried(BigDecimal outputVat, BigDecimal inputVat, List<Line> lines) {
        static final Carried NONE = new Carried(BigDecimal.ZERO, BigDecimal.ZERO, List.of());
    }

    /** The prior-period view of a return, for the detail screen (scope from the LOADED return). */
    public VatPriorPeriodDto forReturn(String vatReturnUid) {
        VatReturn r = Lookups.orNotFound(returns.findByUid(vatReturnUid), "VatReturn", vatReturnUid);
        scopeGuard.assertCanActIn(RequestContext.get(), r.getCompanyId());
        boolean carries = carries(r);
        Carried c = carries ? carried(r) : Carried.NONE;
        return new VatPriorPeriodDto(r.getReturnNumber(), r.getStatus(), carries,
                c.outputVat(), c.inputVat(), c.lines(), carries ? notCarried(r) : List.of());
    }

    /**
     * The prior-period documents return {@code r} carries (rules 1–3 in the class comment). Empty for
     * a FILED return that predates the rule. Callers have already scoped {@code r}.
     */
    public Carried carried(VatReturn r) {
        if (!carries(r)) {
            return Carried.NONE;
        }
        Previous q = previous(r);
        if (q == null || q.status() != VatReturnStatus.FILED || q.filedAt() == null) {
            // No earlier return, or it is still a DRAFT: that one carries them first.
            return Carried.NONE;
        }
        if (filledInLate(r)) {
            // A skipped month opened afterwards: the return after the gap already carried them.
            return Carried.NONE;
        }
        Timestamp after = Timestamp.from(q.filedAt().plusSeconds(SKEW));
        Timestamp upTo  = upperBound(r);
        List<Line> lines = lines(r.getCompanyId(), FIRST_DAY,
                Date.valueOf(r.getPeriodStart().minusDays(1)), after, upTo);
        return totals(lines);
    }

    /**
     * Documents dated in r's OWN period that were entered after r was filed — in the ledger for the
     * period but not in r's frozen figures; a later return carries them. Empty for a DRAFT.
     */
    public List<Line> enteredAfterFiling(VatReturn r) {
        if (r.getStatus() != VatReturnStatus.FILED || r.getFiledAt() == null) {
            return List.of();
        }
        return lines(r.getCompanyId(), Date.valueOf(r.getPeriodStart()),
                Date.valueOf(r.getPeriodEnd()), NEVER_BEFORE, NEVER_AFTER);
    }

    /**
     * Documents missed by returns filed before the rule existed: when the previous return predates
     * the rule, the late documents entered up to its filing. Listed for review, never added.
     */
    List<Line> notCarried(VatReturn r) {
        Previous q = previous(r);
        if (q == null || q.status() != VatReturnStatus.FILED || q.filedAt() == null
                || q.marked()) {
            return List.of();
        }
        return lines(r.getCompanyId(), FIRST_DAY, Date.valueOf(r.getPeriodStart().minusDays(1)),
                NEVER_BEFORE, Timestamp.from(q.filedAt().plusSeconds(SKEW)));
    }

    /** A DRAFT always carries (it is computed by this code); a FILED return only if marked. */
    boolean carries(VatReturn r) {
        return r.getStatus() != VatReturnStatus.FILED || marked(r.getId());
    }

    // -------------------------------------------------------------------------

    private record Previous(Long id, VatReturnStatus status, Instant filedAt, boolean marked) {}

    /**
     * The return immediately before r. For a FILED r, the latest return filed before r was (filing
     * is sequential, so that is the one r followed — a return opened later for a skipped month does
     * not move a filed return's window).
     */
    private Previous previous(VatReturn r) {
        int key = r.getPeriodYear() * 12 + r.getPeriodMonth();
        boolean filed = r.getStatus() == VatReturnStatus.FILED && r.getFiledAt() != null;
        String sql = """
                SELECT id, status, filed_at FROM vat_returns
                WHERE company_id = ? AND (period_year * 12 + period_month) < ?
                """
                + (filed ? " AND status = 'FILED' AND filed_at < ?" : "")
                + " ORDER BY period_year DESC, period_month DESC LIMIT 1";
        Object[] args = filed
                ? new Object[] {r.getCompanyId(), key, Timestamp.from(r.getFiledAt())}
                : new Object[] {r.getCompanyId(), key};
        List<Previous> found = jdbc.query(sql, (rs, n) -> {
            Timestamp f = rs.getTimestamp("filed_at");
            return new Previous(rs.getLong("id"), VatReturnStatus.valueOf(rs.getString("status")),
                    f != null ? f.toInstant() : null, false);
        }, args);
        if (found.isEmpty()) {
            return null;
        }
        Previous q = found.get(0);
        return q.status() == VatReturnStatus.FILED && marked(q.id())
                ? new Previous(q.id(), q.status(), q.filedAt(), true) : q;
    }

    /** Whether a later month was filed before r (or r is still a DRAFT and one is filed). */
    private boolean filledInLate(VatReturn r) {
        Instant filedAt = r.getStatus() == VatReturnStatus.FILED ? r.getFiledAt() : null;
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM vat_returns
                WHERE company_id = ? AND (period_year * 12 + period_month) > ?
                  AND status = 'FILED' AND filed_at < ?)
                """, Boolean.class, r.getCompanyId(), r.getPeriodYear() * 12 + r.getPeriodMonth(),
                filedAt != null ? Timestamp.from(filedAt) : NEVER_AFTER));
    }

    /** True when the return's filing audit entry carries the prior-period marker. */
    private boolean marked(Long vatReturnId) {
        Integer n = jdbc.queryForObject("""
                SELECT COUNT(*) FROM audit_logs
                WHERE action = ? AND target_type = 'vat_returns' AND target_id = ?
                  AND detail ->> '%s' IS NOT NULL
                """.formatted(MARKER),
                Integer.class, AuditActions.VAT_RETURN_FILE, vatReturnId);
        return n != null && n > 0;
    }

    private static Timestamp upperBound(VatReturn r) {
        return r.getStatus() == VatReturnStatus.FILED && r.getFiledAt() != null
                ? Timestamp.from(r.getFiledAt().plusSeconds(SKEW))
                : NEVER_AFTER;
    }

    private static Carried totals(List<Line> lines) {
        BigDecimal out = BigDecimal.ZERO;
        BigDecimal in  = BigDecimal.ZERO;
        for (Line l : lines) {
            if ("OUTPUT".equals(l.side())) {
                out = out.add(l.vat());
            } else {
                in = in.add(l.vat());
            }
        }
        return new Carried(out, in, lines);
    }

    /**
     * Late documents: dated in [dateFrom, dateTo], entered in (enteredAfter, enteredUpTo], and dated
     * in a month whose return was FILED before the document was entered.
     */
    private List<Line> lines(Long companyId, Date dateFrom, Date dateTo,
                             Timestamp enteredAfter, Timestamp enteredUpTo) {
        int scale = baseScale(companyId);
        ZoneId zoneId = calendar.zoneOf(companyId);
        String zone = zoneId.getId();
        return jdbc.query("""
                SELECT d.*, fr.return_number AS original_return FROM (
                    SELECT 'OUTPUT' AS side, 'INVOICE' AS doc_type,
                           (si.finalised_at AT TIME ZONE ?)::date AS doc_date,
                           si.created_at AS entered_at,
                           si.invoice_number AS doc_number, NULL AS our_ref,
                           c.display_name AS party, c.tin, c.vrn,
                           CASE WHEN si.fx_rate = 1 THEN si.net_total_amount
                                ELSE ROUND(si.net_total_amount * si.fx_rate, %1$d) END AS net,
                           CASE WHEN si.fx_rate = 1 THEN si.vat_total_amount
                                ELSE ROUND(si.vat_total_amount * si.fx_rate, %1$d) END AS vat
                    FROM sales_invoices si
                    LEFT JOIN customers c ON c.id = si.customer_id AND c.company_id = si.company_id
                    WHERE si.company_id = ? AND si.status IN ('FINALISED', 'VOID')
                      AND si.finalised_at IS NOT NULL
                      AND si.created_at > ? AND si.created_at <= ?
                    UNION ALL
                    -- a SALE_VOID note posts no GL; the void month carries it (as the reader does)
                    SELECT 'OUTPUT', 'CREDIT_NOTE', cn.note_date, cn.created_at,
                           cn.credit_note_number, NULL,
                           c.display_name, c.tin, c.vrn,
                           -ROUND(cn.net_amount * cn.fx_rate, %1$d),
                           -ROUND(cn.vat_amount * cn.fx_rate, %1$d)
                    FROM ar_credit_notes cn
                    LEFT JOIN customers c ON c.id = cn.customer_id AND c.company_id = cn.company_id
                    WHERE cn.company_id = ? AND cn.origin <> 'SALE_VOID'
                      AND cn.gl_entry_uid IS NOT NULL
                      AND cn.created_at > ? AND cn.created_at <= ?
                    UNION ALL
                    -- a bill reaches the books (DR VAT Input) when it is matched, not when keyed
                    SELECT 'INPUT', 'BILL', b.bill_date, COALESCE(b.matched_at, b.created_at),
                           b.supplier_invoice_no, b.bill_number,
                           s.display_name, s.tin, s.vrn,
                           CASE WHEN b.fx_rate = 1 THEN b.net_amount
                                ELSE ROUND(b.net_amount * b.fx_rate, %1$d) END,
                           CASE WHEN b.fx_rate = 1 THEN b.vat_amount
                                ELSE ROUND(b.vat_amount * b.fx_rate, %1$d) END
                    FROM supplier_bills b
                    LEFT JOIN suppliers s ON s.id = b.supplier_id AND s.company_id = b.company_id
                    WHERE b.company_id = ? AND b.status IN %2$s
                      AND COALESCE(b.matched_at, b.created_at) > ?
                      AND COALESCE(b.matched_at, b.created_at) <= ?
                    UNION ALL
                    SELECT 'INPUT', 'DEBIT_NOTE', dn.note_date, dn.created_at,
                           dn.debit_note_number, NULL,
                           s.display_name, s.tin, s.vrn,
                           -ROUND(dn.net_amount * dn.fx_rate, %1$d),
                           -ROUND(dn.vat_amount * dn.fx_rate, %1$d)
                    FROM ap_debit_notes dn
                    LEFT JOIN suppliers s ON s.id = dn.supplier_id AND s.company_id = dn.company_id
                    WHERE dn.company_id = ? AND dn.created_at > ? AND dn.created_at <= ?
                    UNION ALL
                    SELECT 'INPUT', 'CASH_EXPENSE', je.posting_date, je.posted_at,
                           ct.txn_number, NULL,
                           ct.memo, NULL, NULL,
                           ct.amount - (jl.debit_amount - jl.credit_amount),
                           jl.debit_amount - jl.credit_amount
                    FROM journal_lines jl
                    JOIN journal_entries je ON je.id = jl.entry_id
                    JOIN gl_configs g ON g.company_id = je.company_id
                         AND g.config_key = 'VAT_INPUT' AND g.account_id = jl.account_id
                    LEFT JOIN cash_transactions ct ON ct.uid = je.source_ref
                         AND ct.company_id = je.company_id
                    WHERE je.company_id = ? AND je.source_type = 'CASH_DIRECT'
                      AND je.posted_at > ? AND je.posted_at <= ?
                ) d
                JOIN vat_returns fr ON fr.company_id = ? AND fr.status = 'FILED'
                     AND fr.filed_at IS NOT NULL
                     AND d.doc_date BETWEEN fr.period_start AND fr.period_end
                     AND d.entered_at > fr.filed_at + (? * interval '1 second')
                WHERE d.doc_date BETWEEN ? AND ?
                ORDER BY d.side DESC, d.doc_date, d.doc_number
                """.formatted(scale, POSTED_BILL),
                (rs, n) -> line(rs, zoneId),
                zone, companyId, enteredAfter, enteredUpTo,
                companyId, enteredAfter, enteredUpTo,
                companyId, enteredAfter, enteredUpTo,
                companyId, enteredAfter, enteredUpTo,
                companyId, enteredAfter, enteredUpTo,
                companyId, SKEW, dateFrom, dateTo);
    }

    private static Line line(ResultSet rs, ZoneId zone) throws SQLException {
        Date d = rs.getDate("doc_date");
        Timestamp entered = rs.getTimestamp("entered_at");
        return new Line(
                rs.getString("side"),
                rs.getString("doc_type"),
                d != null ? d.toLocalDate() : null,
                rs.getString("original_return"),
                entered != null ? LocalDate.ofInstant(entered.toInstant(), zone) : null,
                rs.getString("doc_number"),
                rs.getString("our_ref"),
                rs.getString("party"),
                rs.getString("tin"),
                rs.getString("vrn"),
                orZero(rs.getBigDecimal("net")),
                orZero(rs.getBigDecimal("vat")));
    }

    private static BigDecimal orZero(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    /** Minor units of the company's base currency (0 for TZS), from the currencies master. */
    private int baseScale(Long companyId) {
        String base = jdbc.query("SELECT base_currency FROM companies WHERE id = ?",
                rs -> rs.next() ? rs.getString(1) : null, companyId);
        return minorUnits.of(base);
    }
}
