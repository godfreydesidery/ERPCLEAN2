package com.erp.modules.reporting.export;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** #563 W11: an amount never breaks in the middle of the number, however many columns there are. */
class TabularPdfAmountWrapTest {

    private final TabularPdfRenderer renderer = new TabularPdfRenderer();

    private static TabularRenderModel report(int amountColumns, String amount) {
        List<Column> columns = new ArrayList<>(List.of(
                new Column("Code", Align.LEFT), new Column("Supplier", Align.LEFT)));
        List<String> row = new ArrayList<>(List.of("SUP-001", "General Trading and Wholesale Supplies Limited"));
        List<String> totals = new ArrayList<>(List.of("", "Total"));
        for (int i = 0; i < amountColumns; i++) {
            columns.add(new Column("Amount " + i, Align.RIGHT));
            row.add(amount);
            totals.add(amount);
        }
        return new TabularRenderModel("Purchases by supplier", List.of("Period: December"),
                "2026-12-27T06:00:00Z", columns, List.of(row), totals, List.of(), null);
    }

    private static String text(PdfReader pdf) throws IOException {
        return new PdfTextExtractor(pdf).getTextFromPage(1);
    }

    private static int count(String text, String part) {
        return (text.length() - text.replace(part, "").length()) / part.length();
    }

    @Test
    void largeAmountsStayWholeInAWideReport() throws IOException {
        PdfReader pdf = new PdfReader(renderer.render(report(8, "1,234,567,890.00")));

        assertThat(count(text(pdf), "1,234,567,890.00")).as("8 in the row, 8 in the totals").isEqualTo(16);
        assertThat(pdf.getPageSizeWithRotation(1).getWidth())
                .as("a report this wide is printed in landscape")
                .isGreaterThan(pdf.getPageSizeWithRotation(1).getHeight());
    }

    @Test
    void aNarrowReportStaysPortrait() throws IOException {
        PdfReader pdf = new PdfReader(renderer.render(report(2, "36,000.00")));

        assertThat(count(text(pdf), "36,000.00")).isEqualTo(4);
        assertThat(pdf.getPageSizeWithRotation(1).getHeight())
                .isGreaterThan(pdf.getPageSizeWithRotation(1).getWidth());
    }

    @Test
    void eachReportOfAPackChoosesItsOwnPage() throws IOException {
        PdfReader pdf = new PdfReader(renderer.renderAll(
                List.of(report(2, "36,000.00"), report(8, "1,234,567,890.00"), report(2, "36,000.00"))));

        assertThat(pdf.getNumberOfPages()).isEqualTo(3);
        assertThat(pdf.getPageSizeWithRotation(1).getWidth()).isLessThan(600f);
        assertThat(pdf.getPageSizeWithRotation(2).getWidth()).isGreaterThan(800f);
        assertThat(pdf.getPageSizeWithRotation(3).getWidth()).isLessThan(600f);
    }
}
