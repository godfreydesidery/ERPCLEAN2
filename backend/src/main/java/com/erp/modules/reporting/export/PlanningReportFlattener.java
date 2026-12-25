package com.erp.modules.reporting.export;

import static com.erp.modules.reporting.export.ReportExportFormat.amount;
import static com.erp.modules.reporting.export.ReportExportFormat.percent;
import static com.erp.modules.reporting.export.ReportExportFormat.text;

import com.erp.modules.reporting.domain.dto.BalanceSheetDto;
import com.erp.modules.reporting.domain.dto.BranchComparisonDto;
import com.erp.modules.reporting.domain.dto.BranchPnlColumnDto;
import com.erp.modules.reporting.domain.dto.CashForecastDto;
import com.erp.modules.reporting.domain.dto.CashForecastInputDto;
import com.erp.modules.reporting.domain.dto.CashForecastWeekDto;
import com.erp.modules.reporting.domain.dto.ManagementPackDto;
import com.erp.modules.reporting.domain.dto.PackAgeingRowDto;
import com.erp.modules.reporting.domain.dto.PackPnlLineDto;
import com.erp.modules.reporting.domain.dto.PackTopProductDto;
import com.erp.modules.reporting.domain.dto.StatementLineDto;
import com.erp.modules.reporting.domain.dto.StatementSectionDto;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Flattens the owner planning reports (G-60) — branch comparison, cash forecast and the
 * management-accounts pack — to {@link TabularRenderModel}s for the existing PDF / XLSX / CSV
 * renderers. Cells are formatted here; an unknown figure prints blank, never 0.00.
 */
@Component
public class PlanningReportFlattener {

    static final String ESTIMATE_LINE =
            "ESTIMATE — built only from what is in the system today; see the inputs below.";

    // =========================================================================
    // Branch comparison
    // =========================================================================

    public TabularRenderModel flatten(BranchComparisonDto dto) {
        return branchModel("Branch P&L comparison", dto, headerLines(
                dto.header().companyName(), "Period " + dto.header().periodLabel(),
                dto.header().branchLabel(), dto.header().currency()));
    }

    private TabularRenderModel branchModel(String title, BranchComparisonDto dto,
                                           List<String> headerLines) {
        List<Column> columns = List.of(
                new Column("Branch", Align.LEFT),
                new Column("Revenue", Align.RIGHT),
                new Column("Cost of sales", Align.RIGHT),
                new Column("Gross profit", Align.RIGHT),
                new Column("Gross margin", Align.RIGHT),
                new Column("Operating expenses", Align.RIGHT),
                new Column("Net profit", Align.RIGHT),
                new Column("Share of revenue", Align.RIGHT));
        List<List<String>> rows = new ArrayList<>();
        for (BranchPnlColumnDto c : dto.columns()) {
            rows.add(branchCells(c));
        }
        return new TabularRenderModel(title, headerLines, dto.header().generatedAt().toString(),
                columns, rows, branchCells(dto.total()), dto.notes());
    }

    private static List<String> branchCells(BranchPnlColumnDto c) {
        return List.of(text(c.branchName()), amount(c.revenue()), amount(c.costOfSales()),
                amount(c.grossProfit()), percent(c.grossMarginPct()),
                amount(c.operatingExpenses()), amount(c.netProfit()),
                percent(c.revenueSharePct()));
    }

    // =========================================================================
    // Cash forecast
    // =========================================================================

    public TabularRenderModel flatten(CashForecastDto dto) {
        List<String> footer = new ArrayList<>();
        footer.add(ESTIMATE_LINE);
        footer.addAll(inputLines(dto));
        return forecastModel("Cash forecast (estimate)", dto, headerLines(
                dto.header().companyName(),
                dto.weeks() + " weeks from " + dto.startDate(),
                dto.header().branchLabel(), dto.header().currency()), footer);
    }

