package com.erp.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.modules.stock.domain.dto.StockCountLineDto;
import com.erp.modules.stock.domain.dto.StockCountReportDto;
import com.erp.modules.stock.domain.enums.StockCountStatus;
import com.erp.modules.stock.domain.enums.StockCountType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The stock count export layout: the variance report once posted, and the blind count sheet. */
class StockCountExportLayoutTest {

    private static final ZonedDateTime NOW =
            ZonedDateTime.of(2026, 12, 2, 10, 0, 0, 0, ZoneId.of("Africa/Dar_es_Salaam"));

    @Test
    void postedCount_forAPoster_printsTheVarianceReport_withGainsLossesAndNet() {
        StockCountReportDto r = report(StockCountStatus.POSTED, false, List.of(
                line("P001", "Widget A", "10", "8", "-2", "500", "-1000"),
                line("P002", "Widget B", "20", "23", "3", "100", "300"),
                line("P003", "Widget C", "5", "5", "0", "50", "0")));

        TabularRenderModel m = StockCountController.countDocument(r, null, NOW);

        assertThat(m.title()).isEqualTo("Stock Count Report");
        assertThat(m.columns()).extracting(Column::header).containsExactly(
                "Code", "Description", "Unit", "System qty", "Counted qty", "Variance qty",
                "Unit cost", "Variance value", "Reason");
        assertThat(m.rows().get(0)).containsExactly(
                "P001", "Widget A", "Pieces", "10", "8", "-2", "500.00", "-1,000.00", "");
        assertThat(m.totalsRow()).containsExactly("TOTAL", "", "", "", "", "", "", "-700.00", "");
        assertThat(m.headerLines()).anyMatch(h -> h.startsWith("Posted: 02-Dec-2026")
                && h.endsWith("by Store Supervisor"));
        assertThat(m.footerLines()).anyMatch(f -> f.contains("Items with a variance: 2")
                && f.contains("Gains: 300.00") && f.contains("Losses: 1,000.00")
                && f.contains("Net: -700.00 TZS"));
        assertThat(m.footerLines()).anyMatch(f -> f.contains("Items on count: 3"));
    }

    @Test
    void blindCaller_getsTheCountSheet_withoutSystemQtyVarianceOrCost() {
        StockCountReportDto r = report(StockCountStatus.POSTED, true, List.of(
                line("P001", "Widget A", null, "8", null, null, null)));

        TabularRenderModel m = StockCountController.countDocument(r, null, NOW);

        assertThat(m.columns()).extracting(Column::header)
                .containsExactly("Code", "Description", "Unit", "Counted qty", "Reason");
        assertThat(m.rows().get(0)).containsExactly("P001", "Widget A", "Pieces", "8", "");
        assertThat(m.totalsRow()).isNull();
        assertThat(String.join("\n", m.footerLines())).doesNotContain("Gains", "Net");
        assertThat(String.join("\n", m.headerLines())).doesNotContain("Currency");
    }

    @Test
    void countNotYetPosted_printsTheCountSheet() {
        StockCountReportDto r = report(StockCountStatus.COUNTING, false, List.of(
                line("P001", "Widget A", "10", null, null, null, null)));

        TabularRenderModel m = StockCountController.countDocument(r, null, NOW);

        assertThat(m.title()).isEqualTo("Stock Count Sheet");
        assertThat(m.totalsRow()).isNull();
        assertThat(m.footerLines()).anyMatch(f -> f.contains("Not counted: 1"));
        assertThat(m.footerLines()).anyMatch(f -> f.startsWith("Not posted yet"));
        assertThat(m.headerLines()).noneMatch(h -> h.startsWith("Posted:"));
    }

    private static StockCountReportDto report(StockCountStatus status, boolean hidden,
                                              List<StockCountLineDto> lines) {
        return new StockCountReportDto("SC-0007", status, StockCountType.FULL,
                LocalDate.of(2026, 12, 1), "Main Branch", "MAIN — Main Store", "Counter One",
                Instant.parse("2026-12-01T05:00:00Z"),
                status == StockCountStatus.POSTED ? Instant.parse("2026-12-02T06:30:00Z") : null,
                status == StockCountStatus.POSTED ? "Store Supervisor" : null,
                null, "TZS", hidden, lines);
    }

    private static StockCountLineDto line(String code, String name, String system, String counted,
                                          String variance, String cost, String value) {
        return new StockCountLineDto(1L, "L-" + code, (short) 1, 1L, code, name, "Pieces",
                dec(system), dec(counted), dec(variance), dec(cost), dec(value), null, null, "TZS",
                "PU-" + code, List.of());
    }

    private static BigDecimal dec(String v) {
        return v != null ? new BigDecimal(v) : null;
    }
}
