package com.erp.modules.reporting.export;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import java.io.ByteArrayInputStream;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

/** Figures in a right-aligned column reach Excel as numbers, so the sheet can be summed. */
class TabularXlsxRendererNumberTest {

    private final TabularXlsxRenderer renderer = new TabularXlsxRenderer();

    @Test
    void rightAlignedPlainNumbers_areNumericCells_withTheirPrintedDecimals() throws Exception {
        TabularRenderModel model = new TabularRenderModel("T", List.of(), "now",
                List.of(new Column("Code", Align.LEFT), new Column("Amount", Align.RIGHT),
                        new Column("Qty", Align.RIGHT)),
                List.of(List.of("1000", "-1,234.50", "2.5"),
                        List.of("A1", "", "007"),
                        List.of("B2", "12.5%", "1234567890123456")),
                List.of("TOTAL", "-1,234.50", "2.5"));

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(renderer.render(model)))) {
            Sheet sheet = wb.getSheetAt(0);
            int head = headingRow(sheet);
            Row first = sheet.getRow(head + 1);
            // A left-aligned column is never converted, even when it looks numeric.
            assertThat(first.getCell(0).getCellType()).isEqualTo(CellType.STRING);
            Cell amount = first.getCell(1);
            assertThat(amount.getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(amount.getNumericCellValue()).isEqualTo(-1234.50);
            assertThat(amount.getCellStyle().getDataFormatString()).isEqualTo("#,##0.00");
            assertThat(first.getCell(2).getNumericCellValue()).isEqualTo(2.5);

            Row second = sheet.getRow(head + 2);
            assertThat(second.getCell(1).getCellType()).isEqualTo(CellType.STRING);
            // A leading-zero value is a code, not a number.
            assertThat(second.getCell(2).getStringCellValue()).isEqualTo("007");

            Row third = sheet.getRow(head + 3);
            assertThat(third.getCell(1).getStringCellValue()).isEqualTo("12.5%");
            // Past 15 digits a double would lose precision: stays text.
            assertThat(third.getCell(2).getStringCellValue()).isEqualTo("1234567890123456");

            Row totals = sheet.getRow(head + 4);
            assertThat(totals.getCell(0).getStringCellValue()).isEqualTo("TOTAL");
            assertThat(totals.getCell(1).getNumericCellValue()).isEqualTo(-1234.50);
        }
    }

    private static int headingRow(Sheet sheet) {
        for (Row r : sheet) {
            Cell c = r.getCell(0);
            if (c != null && c.getCellType() == CellType.STRING && "Code".equals(c.getStringCellValue())) {
                return r.getRowNum();
            }
        }
        throw new AssertionError("heading row not found");
    }
}
