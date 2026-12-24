package com.erp.modules.reporting.export;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.reporting.domain.dto.AmountPairDto;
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
import com.erp.modules.reporting.domain.dto.ReconciliationDto;
import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.reporting.domain.dto.StatementHeaderDto;
import com.erp.modules.reporting.domain.dto.StatementLineDto;
import com.erp.modules.reporting.domain.dto.StatementSectionDto;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.domain.enums.StatementSection;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/**
 * The G-60 exports: branch comparison and cash forecast as single reports, and the management
 * pack as ONE file with one section per page / sheet. Pure unit — no Spring, no database.
 */
class PlanningReportExportTest {

    private static final LocalDate START = LocalDate.of(2026, 12, 23);

    private final PlanningReportFlattener flattener = new PlanningReportFlattener();
    private final TabularExporter exporter = new TabularExporter(
            new TabularPdfRenderer(), new TabularXlsxRenderer(), new TabularCsvRenderer());

    @Test
    void branchComparison_oneRowPerColumn_totalsRow_unknownMarginBlank() {
        TabularRenderModel m = flattener.flatten(branches());
        assertThat(m.rows()).hasSize(2);
        assertThat(m.rows().get(0)).startsWith("Arusha", "1,000.00");
        assertThat(m.rows().get(0).get(4)).isEqualTo("60.00%");
        // Company-level has no revenue: its margin is blank, never 0.00%
        assertThat(m.rows().get(1).get(0)).isEqualTo("Company-level (no branch)");
        assertThat(m.rows().get(1).get(4)).isEmpty();
        assertThat(m.totalsRow()).startsWith("Total", "1,000.00");
        assertThat(m.footerLines()).isNotEmpty();
    }

    @Test
    void cashForecast_saysEstimate_andListsInputs() {
        TabularRenderModel m = flattener.flatten(forecast());
        assertThat(m.title()).contains("estimate");
        assertThat(m.rows()).hasSize(1);
        assertThat(m.footerLines().get(0)).startsWith("ESTIMATE");
        assertThat(m.footerLines()).anyMatch(l -> l.contains("[in forecast] Customer invoices falling due"));
        assertThat(m.footerLines()).anyMatch(l -> l.contains("VAT"));
        assertThat(exporter.export(m, ExportFormat.PDF).content()).isNotEmpty();
    }

