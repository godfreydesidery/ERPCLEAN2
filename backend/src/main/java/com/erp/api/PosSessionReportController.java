package com.erp.api;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.modules.sales.domain.dto.PayoutSubtotalDto;
import com.erp.modules.sales.domain.dto.SessionReportDto;
import com.erp.modules.sales.domain.dto.SessionSearchRowDto;
import com.erp.modules.sales.domain.dto.TenderSubtotalDto;
import com.erp.modules.sales.domain.dto.ZReadBreakdownDto;
import com.erp.modules.sales.domain.dto.ZReadDto;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.service.PosSessionService;
import com.erp.modules.sales.service.SessionReportQuery;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Session Report (client request 2026-12-02): find a POS session and see everything that happened
 * in it — what was sold, how it was paid, which departments sold it, which waiters served it, the
 * cash, and the bills still open when it closed. Read-only.
 *
 * <p>Gated like the Z-read it is built on: {@code POS.SESSION.VIEW}; the download also needs
 * {@code REPORT.EXPORT}. Branch-limited readers see only their own branches' sessions.
 */
@RestController
@RequestMapping("/api/v1/pos/sessions")
public class PosSessionReportController {

    private final PosSessionService  sessionService;
    private final SessionReportQuery query;
    private final TabularExporter    exporter;
    private final ExportLetterhead   letterhead;

    public PosSessionReportController(PosSessionService sessionService, SessionReportQuery query,
                                      TabularExporter exporter, ExportLetterhead letterhead) {
        this.sessionService = sessionService;
        this.query          = query;
        this.exporter       = exporter;
        this.letterhead     = letterhead;
    }

    /**
     * Sessions open at any time between the two dates (newest first). {@code q} matches the session
     * number, the till or the cashier.
     */
    @GetMapping("/search")
    @PreAuthorize("@perm.has('POS.SESSION.VIEW')")
    public ApiResponse<List<SessionSearchRowDto>> search(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String tillUid,
            @RequestParam(required = false) PosSessionStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<SessionSearchRowDto> result = query.search(RequestContext.get().companyId(),
                new SessionReportQuery.Search(fromDate, toDate, branchUid, tillUid, status, q),
                page, size);
        return ApiResponse.ok(result.getContent(), PageMeta.from(result));
    }

    @GetMapping("/uid/{uid}/report")
    @PreAuthorize("@perm.scoped(#uid,'possession','POS.SESSION.VIEW')")
    public SessionReportDto report(@PathVariable String uid) {
        return sessionService.sessionReport(uid);
    }

    @GetMapping("/uid/{uid}/report/export")
    @PreAuthorize("@perm.scoped(#uid,'possession','POS.SESSION.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> export(@PathVariable String uid,
                                         @RequestParam(defaultValue = "PDF") ExportFormat format) {
        SessionReportDto report = sessionService.sessionReport(uid);
        Long companyId = RequestContext.get().companyId();
        ExportLetterhead.Letterhead head = letterhead.forCompany(companyId);
        return ExportLetterhead.download(exporter.export(
                sessionDocument(report, head, letterhead.now(companyId)), format));
    }

    // -------------------------------------------------------------------------
    // Export layout — the Flash report's shape: a label, an amount, a count, a note.
    // -------------------------------------------------------------------------

