package com.erp.api;

import static com.erp.api.ExportLetterhead.fmtAmt;
import static com.erp.api.ExportLetterhead.fmtAmtOrBlank;
import static com.erp.api.ExportLetterhead.nullToEmpty;

import com.erp.modules.ap.domain.dto.ApReconciliationDto;
import com.erp.modules.ap.domain.dto.ApUnconvertedAmountDto;
import com.erp.modules.ar.domain.dto.ArReconciliationDto;
import com.erp.modules.ar.domain.dto.ArUnconvertedAmountDto;
import com.erp.modules.bi.domain.dto.AuditPackDto;
import com.erp.modules.bi.domain.dto.AuditPackSectionDto;
import com.erp.modules.bi.domain.enums.AuditPackSection;
import com.erp.modules.bi.service.AuditPackService;
import com.erp.modules.fixedassets.domain.dto.FixedAssetReconciliationDto;
import com.erp.modules.gl.domain.dto.GlPostingExceptionDto;
import com.erp.modules.gl.domain.dto.TrialBalanceRangeDto;
import com.erp.modules.hr.domain.dto.PayrollGlReconLineDto;
import com.erp.modules.hr.domain.dto.PayrollGlReconRunDto;
import com.erp.modules.hr.domain.dto.PayrollGlReconciliationDto;
import com.erp.modules.hr.domain.dto.PayrollLiabilityRollForwardDto;
import com.erp.modules.reporting.export.ExportResult;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.modules.reporting.export.TabularXlsxRenderer;
import com.erp.modules.reporting.export.TabularXlsxRenderer.NamedSheet;
import com.erp.modules.stock.domain.dto.StockValuationReconDto;
import com.erp.modules.stock.domain.dto.StockValuationReportDto;
import com.erp.modules.stock.domain.dto.StockValuationRowDto;
import com.erp.platform.security.PermissionChecks;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The audit pack (G-59, PF-12): one Excel workbook for a period holding the trial balance, the
 * journal day book, the AR and AP control reconciliations (as at the period end), the fixed-asset
 * reconciliation, inventory valuation against the GL, the payroll-to-GL reconciliation and the
 * posting-exception list — every figure from the module's own existing read, all of them read in
 * one snapshot of the books. A Contents sheet says what each sheet is based on and which sections
 * were left out, and why.
 *
 * <p>Gate: {@code GL.VIEW} + {@code REPORT.EXPORT} (the trial-balance / day-book export gate).
 * Each further section is included only when the caller ALSO holds that section's own screen
 * permission ({@link AuditPackSection#requiredPermissions()}) — a pack never discloses a figure the
 * caller could not already open on screen. Read-only.
 */
@RestController
@RequestMapping("/api/v1/gl/audit-pack")
public class AuditPackController {

    private static final String MIME_XLSX =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final AuditPackService    service;
    private final TabularXlsxRenderer xlsx;
    private final ExportLetterhead    letterhead;
    private final PermissionChecks    perm;

    public AuditPackController(AuditPackService service, TabularXlsxRenderer xlsx,
                               ExportLetterhead letterhead, PermissionChecks perm) {
        this.service    = service;
        this.xlsx       = xlsx;
        this.letterhead = letterhead;
        this.perm       = perm;
    }

    @GetMapping("/export")
    @PreAuthorize("@perm.has('GL.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> export(
            @RequestParam Long companyId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Set<AuditPackSection> allowed = EnumSet.noneOf(AuditPackSection.class);
        for (AuditPackSection s : AuditPackSection.values()) {
            if (s.requiredPermissions().stream().allMatch(perm::has)) {
                allowed.add(s);
            }
        }
        AuditPackDto pack = service.assemble(companyId, from, to, allowed);
        ExportLetterhead.Letterhead head = letterhead.forCompany(companyId);
        ZonedDateTime now = letterhead.now(companyId);
        byte[] bytes = xlsx.renderWorkbook(sheets(pack, head, now));
        return ExportLetterhead.download(new ExportResult(bytes, MIME_XLSX,
                "audit-pack-" + from + "-to-" + to + ".xlsx"));
    }

    // -------------------------------------------------------------------------
    // Sheets
    // -------------------------------------------------------------------------

    static List<NamedSheet> sheets(AuditPackDto pack, ExportLetterhead.Letterhead head,
                                   ZonedDateTime now) {
        List<String> company = ExportLetterhead.companyLines(head != null ? head.company() : null);
        String generated = ExportLetterhead.generatedAt(now);
        List<NamedSheet> out = new ArrayList<>();
        out.add(new NamedSheet("Contents", contents(pack, company, generated)));
        if (pack.trialBalance() != null) {
            out.add(new NamedSheet("Trial Balance", trialBalance(pack.trialBalance(), company,
                    generated)));
        }
        if (pack.dayBook() != null) {
            out.add(new NamedSheet("Journal Day Book", JournalController.flattenDayBook(
                    pack.dayBook(), pack.fromDate(), pack.toDate(), head, now)));
        }
        if (pack.arReconciliation() != null) {
            out.add(new NamedSheet("AR Reconciliation", ar(pack.arReconciliation(), company,
                    generated)));
        }
        if (pack.apReconciliation() != null) {
            out.add(new NamedSheet("AP Reconciliation", ap(pack.apReconciliation(), company,
                    generated)));
        }
        if (pack.fixedAssetReconciliation() != null) {
            out.add(new NamedSheet("Fixed Assets", fixedAssets(pack.fixedAssetReconciliation(),
                    company, generated)));
        }
        if (pack.inventoryValuation() != null) {
            out.add(new NamedSheet("Inventory Valuation", inventory(pack.inventoryValuation(),
                    company, generated)));
        }
        if (pack.payrollReconciliation() != null) {
            out.add(new NamedSheet("Payroll to GL", payrollRuns(pack.payrollReconciliation(),
                    company, generated)));
            out.add(new NamedSheet("Payroll Liabilities", payrollLiabilities(
                    pack.payrollReconciliation(), company, generated)));
        }
        if (pack.postingExceptions() != null) {
            out.add(new NamedSheet("Posting Exceptions", postingExceptions(
                    pack.postingExceptions(), pack.postingExceptionsTruncated(), pack.fromDate(),
                    pack.toDate(), company, generated)));
        }
        return out;
    }

    private static List<String> header(List<String> company, String... lines) {
        List<String> out = new ArrayList<>(company);
        out.addAll(List.of(lines));
        return out;
    }

    private static TabularRenderModel contents(AuditPackDto pack, List<String> company,
                                               String generated) {
        List<Column> columns = List.of(
                new Column("Section", Align.LEFT),
                new Column("Included", Align.LEFT),
                new Column("Basis / note", Align.LEFT));
        List<List<String>> rows = new ArrayList<>();
        for (AuditPackSectionDto s : pack.sections()) {
            rows.add(List.of(s.title(), s.included() ? "Yes" : "No", nullToEmpty(s.note())));
        }
        return new TabularRenderModel("Audit Pack", header(company,
                "Period: " + pack.fromDate() + " to " + pack.toDate(),
                "Every sheet was read from the same snapshot of the books, taken when this file"
                        + " was generated."),
                generated, columns, rows, null);
    }

    private static TabularRenderModel trialBalance(TrialBalanceRangeDto tb, List<String> company,
                                                   String generated) {
        List<Column> columns = List.of(
                new Column("Code", Align.LEFT),
                new Column("Account Name", Align.LEFT),
                new Column("Type", Align.LEFT),
                new Column("Opening Debit", Align.RIGHT),
                new Column("Opening Credit", Align.RIGHT),
                new Column("Movement Debit", Align.RIGHT),
                new Column("Movement Credit", Align.RIGHT),
                new Column("Closing Debit", Align.RIGHT),
                new Column("Closing Credit", Align.RIGHT));
        List<List<String>> rows = new ArrayList<>();
        for (TrialBalanceRangeDto.Row r : tb.rows()) {
            rows.add(List.of(nullToEmpty(r.accountCode()), nullToEmpty(r.accountName()),
                    r.accountType() != null ? r.accountType().name() : "",
                    fmtAmtOrBlank(r.openingDebit()), fmtAmtOrBlank(r.openingCredit()),
                    fmtAmtOrBlank(r.movementDebit()), fmtAmtOrBlank(r.movementCredit()),
                    fmtAmtOrBlank(r.closingDebit()), fmtAmtOrBlank(r.closingCredit())));
        }
        BigDecimal out = nz(tb.closingDebit()).subtract(nz(tb.closingCredit()));
        return new TabularRenderModel("Trial Balance", header(company,
                "Period: " + nullToEmpty(tb.periodLabel()),
                "Currency: " + nullToEmpty(tb.baseCurrency()),
                out.signum() == 0
                        ? "Balanced: total closing debits equal total closing credits."
                        : "OUT OF BALANCE by " + fmtAmt(out.abs()) + "."),
                generated, columns, rows,
                List.of("", "TOTAL", "", fmtAmt(tb.openingDebit()), fmtAmt(tb.openingCredit()),
                        fmtAmt(tb.movementDebit()), fmtAmt(tb.movementCredit()),
                        fmtAmt(tb.closingDebit()), fmtAmt(tb.closingCredit())));
    }

    private static final List<Column> ITEM_AMOUNT = List.of(
            new Column("Item", Align.LEFT), new Column("Amount", Align.RIGHT));

    private static TabularRenderModel ar(ArReconciliationDto r, List<String> company,
                                         String generated) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("Customer sub-ledger total", fmtAmt(r.subLedgerTotal())));
        rows.add(List.of("AR control account balance", fmtAmt(r.glControlBalance())));
        rows.add(List.of("Difference (sub-ledger less GL)", fmtAmt(r.difference())));
        List<String> footer = new ArrayList<>();
        for (ArUnconvertedAmountDto u : r.unconverted()) {
            footer.add("Not in the comparison (no reliable exchange rate): " + u.currency() + " "
                    + fmtAmt(u.amount()));
        }
        return new TabularRenderModel("AR Control Reconciliation", header(company,
                "As at: " + r.asAt(), "Currency: " + nullToEmpty(r.currency()),
                verdict(r.difference())), generated, ITEM_AMOUNT, rows, null, footer);
    }

    private static TabularRenderModel ap(ApReconciliationDto r, List<String> company,
                                         String generated) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("Supplier sub-ledger total", fmtAmt(r.subLedgerTotal())));
        rows.add(List.of("AP control account balance", fmtAmt(r.glControlBalance())));
        rows.add(List.of("Difference (sub-ledger less GL)", fmtAmt(r.difference())));
        List<String> footer = new ArrayList<>();
        for (ApUnconvertedAmountDto u : r.unconverted()) {
            footer.add("Not in the comparison (no reliable exchange rate): " + u.currency() + " "
                    + fmtAmt(u.amount()));
        }
        return new TabularRenderModel("AP Control Reconciliation", header(company,
                "As at: " + r.asAt(), "Currency: " + nullToEmpty(r.currency()),
                verdict(r.difference())), generated, ITEM_AMOUNT, rows, null, footer);
    }

    private static TabularRenderModel fixedAssets(FixedAssetReconciliationDto r,
                                                  List<String> company, String generated) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("Register: cost of assets in service", fmtAmt(r.registerCostSum())));
        rows.add(List.of("GL: fixed assets account", fmtAmt(r.glCostBalance())));
        rows.add(List.of("Cost difference",
                fmtAmt(nz(r.registerCostSum()).subtract(nz(r.glCostBalance())))));
        rows.add(List.of("Register: accumulated depreciation", fmtAmt(r.registerAccumDepSum())));
        rows.add(List.of("GL: accumulated depreciation account", fmtAmt(r.glAccumDepBalance())));
        rows.add(List.of("Accumulated depreciation difference",
                fmtAmt(nz(r.registerAccumDepSum()).subtract(nz(r.glAccumDepBalance())))));
        return new TabularRenderModel("Fixed Asset Reconciliation", header(company,
                "Current figures: the asset register has no as-at date.",
                "Cost: " + (r.costTies() ? "ties to the GL." : "DOES NOT tie to the GL."),
                "Accumulated depreciation: "
                        + (r.accumDepTies() ? "ties to the GL." : "DOES NOT tie to the GL.")),
                generated, ITEM_AMOUNT, rows, null);
    }

    private static TabularRenderModel inventory(StockValuationReportDto v, List<String> company,
                                                String generated) {
        List<Column> columns = List.of(
                new Column("Code", Align.LEFT),
                new Column("Product", Align.LEFT),
                new Column("Quantity", Align.RIGHT),
                new Column("Average Cost", Align.RIGHT),
                new Column("Value", Align.RIGHT));
        List<List<String>> rows = new ArrayList<>();
        for (StockValuationRowDto r : v.rows()) {
            rows.add(List.of(nullToEmpty(r.productCode()), nullToEmpty(r.productName()),
                    plain(r.quantity()), fmtAmt(r.avgCost()), fmtAmt(r.value())));
        }
        StockValuationReconDto recon = v.recon();
        List<String> head = header(company,
                "Current figures: stock is valued at today's on-hand cost.",
                "Currency: " + nullToEmpty(v.currency()));
        if (recon != null) {
            head.add("Stock ledger total: " + fmtAmt(recon.computed()));
            head.add("GL inventory balance: "
                    + (recon.expected() != null ? fmtAmt(recon.expected()) : "not checked"));
            if (recon.difference() != null) {
                head.add("Difference: " + fmtAmt(recon.difference()));
            }
            head.add(nullToEmpty(recon.message()));
        }
        return new TabularRenderModel("Inventory Valuation vs GL", head, generated, columns, rows,
                List.of("", "TOTAL", "", "", fmtAmt(v.totalValue())));
    }

    private static TabularRenderModel payrollRuns(PayrollGlReconciliationDto p,
                                                  List<String> company, String generated) {
        List<Column> columns = List.of(
                new Column("Run", Align.LEFT),
                new Column("Pay Date", Align.LEFT),
                new Column("Status", Align.LEFT),
                new Column("Item", Align.LEFT),
                new Column("Side", Align.LEFT),
                new Column("Account Code", Align.LEFT),
                new Column("Account Name", Align.LEFT),
                new Column("Payroll", Align.RIGHT),
                new Column("GL", Align.RIGHT),
                new Column("Difference", Align.RIGHT));
        List<List<String>> rows = new ArrayList<>();
        List<String> footer = new ArrayList<>();
        for (PayrollGlReconRunDto run : p.runs()) {
            String status = run.status() != null ? run.status().name() : "";
            if (run.lines().isEmpty()) {
                rows.add(List.of(nullToEmpty(run.runNumber()), String.valueOf(run.payDate()),
                        status, "(nothing posted or expected)", "", "", "", "", "", ""));
            }
            for (PayrollGlReconLineDto l : run.lines()) {
                rows.add(List.of(nullToEmpty(run.runNumber()), String.valueOf(run.payDate()),
                        status, nullToEmpty(l.label()), nullToEmpty(l.side()),
                        l.accountId() != null ? nullToEmpty(l.accountCode()) : "(not set up)",
                        nullToEmpty(l.accountName()), fmtAmt(l.payrollAmount()),
                        fmtAmt(l.glAmount()), fmtAmt(l.difference())));
            }
            if (run.note() != null) {
                footer.add(run.runNumber() + ": " + run.note());
            }
        }
        if (p.pendingRunCount() > 0) {
            footer.add(p.pendingRunCount() + " payroll run(s) in this period are not posted yet and"
                    + " are not listed.");
        }
        return new TabularRenderModel("Payroll to GL Reconciliation", header(company,
                "Pay dates from " + p.fromDate() + " to " + p.toDate(),
                "Currency: " + nullToEmpty(p.currency()),
                "Compared on the accounts set up under Posting Accounts today.",
                p.runsWithDifferences() == 0
                        ? "Every listed run ties to the ledger."
                        : p.runsWithDifferences() + " run(s) do not tie to the ledger."),
                generated, columns, rows, null, footer);
    }

    private static TabularRenderModel payrollLiabilities(PayrollGlReconciliationDto p,
                                                         List<String> company, String generated) {
        List<Column> columns = List.of(
                new Column("Liability", Align.LEFT),
                new Column("Account Code", Align.LEFT),
                new Column("Account Name", Align.LEFT),
                new Column("Opening", Align.RIGHT),
                new Column("Payroll Postings", Align.RIGHT),
                new Column("Other Movements", Align.RIGHT),
                new Column("Closing", Align.RIGHT));
        List<List<String>> rows = new ArrayList<>();
        for (PayrollLiabilityRollForwardDto l : p.liabilities()) {
            rows.add(List.of(nullToEmpty(l.label()), nullToEmpty(l.accountCode()),
                    nullToEmpty(l.accountName()), fmtAmt(l.openingBalance()),
                    fmtAmt(l.payrollPostings()), fmtAmt(l.otherMovements()),
                    fmtAmt(l.closingBalance())));
        }
        return new TabularRenderModel("Payroll Liability Accounts", header(company,
                "From " + p.fromDate() + " to " + p.toDate()
                        + ". Credit balances are positive (still owed).",
                "Other movements are statutory payments, wage payouts and manual journals."),
                generated, columns, rows, null);
    }

    private static TabularRenderModel postingExceptions(List<GlPostingExceptionDto> list,
                                                        boolean truncated, LocalDate from,
                                                        LocalDate to, List<String> company,
                                                        String generated) {
        List<Column> columns = List.of(
                new Column("Posting Date", Align.LEFT),
                new Column("Kind", Align.LEFT),
                new Column("Source", Align.LEFT),
                new Column("Document", Align.LEFT),
                new Column("Amount", Align.RIGHT),
                new Column("Reason", Align.LEFT),
                new Column("Status", Align.LEFT),
                new Column("Outcome", Align.LEFT),
                new Column("Journal", Align.LEFT));
        List<List<String>> rows = new ArrayList<>();
        for (GlPostingExceptionDto e : list) {
            rows.add(List.of(e.postingDate() != null ? e.postingDate().toString() : "",
                    nullToEmpty(e.kind()), nullToEmpty(e.sourceType()),
                    e.documentNumber() != null ? e.documentNumber() : nullToEmpty(e.sourceRef()),
                    fmtAmt(e.amount()), nullToEmpty(e.reason()), nullToEmpty(e.status()),
                    nullToEmpty(e.outcome()), nullToEmpty(e.batchNumber())));
        }
        List<String> head = header(company, "Postings attempted from " + from + " to " + to,
                list.isEmpty() ? "No automatic posting failed in this period." : list.size()
                        + " failed posting(s), open and resolved.");
        if (truncated) {
            head.add("Only the first " + list.size() + " are listed.");
        }
        return new TabularRenderModel("Posting Exceptions", head, generated, columns, rows, null);
    }

    /** Decided at the 2 dp money is posted at, as the on-screen badge is. */
    private static String verdict(BigDecimal difference) {
        return difference != null
                && difference.setScale(2, java.math.RoundingMode.HALF_UP).signum() == 0
                ? "Reconciled: the sub-ledger agrees with the control account."
                : "NOT reconciled: out by " + fmtAmt(difference != null ? difference.abs() : null)
                        + ".";
    }

    private static String plain(BigDecimal v) {
        return v != null ? v.stripTrailingZeros().toPlainString() : "";
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}
