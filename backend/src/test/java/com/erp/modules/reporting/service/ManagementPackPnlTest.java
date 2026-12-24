package com.erp.modules.reporting.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.reporting.domain.dto.AmountPairDto;
import com.erp.modules.reporting.domain.dto.IncomeStatementDto;
import com.erp.modules.reporting.domain.dto.PackPnlLineDto;
import com.erp.modules.reporting.domain.dto.ReconciliationDto;
import com.erp.modules.reporting.domain.dto.StatementHeaderDto;
import com.erp.modules.reporting.domain.dto.StatementLineDto;
import com.erp.modules.reporting.domain.dto.StatementSectionDto;
import com.erp.modules.reporting.domain.enums.StatementSection;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The pack's P&amp;L: month, prior month and year to date laid side by side (G-60). */
class ManagementPackPnlTest {

    @Test
    void mergesMonthPriorAndYearToDate_accountByAccount_skipsAllZeroLines() {
        IncomeStatementDto monthly = pl(
                List.of(line("A1", "4100", "Sales", "1000", "800"), line("A9", "4900", "Other", "0", "0")),
                List.of(line("A2", "5100", "Cost of goods sold", "400", "300")),
                // Every account is on both statements (the builder lists them all); Wages has
                // nothing this month or last, but has a year-to-date figure, so it must print.
                List.of(line("A3", "5200", "Rent", "100", "100"), line("A4", "5300", "Wages", "0", "0")),
                "1000", "800", "400", "300", "100", "100");
        IncomeStatementDto ytd = pl(
                List.of(line("A1", "4100", "Sales", "9000", "9000"), line("A9", "4900", "Other", "0", "0")),
                List.of(line("A2", "5100", "Cost of goods sold", "3600", "3600")),
                List.of(line("A3", "5200", "Rent", "1100", "1100"),
                        line("A4", "5300", "Wages", "50", "50")),
                "9000", "9000", "3600", "3600", "1150", "1150");

        List<PackPnlLineDto> rows = ManagementPackBuilder.mergePnl(monthly, ytd);

        assertThat(rows).extracting(PackPnlLineDto::label).containsExactly(
                "Revenue", "Sales", "Total revenue",
                "Cost of Sales", "Cost of goods sold", "Total cost of sales", "Gross profit",
                "Operating Expenses", "Rent", "Wages", "Total operating expenses", "Net profit");
        PackPnlLineDto sales = rows.get(1);
        assertThat(sales.month()).isEqualByComparingTo("1000");
        assertThat(sales.priorMonth()).isEqualByComparingTo("800");
        assertThat(sales.yearToDate()).isEqualByComparingTo("9000");
        PackPnlLineDto net = rows.get(rows.size() - 1);
        assertThat(net.kind()).isEqualTo("TOTAL");
        assertThat(net.month()).isEqualByComparingTo("500");
        assertThat(net.priorMonth()).isEqualByComparingTo("400");
        assertThat(net.yearToDate()).isEqualByComparingTo("4250");
        assertThat(rows.get(9).yearToDate()).isEqualByComparingTo("50");
        assertThat(rows.get(10).yearToDate()).isEqualByComparingTo("1150");
    }

    @Test
    void monthLabel_isTheMonthInWords() {
        assertThat(ManagementPackBuilder.label(YearMonth.of(2026, 11))).isEqualTo("November 2026");
    }

    // -------------------------------------------------------------------------

    private static IncomeStatementDto pl(List<StatementLineDto> rev, List<StatementLineDto> cogs,
                                         List<StatementLineDto> opex,
                                         String r, String rc, String c, String cc,
                                         String o, String oc) {
        AmountPairDto revT = pair(r, rc);
        AmountPairDto cogsT = pair(c, cc);
        AmountPairDto opexT = pair(o, oc);
        AmountPairDto gross = AmountPairDto.of(revT.current().subtract(cogsT.current()),
                revT.comparative().subtract(cogsT.comparative()));
        AmountPairDto net = AmountPairDto.of(gross.current().subtract(opexT.current()),
                gross.comparative().subtract(opexT.comparative()));
        StatementHeaderDto h = new StatementHeaderDto(1L, "Co", "TZS", "p", "c",
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), null, Instant.now());
        return new IncomeStatementDto(h, List.of(
                new StatementSectionDto(StatementSection.REVENUE, "Revenue", rev, revT),
                new StatementSectionDto(StatementSection.COST_OF_SALES, "Cost of Sales", cogs, cogsT),
                new StatementSectionDto(StatementSection.OPERATING_EXPENSES, "Operating Expenses", opex, opexT)),
                gross, net, ReconciliationDto.of("x", net, net));
    }

    private static StatementLineDto line(String uid, String code, String name, String cur, String cmp) {
        return new StatementLineDto(1L, uid, code, name, pair(cur, cmp));
    }

    private static AmountPairDto pair(String a, String b) {
        return AmountPairDto.of(new BigDecimal(a), new BigDecimal(b));
    }
}