    /** The session report as a document. Package-visible for the layout test. */
    static TabularRenderModel sessionDocument(SessionReportDto r, ExportLetterhead.Letterhead head,
                                              ZonedDateTime now) {
        ReportCompanyHeaderDto company = head != null ? head.company() : null;
        ZReadDto z = r.zRead();
        ZReadBreakdownDto b = z.breakdown();

        List<String> header = new ArrayList<>(ExportLetterhead.companyLines(company));
        header.add("Session: " + text(r.sessionNumber()) + "    Status: " + r.status()
                + (r.provisional() ? " (provisional - not reconciled yet)" : ""));
        header.add("Branch: " + text(r.branchName()) + "    Till: " + text(r.tillName())
                + "    Cashier: " + text(r.cashierName()));
        header.add("Opened: " + stamp(r.openedAt(), now) + "    Closed: " + stamp(r.closedAt(), now)
                + (r.reconciledAt() != null ? "    Reconciled: " + stamp(r.reconciledAt(), now) : ""));

        // The service withholds an unsettled shift's takings from someone who counts blind; say so
        // instead of printing empty sections that read as "no sales".
        boolean hidden = z.totalSalesAmount() == null;

        List<List<String>> rows = new ArrayList<>();
        section(rows, "SUMMARY", true);
        if (hidden) {
            rows.add(List.of("Sales", "", String.valueOf(z.invoiceCount()),
                    "sales; amounts are hidden until the till is reconciled"));
        } else if (b != null) {
            rows.add(row("Gross sales", b.grossSalesAmount(), null, ""));
            rows.add(row("Discounts", b.discountAmount(), null, ""));
            rows.add(row("Net sales", b.netSalesAmount(), b.transactionCount(), "sales"));
            rows.add(row("VAT included", b.vatAmount(), null, ""));
            // G-29 / POS-G18: the shift's reversals, counted — not in the sales above.
            rows.add(row("Voided sales", b.voidAmount(), b.voidCount(), "voids"));
            rows.add(row("Returns refunded", b.returnAmount(), b.returnCount(), "returns"));
        } else {
            rows.add(row("Sales", z.totalSalesAmount(), z.invoiceCount(), "sales"));
        }

        if (!hidden) {
            section(rows, "PAYMENT TYPES", false);
        }
        for (TenderSubtotalDto t : z.tenderSubtotals()) {
            rows.add(row(label(t.tenderType() == null ? null : t.tenderType().name()), t.amount(),
                    null, ""));
        }

        section(rows, "CASH", false);
        rows.add(row("Opening float", z.openingFloatAmount(), null, ""));
        if (z.topUpTotal() != null && z.topUpTotal().signum() != 0) {
            rows.add(row("Added from the safe", z.topUpTotal(), null, ""));
        }
        if (!hidden) {
            rows.add(row("Cash taken", z.cashTenderAmount(), null, ""));
        }
        BigDecimal cashTips = tip(z, TenderType.CASH);
        if (cashTips.signum() != 0) {
            rows.add(row("Tips in cash", cashTips, null, ""));
        }
        if (z.deposits() != null && z.deposits().takenBy(TenderType.CASH).signum() != 0) {
            rows.add(row("Booking deposits in cash", z.deposits().takenBy(TenderType.CASH), null, ""));
        }
        rows.add(row("Paid out of the drawer", z.totalPayoutsNetAmount(), null, ""));
        if (!hidden) {
            rows.add(row("Expected in the drawer", z.expectedCashAmount(), null, ""));
        }
        rows.add(List.of("Counted", ExportLetterhead.fmtAmt(z.countedCashAmount()), "",
                z.countedCashAmount() == null ? "not counted yet" : ""));
        if (!hidden) {
            rows.add(row("Variance", z.varianceAmount(), null, ""));
        }
        // ADR-0076 D-6: offline sales that reached the server after the shift closed were posted
        // into it; their cash was already counted, so it explains part of the over/short.
        if (r.lateSyncedSales() != null) {
            rows.add(row("Late synced sales (cash)", r.lateSyncedSales().cashAmount(),
                    r.lateSyncedSales().count(), "sales"));
            rows.add(row("Variance after late sales",
                    r.lateSyncedSales().adjustedVarianceAmount(), null, ""));
        }
        for (PayoutSubtotalDto p : z.payoutSubtotals()) {
            if (p.count() != null && p.count() > 0) {
                rows.add(row("  " + label(p.payoutType().name()), p.amount(), p.count(), ""));
            }
        }

        if (b != null) {
            section(rows, "DEPARTMENTS", false);
            for (ZReadBreakdownDto.Line l : b.departments()) {
                rows.add(row(l.name(), l.amount(), l.count(), "sales"));
            }
            section(rows, "CATEGORIES", false);
            for (ZReadBreakdownDto.Line l : b.categories()) {
                rows.add(row(l.name(), l.amount(), l.count(), "sales"));
            }
        }

        if (!hidden) {
            section(rows, "WAITERS", false);
        }
        for (SessionReportDto.Waiter w : r.waiters()) {
            List<String> notes = new ArrayList<>();
            notes.add("average " + ExportLetterhead.fmtAmt(w.averageBill()));
            if (w.guests() > 0) {
                notes.add(w.guests() + " guests");
            }
            if (w.complimentary() != null && w.complimentary().signum() != 0) {
                notes.add("complimentary " + ExportLetterhead.fmtAmt(w.complimentary()));
            }
            if (w.voidedItems() != null && w.voidedItems().signum() != 0) {
                notes.add(qty(w.voidedItems()) + " items voided");
            }
            rows.add(row(w.name(), w.amount(), w.bills(), "bills; " + String.join(", ", notes)));
        }

        if (!hidden) {
            section(rows, "ITEMS SOLD", false);
        }
        for (SessionReportDto.Item i : r.items()) {
            rows.add(List.of(text(i.productCode()) + "  " + text(i.productName()),
                    ExportLetterhead.fmtAmt(i.amount()), qty(i.quantity()), text(i.unitName())));
        }

        SessionReportDto.OpenBills ob = r.openBills();
        section(rows, r.closedAt() != null ? "BILLS STILL OPEN AT CLOSE" : "BILLS OPEN NOW", false);
        if (ob == null || ob.count() == 0) {
            rows.add(List.of("None", "", "", ""));
        } else {
            for (SessionReportDto.OpenBill o : ob.bills()) {
                String what = text(o.orderNumber())
                        + (o.table() != null ? "  " + o.table() : "")
                        + (o.waiter() != null ? "  " + o.waiter() : "");
                rows.add(List.of(what, ExportLetterhead.fmtAmt(o.billedAmount()), "",
                        "BILLED".equals(o.state()) ? "bill printed"
                                : "open since " + stamp(o.openedAt(), now)));
            }
            rows.add(List.of("Total open bills", ExportLetterhead.fmtAmt(ob.billedAmount()),
                    String.valueOf(ob.count()), "not in this session's sales"));
        }

        List<String> footer = new ArrayList<>();
        footer.add("A sale belongs to the session in which it was paid. Items, departments and"
                + " waiters are net of item returns in the session.");
        footer.add(ExportLetterhead.printFootprint(company, now));
        return new TabularRenderModel("Session Report", header, ExportLetterhead.generatedAt(now),
                List.of(new Column("", Align.LEFT), new Column("Amount", Align.RIGHT),
                        new Column("Count", Align.RIGHT), new Column("", Align.LEFT)),
                rows, null, footer, head != null ? head.logoDataUri() : null);
    }