    @Test
    void pack_allSections_oneSheetEach_inOneWorkbook() throws Exception {
        List<TabularRenderModel> sections = flattener.flatten(pack(true));
        assertThat(sections).extracting(TabularRenderModel::title).containsExactly(
                "Profit and loss — November 2026", "Balance sheet — 2026-11-30",
                "Branches — November 2026", "Cash forecast (estimate)",
                "Debtors and creditors ageing", "Top products — November 2026");
        // P&L: the three columns side by side
        assertThat(sections.get(0).columns()).extracting(TabularRenderModel.Column::header)
                .containsExactly("Code", "Line", "November 2026", "Prior month", "Year to date");
        assertThat(sections.get(0).rows()).anyMatch(r -> r.get(1).equals("NET PROFIT"));
        // Unknown cost prints as words, not as a zero profit
        assertThat(sections.get(5).rows().get(1).get(3)).isEqualTo("cost unknown");

        var xlsx = exporter.exportAll("Management accounts November 2026", sections, ExportFormat.XLSX);
        assertThat(xlsx.filename()).isEqualTo("management-accounts-november-2026.xlsx");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx.content()))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(6);
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                assertThat(wb.getSheetName(i).length()).isLessThanOrEqualTo(31);
            }
        }
        var pdf = exporter.exportAll("Management accounts November 2026", sections, ExportFormat.PDF);
        assertThat(new String(pdf.content(), 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        var csv = exporter.exportAll("Management accounts November 2026", sections, ExportFormat.CSV);
        String text = new String(csv.content(), StandardCharsets.UTF_8);
        assertThat(text).contains("Profit and loss").contains("Top products");
    }

    @Test
    void pack_withoutOptionalSections_namesWhatIsLeftOut() {
        List<TabularRenderModel> sections = flattener.flatten(pack(false));
        assertThat(sections).extracting(TabularRenderModel::title).containsExactly(
                "Profit and loss — November 2026", "Balance sheet — 2026-11-30",
                "Branches — November 2026");
        assertThat(sections.get(0).headerLines())
                .anyMatch(l -> l.startsWith("Not in this pack: Cash forecast"));
    }

    @Test
    void sheetNames_areSafeAndUnique() {
        Set<String> used = new HashSet<>();
        String a = TabularXlsxRenderer.sheetName("Profit: and/loss [very long title indeed!]", used);
        String b = TabularXlsxRenderer.sheetName("Profit: and/loss [very long title indeed!]", used);
        assertThat(a).doesNotContain(":", "/", "[", "]");
        assertThat(a.length()).isLessThanOrEqualTo(31);
        assertThat(b).isNotEqualTo(a).endsWith(" 2");
    }

    // -------------------------------------------------------------------------

    private static StatementHeaderDto header() {
        return new StatementHeaderDto(10L, "Main Co", "TZS", "2026-11-01 – 2026-11-30", null,
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), null,
                Instant.parse("2026-12-23T08:00:00Z"), null, "All branches");
    }

    private static BranchComparisonDto branches() {
        BranchPnlColumnDto aru = new BranchPnlColumnDto("BR1", "ARU", "Arusha", false,
                bd("1000"), bd("400"), bd("600"), bd("60.00"), bd("100"), bd("500"), bd("100.00"));
        BranchPnlColumnDto co = new BranchPnlColumnDto(null, null, "Company-level (no branch)", true,
                bd("0"), bd("0"), bd("0"), null, bd("150"), bd("-150"), bd("0.00"));
        BranchPnlColumnDto total = new BranchPnlColumnDto(null, null, "Total", false,
                bd("1000"), bd("400"), bd("600"), bd("60.00"), bd("250"), bd("350"), bd("100.00"));
        return new BranchComparisonDto(header(), List.of(aru, co), total,
                List.of("Nothing is shared out."));
    }

    private static CashForecastDto forecast() {
        return new CashForecastDto(header(), true, START, 1, bd("1000"),
                List.of(new CashForecastWeekDto(1, START, START.plusDays(6), bd("1000"), bd("200"),
                        bd("0"), bd("50"), bd("0"), bd("150"), bd("1150"))),
                bd("200"), bd("50"), bd("1150"), bd("1150"), START.plusDays(6),
                List.of(new CashForecastInputDto("AR_DUE", "Customer invoices falling due",
                        bd("200"), 2, true, "By due date.")),
                List.of("VAT, PAYE, NSSF, SDL, WCF and other tax or statutory payments."));
    }

    private static ManagementPackDto pack(boolean everything) {
        List<PackPnlLineDto> pnl = List.of(
                new PackPnlLineDto("SECTION", null, "Revenue", null, null, null),
                new PackPnlLineDto("LINE", "4100", "Sales", bd("1000"), bd("800"), bd("9000")),
                new PackPnlLineDto("SUBTOTAL", null, "Total revenue", bd("1000"), bd("800"), bd("9000")),
                new PackPnlLineDto("TOTAL", null, "Net profit", bd("350"), bd("200"), bd("3000")));
        StatementSectionDto assets = new StatementSectionDto(StatementSection.CURRENT_ASSETS,
                "Current Assets", List.of(new StatementLineDto(1L, "A1", "1000", "Cash",
                        AmountPairDto.of(bd("500"), bd("400")))), AmountPairDto.of(bd("500"), bd("400")));
        BalanceSheetDto bs = new BalanceSheetDto(header(), List.of(assets),
                AmountPairDto.of(bd("500"), bd("400")), AmountPairDto.zero(),
                AmountPairDto.of(bd("500"), bd("400")),
                ReconciliationDto.of("A = L + E", AmountPairDto.of(bd("500"), bd("400")),
                        AmountPairDto.of(bd("500"), bd("400"))));
        List<String> omitted = new ArrayList<>();
        if (!everything) {
            omitted.add("Cash forecast — needs permission to view the Cash-Flow Statement.");
        }
        ReportCompanyHeaderDto company = new ReportCompanyHeaderDto("Main Co", null, "Plot 1",
                null, "Arusha", null, "Tanzania", null, null, "123-456-789", null);
        return new ManagementPackDto(company, "TZS", "November 2026",
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 1, 1), "All branches", pnl, true, bs,
                everything ? forecast() : null,
                everything ? List.of(new PackAgeingRowDto("Not yet due", bd("100"), bd("50"))) : null,
                START, branches(),
                everything ? List.of(new PackTopProductDto("P1", "Rice", bd("700"), bd("100")),
                        new PackTopProductDto("P2", "Beans", bd("300"), null)) : null,
                omitted, Instant.parse("2026-12-23T08:00:00Z"));
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