    private TabularRenderModel forecastModel(String title, CashForecastDto dto,
                                             List<String> headerLines, List<String> footer) {
        List<Column> columns = List.of(
                new Column("Week", Align.CENTER),
                new Column("From", Align.CENTER),
                new Column("To", Align.CENTER),
                new Column("Opening", Align.RIGHT),
                new Column("Customer receipts", Align.RIGHT),
                new Column("Standing orders", Align.RIGHT),
                new Column("Supplier payments", Align.RIGHT),
                new Column("Payroll", Align.RIGHT),
                new Column("Net", Align.RIGHT),
                new Column("Closing", Align.RIGHT));
        List<List<String>> rows = new ArrayList<>();
        BigDecimal ar = BigDecimal.ZERO;
        BigDecimal so = BigDecimal.ZERO;
        BigDecimal ap = BigDecimal.ZERO;
        BigDecimal pay = BigDecimal.ZERO;
        for (CashForecastWeekDto w : dto.weekRows()) {
            rows.add(List.of(String.valueOf(w.weekNo()), w.fromDate().toString(), w.toDate().toString(),
                    amount(w.openingBalance()), amount(w.customerReceipts()),
                    amount(w.standingOrderReceipts()), amount(w.supplierPayments()),
                    amount(w.payrollPayments()), amount(w.netFlow()), amount(w.closingBalance())));
            ar = ar.add(w.customerReceipts());
            so = so.add(w.standingOrderReceipts());
            ap = ap.add(w.supplierPayments());
            pay = pay.add(w.payrollPayments());
        }
        List<String> totals = List.of("Total", "", "", amount(dto.openingCash()), amount(ar),
                amount(so), amount(ap), amount(pay),
                amount(dto.closingCash().subtract(dto.openingCash())), amount(dto.closingCash()));
        return new TabularRenderModel(title, headerLines, dto.header().generatedAt().toString(),
                columns, rows, totals, footer);
    }

    private static List<String> inputLines(CashForecastDto dto) {
        List<String> lines = new ArrayList<>();
        lines.add("Inputs:");
        for (CashForecastInputDto i : dto.inputs()) {
            lines.add((i.included() ? "  [in forecast] " : "  [for context] ") + i.label() + ": "
                    + amount(i.amount()) + " (" + i.itemCount() + ") — " + i.basis());
        }
        lines.add("Not included:");
        for (String s : dto.notIncluded()) {
            lines.add("  " + s);
        }
        return lines;
    }

    // =========================================================================
    // Management-accounts pack — one model per section
    // =========================================================================

    public List<TabularRenderModel> flatten(ManagementPackDto dto) {
        String generated = dto.generatedAt().toString();
        String scope = dto.scopeLabel();
        List<TabularRenderModel> sections = new ArrayList<>();

        // 1. P&L
        List<String> pnlHead = letterhead(dto);
        pnlHead.add("Management accounts — " + dto.monthLabel() + " — " + scope);
        pnlHead.add("Month " + dto.monthStart() + " – " + dto.monthEnd()
                + "; prior month from " + dto.priorMonthStart()
                + "; year to date from " + dto.yearStart());
        pnlHead.add("Currency: " + dto.currency());
        for (String o : dto.omitted()) {
            pnlHead.add("Not in this pack: " + o);
        }
        List<List<String>> pnlRows = new ArrayList<>();
        for (PackPnlLineDto l : dto.pnl()) {
            String label = switch (l.kind()) {
                case "SECTION" -> l.label().toUpperCase(Locale.ROOT);
                case "TOTAL" -> l.label().toUpperCase(Locale.ROOT);
                default -> l.label();
            };
            pnlRows.add(List.of(text(l.code()), label, amount(l.month()), amount(l.priorMonth()),
                    amount(l.yearToDate())));
        }
        List<String> pnlFoot = List.of((dto.pnlTies() ? "Ties: " : "DOES NOT TIE: ")
                + "net profit equals the period's income less expenses in the ledger.");
        sections.add(new TabularRenderModel("Profit and loss — " + dto.monthLabel(), pnlHead,
                generated, List.of(new Column("Code", Align.LEFT), new Column("Line", Align.LEFT),
                        new Column(dto.monthLabel(), Align.RIGHT),
                        new Column("Prior month", Align.RIGHT),
                        new Column("Year to date", Align.RIGHT)),
                pnlRows, null, pnlFoot));

        // 2. Balance sheet
        sections.add(balanceSheet(dto.balanceSheet(), dto, generated));

        // 3. Branches
        if (dto.branches() != null) {
            sections.add(branchModel("Branches — " + dto.monthLabel(), dto.branches(),
                    headerLines(dto.company().name(), "Month " + dto.monthStart() + " – "
                            + dto.monthEnd(), scope, dto.currency())));
        }

        // 4. Cash forecast
        if (dto.cashForecast() != null) {
            CashForecastDto f = dto.cashForecast();
            List<String> footer = new ArrayList<>();
            footer.add(ESTIMATE_LINE);
            footer.addAll(inputLines(f));
            sections.add(forecastModel("Cash forecast (estimate)", f, headerLines(
                    dto.company().name(), f.weeks() + " weeks from " + f.startDate(), scope,
                    dto.currency()), footer));
        }

        // 5. Ageing
        if (dto.ageing() != null) {
            List<List<String>> rows = new ArrayList<>();
            BigDecimal ar = BigDecimal.ZERO;
            BigDecimal ap = BigDecimal.ZERO;
            for (PackAgeingRowDto r : dto.ageing()) {
                rows.add(List.of(r.bucket(), amount(r.receivables()), amount(r.payables())));
                ar = ar.add(r.receivables());
                ap = ap.add(r.payables());
            }
            sections.add(new TabularRenderModel("Debtors and creditors ageing",
                    headerLines(dto.company().name(), "Open items as at " + dto.ageingAsAt()
                            + ", by days past due", scope, dto.currency()),
                    generated, List.of(new Column("Days past due", Align.LEFT),
                            new Column("Customers owe us", Align.RIGHT),
                            new Column("We owe suppliers", Align.RIGHT)),
                    rows, List.of("Total", amount(ar), amount(ap)),
                    List.of("Amounts in " + dto.currency() + " at the rate booked on each invoice "
                            + "or bill; invoices in dispute are included.")));
        }

        // 6. Top products
        if (dto.topProducts() != null) {
            List<List<String>> rows = new ArrayList<>();
            for (PackTopProductDto p : dto.topProducts()) {
                rows.add(List.of(text(p.code()), text(p.name()), amount(p.netSales()),
                        p.profit() != null ? amount(p.profit()) : "cost unknown"));
            }
            sections.add(new TabularRenderModel("Top products — " + dto.monthLabel(),
                    headerLines(dto.company().name(), "Month " + dto.monthStart() + " – "
                            + dto.monthEnd(), scope, dto.currency()),
                    generated, List.of(new Column("Code", Align.LEFT),
                            new Column("Product", Align.LEFT),
                            new Column("Net sales", Align.RIGHT),
                            new Column("Profit", Align.RIGHT)),
                    rows, null,
                    List.of("From the Profitability Report: sales net of VAT, less the cost of the "
                            + "stock issued. \"cost unknown\" means some stock was sold before it "
                            + "had a cost.")));
        }
        return sections;
    }

