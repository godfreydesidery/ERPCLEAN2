package com.erp.modules.tax.service;

import com.erp.modules.tax.domain.dto.VatGlTieOutDto;
import com.erp.modules.tax.domain.dto.VatGlTieOutDto.Item;
import com.erp.modules.tax.domain.dto.VatGlTieOutDto.Side;
import com.erp.modules.tax.domain.dto.VatPriorPeriodDto.Line;
import com.erp.modules.tax.domain.entity.VatReturn;
import com.erp.modules.tax.repository.VatReturnRepository;
import com.erp.platform.common.repository.Lookups;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.sql.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * G-20 / INT-G18 — ties a VAT return to the ledger (BR-VAT-08: the period's output VAT equals the
 * period's VAT Payable movement, its input VAT the period's VAT Input movement). Read-only.
 *
 * <p>For each side: the return's figure, the control account's movement for postings dated in the
 * period (the VAT filing settlements excluded — they clear the accounts), the difference, and the
 * items that explain it where they can be derived:
 * <ul>
 *   <li>prior-period documents carried on this return — their ledger posting is in their own month;</li>
 *   <li>documents dated in this period but entered after the return was filed — in the ledger here,
 *       on a later return;</li>
 *   <li>journals on the control account from a source that is not a VAT document (a manual journal,
 *       an opening balance, a year-end entry) — in the ledger, on no return.</li>
 * </ul>
 * Whatever is left is "unexplained" — typically a document whose ledger posting failed (see the GL
 * posting exceptions) or, on a DRAFT, documents entered since the last recompute.
 *
 * <p>Scalar SQL on the GL tables, as {@link VatReturnComputationReader} already reads them (ADR-0017
 * D-10: the tax module imports no GL entity for reads). Every query is company-scoped.
 */
@Component
@Transactional(readOnly = true)
public class VatGlTieOutQuery {

    /** Sources whose VAT-Payable postings ARE the return's output documents. */
    static final List<String> OUTPUT_SOURCES = List.of("SALES", "SALES_REVERSAL", "AR_CREDIT_NOTE");
    /** Sources whose VAT-Input postings ARE the return's input documents. */
    static final List<String> INPUT_SOURCES  = List.of("AP_BILL", "AP_DEBIT_NOTE", "CASH_DIRECT");

    private static final int MAX_OTHER_ENTRIES = 200;

    private final VatReturnRepository returns;
    private final VatPriorPeriodQuery priorPeriod;
    private final JdbcTemplate        jdbc;
    private final ScopeGuard          scopeGuard;

    public VatGlTieOutQuery(VatReturnRepository returns, VatPriorPeriodQuery priorPeriod,
                            JdbcTemplate jdbc, ScopeGuard scopeGuard) {
        this.returns     = returns;
        this.priorPeriod = priorPeriod;
        this.jdbc        = jdbc;
        this.scopeGuard  = scopeGuard;
    }

    public VatGlTieOutDto forReturn(String vatReturnUid) {
        VatReturn r = Lookups.orNotFound(returns.findByUid(vatReturnUid), "VatReturn", vatReturnUid);
        // Scope from the LOADED return, never a caller parameter.
        scopeGuard.assertCanActIn(RequestContext.get(), r.getCompanyId());

        List<Line> carried = priorPeriod.carried(r).lines();
        List<Line> late    = priorPeriod.enteredAfterFiling(r);

        Side output = side(r, "VAT_PAYABLE", true, OUTPUT_SOURCES, r.getOutputVat(), carried, late);
        Side input  = side(r, "VAT_INPUT", false, INPUT_SOURCES, r.getInputVat(), carried, late);
        return new VatGlTieOutDto(r.getReturnNumber(), r.getStatus(), r.getPeriodStart(),
                r.getPeriodEnd(), r.getUpdatedAt() != null ? r.getUpdatedAt() : r.getCreatedAt(),
                output, input);
    }

    // -------------------------------------------------------------------------