    private static BigDecimal tip(ZReadDto z, TenderType tender) {
        return z.tips() == null ? BigDecimal.ZERO : z.tips().stream()
                .filter(t -> t.tenderType() == tender).map(TenderSubtotalDto::amount)
                .findFirst().orElse(BigDecimal.ZERO);
    }

    private static List<String> row(String label, BigDecimal amount, Long count, String unit) {
        return List.of(text(label), ExportLetterhead.fmtAmt(amount),
                count == null ? "" : String.valueOf(count), count == null ? "" : text(unit));
    }

    private static void section(List<List<String>> rows, String title, boolean first) {
        if (!first) {
            rows.add(List.of("", "", "", ""));
        }
        rows.add(List.of(title, "", "", ""));
    }

    /** CASH -> Cash, MOBILE_MONEY -> Mobile money, PAID_OUT -> Paid out. */
    static String label(String code) {
        if (code == null || code.isBlank()) {
            return "";
        }
        String s = code.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String text(String s) {
        return s != null ? s : "";
    }

    private static String qty(BigDecimal v) {
        return v != null ? v.stripTrailingZeros().toPlainString() : "";
    }

    /** An ISO instant in the company's zone, as printed dates read; blank when absent. */
    private static String stamp(String iso, ZonedDateTime now) {
        if (iso == null || iso.isBlank()) {
            return "-";
        }
        ZonedDateTime z = Instant.parse(iso).atZone(now.getZone());
        return z.format(ExportLetterhead.DATE_FMT) + " " + z.format(ExportLetterhead.TIME_FMT);
    }
}
