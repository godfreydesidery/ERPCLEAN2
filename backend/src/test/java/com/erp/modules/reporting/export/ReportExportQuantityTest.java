package com.erp.modules.reporting.export;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Issue #597: a printed quantity is the quantity sold. */
class ReportExportQuantityTest {

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "2.75;2.75", "0.125;0.125", "3.000000;3", "2.750000;2.75", "10;10", "1E+3;1,000",
            "1234.5;1,234.5", "0.41666;0.417", "0;0", "-2.5;-2.5"})
    void printsExactlyUpToThreePlaces(String value, String printed) {
        assertThat(ReportExportFormat.quantity(new BigDecimal(value))).isEqualTo(printed);
    }
}