    private TabularRenderModel balanceSheet(BalanceSheetDto bs, ManagementPackDto dto,
                                            String generated) {
        List<List<String>> rows = new ArrayList<>();
        for (StatementSectionDto s : bs.sections()) {
            rows.add(List.of("", s.title().toUpperCase(Locale.ROOT), "", ""));
            for (StatementLineDto l : s.lines()) {
                if (l.amounts().current().signum() == 0 && l.amounts().comparative().signum() == 0) {
                    continue;
                }
                rows.add(List.of(text(l.accountCode()), text(l.accountName()),
                        amount(l.amounts().current()), amount(l.amounts().comparative())));
            }
            rows.add(List.of("", "Total " + s.title().toLowerCase(Locale.ROOT),
                    amount(s.subtotal().current()), amount(s.subtotal().comparative())));
        }
        rows.add(List.of("", "TOTAL ASSETS", amount(bs.totalAssets().current()),
                amount(bs.totalAssets().comparative())));
        rows.add(List.of("", "TOTAL LIABILITIES", amount(bs.totalLiabilities().current()),
                amount(bs.totalLiabilities().comparative())));
        rows.add(List.of("", "TOTAL EQUITY", amount(bs.totalEquity().current()),
                amount(bs.totalEquity().comparative())));
        List<String> footer = List.of((bs.reconciliation().ties() ? "Ties: " : "DOES NOT TIE: ")
                + "assets equal liabilities plus equity.");
        return new TabularRenderModel("Balance sheet — " + dto.monthEnd(),
                headerLines(dto.company().name(), "As at " + dto.monthEnd()
                        + " against " + dto.priorMonthStart().minusDays(1), dto.scopeLabel(),
                        dto.currency()),
                generated, List.of(new Column("Code", Align.LEFT), new Column("Line", Align.LEFT),
                        new Column(String.valueOf(dto.monthEnd()), Align.RIGHT),
                        new Column(String.valueOf(dto.priorMonthStart().minusDays(1)), Align.RIGHT)),
                rows, null, footer);
    }

    // -------------------------------------------------------------------------

    private static List<String> letterhead(ManagementPackDto dto) {
        List<String> lines = ReportExportFormat.companyLines(dto.company());
        return lines.isEmpty() ? new ArrayList<>(List.of(text(dto.company().name()))) : lines;
    }

    private static List<String> headerLines(String company, String period, String scope,
                                            String currency) {
        List<String> lines = new ArrayList<>();
        lines.add(text(company));
        lines.add(period + " — " + text(scope));
        lines.add("Currency: " + text(currency));
        return lines;
    }
}