    /**
     * @param creditSide true for VAT Payable (movement = credits − debits), false for VAT Input
     *                   (debits − credits)
     */
    private Side side(VatReturn r, String configKey, boolean creditSide, List<String> docSources,
                      BigDecimal returnVat, List<Line> carried, List<Line> late) {
        Long companyId = r.getCompanyId();
        String sideName = creditSide ? "OUTPUT" : "INPUT";
        Map<String, Object> account = jdbc.query("""
                SELECT a.id, a.account_code, a.name FROM gl_configs g
                JOIN chart_of_accounts a ON a.id = g.account_id AND a.company_id = g.company_id
                WHERE g.company_id = ? AND g.config_key = ?
                """, rs -> rs.next()
                        ? Map.<String, Object>of("id", rs.getLong(1),
                                "code", rs.getString(2), "name", rs.getString(3))
                        : null,
                companyId, configKey);
        BigDecimal rv = orZero(returnVat);
        if (account == null) {
            // No control account mapped: nothing in the ledger to tie to.
            return new Side(null, null, rv, BigDecimal.ZERO, rv, List.of(), rv);
        }
        Long accountId = (Long) account.get("id");
        String sign = creditSide ? "jl.credit_amount - jl.debit_amount"
                                 : "jl.debit_amount - jl.credit_amount";
        Date from = Date.valueOf(r.getPeriodStart());
        Date to   = Date.valueOf(r.getPeriodEnd());

        BigDecimal gl = jdbc.queryForObject("""
                SELECT COALESCE(SUM(%s), 0)
                FROM journal_lines jl
                JOIN journal_entries je ON je.id = jl.entry_id
                WHERE je.company_id = ? AND jl.account_id = ?
                  AND je.posting_date BETWEEN ? AND ?
                  AND je.source_type <> 'VAT_RETURN'
                """.formatted(sign), BigDecimal.class, companyId, accountId, from, to);
        gl = orZero(gl);

        List<Item> items = new ArrayList<>();
        for (Line l : carried) {
            if (sideName.equals(l.side()) && l.vat().signum() != 0) {
                items.add(new Item("PRIOR_PERIOD_ON_RETURN", l.originalDate(), l.documentNumber(),
                        describe(l), null, l.vat()));
            }
        }
        for (Line l : late) {
            if (sideName.equals(l.side()) && l.vat().signum() != 0) {
                items.add(new Item("ENTERED_AFTER_FILING", l.originalDate(), l.documentNumber(),
                        describe(l), null, l.vat().negate()));
            }
        }
        // Journals on the control account from non-document sources: in the ledger, on no return.
        String placeholders = String.join(",", docSources.stream().map(s -> "?").toList());
        List<Object> args = new ArrayList<>(List.of(companyId, accountId, from, to));
        args.addAll(docSources);
        items.addAll(jdbc.query("""
                SELECT je.uid, je.posting_date, je.description, b.batch_number,
                       SUM(%s) AS amount
                FROM journal_lines jl
                JOIN journal_entries je ON je.id = jl.entry_id
                LEFT JOIN journal_batches b ON b.id = je.batch_id AND b.company_id = je.company_id
                WHERE je.company_id = ? AND jl.account_id = ?
                  AND je.posting_date BETWEEN ? AND ?
                  AND je.source_type <> 'VAT_RETURN'
                  AND je.source_type NOT IN (%s)
                GROUP BY je.uid, je.posting_date, je.description, b.batch_number
                HAVING SUM(%s) <> 0
                ORDER BY je.posting_date, b.batch_number
                LIMIT %d
                """.formatted(sign, placeholders, sign, MAX_OTHER_ENTRIES),
                (rs, n) -> new Item("OTHER_GL_ENTRY",
                        rs.getDate("posting_date").toLocalDate(),
                        rs.getString("batch_number"),
                        rs.getString("description"),
                        rs.getString("uid"),
                        orZero(rs.getBigDecimal("amount")).negate()),
                args.toArray()));

        BigDecimal difference = rv.subtract(gl);
        BigDecimal explained = items.stream().map(Item::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Side((String) account.get("code"), (String) account.get("name"), rv, gl,
                difference, items, difference.subtract(explained));
    }

    private static String describe(Line l) {
        String type = switch (l.documentType()) {
            case "INVOICE"      -> "Invoice";
            case "CREDIT_NOTE"  -> "Credit note";
            case "BILL"         -> "Supplier bill";
            case "DEBIT_NOTE"   -> "Debit note";
            case "CASH_EXPENSE" -> "Cash expense";
            default             -> l.documentType();
        };
        return l.partyName() != null && !l.partyName().isBlank()
                ? type + " — " + l.partyName() : type;
    }

    private static BigDecimal orZero(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}
