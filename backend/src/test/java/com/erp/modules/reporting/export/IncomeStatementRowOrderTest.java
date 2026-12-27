package com.erp.modules.reporting.export;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.reporting.domain.dto.AmountPairDto;
import com.erp.modules.reporting.domain.dto.IncomeStatementDto;
import com.erp.modules.reporting.domain.dto.ReconciliationDto;
import com.erp.modules.reporting.domain.dto.StatementHeaderDto;
import com.erp.modules.reporting.domain.dto.StatementSectionDto;
import com.erp.modules.reporting.domain.enums.StatementSection;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** #563: Gross Profit is read straight after Cost of Sales, not below the operating expenses. */
class IncomeStatementRowOrderTest {

    private static AmountPairDto amount(long value) {
        return AmountPairDto.of(BigDecimal.valueOf(value), BigDecimal.ZERO);
    }

    private static StatementSectionDto section(StatementSection key, String title, long subtotal) {
        return new StatementSectionDto(key, title, List.of(), amount(subtotal));
    }

    @Test
    void grossProfitFollowsCostOfSales() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 31);
        IncomeStatementDto statement = new IncomeStatementDto(
                new StatementHeaderDto(1L, "Test Company", "TZS", "December", "November",
                        from, to, null, Instant.EPOCH),
                List.of(section(StatementSection.REVENUE, "Revenue", 100),
                        section(StatementSection.COST_OF_SALES, "Cost of Sales", 60),
                        section(StatementSection.OPERATING_EXPENSES, "Operating Expenses", 15)),
                amount(40), amount(25), ReconciliationDto.of("Check", amount(25), amount(25)));

        assertThat(new StatementModelFlattener().flatten(statement).rows())
                .extracting(StatementRenderModel.Row::label)
                .containsExactly("Revenue", "Total Revenue",
                        "Cost of Sales", "Total Cost of Sales", "Gross Profit",
                        "Operating Expenses", "Total Operating Expenses",
                        "Net Profit", "Check");
    }
}
