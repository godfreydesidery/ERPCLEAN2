package com.erp.modules.reporting.export;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.modules.reporting.export.TabularXlsxRenderer.NamedSheet;
import java.io.ByteArrayInputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

/** G-59: several reports as one workbook, one sheet each (the audit pack). */
class TabularXlsxRendererWorkbookTest {

    private final TabularXlsxRenderer renderer = new TabularXlsxRenderer();

    private static TabularRenderModel model(String title, String amount) {
        return new TabularRenderModel(title, List.of("Head"), "now",
                List.of(new Column("Item", Align.LEFT), new Column("Amount", Align.RIGHT)),
                List.of(List.of("Row", amount)), null);
    }

    @Test
    void oneSheetPerModel_inOrder_eachLaidOutLikeASingleExport() throws Exception {
        byte[] bytes = renderer.renderWorkbook(List.of(
                new NamedSheet("Contents", model("Audit Pack", "1.00")),
                new NamedSheet("Trial Balance", model("Trial Balance", "2.50"))));

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(2);
            assertThat(wb.getSheetName(0)).isEqualTo("Contents");
            assertThat(wb.getSheetName(1)).isEqualTo("Trial Balance");
            assertThat(wb.getSheetAt(1).getRow(0).getCell(0).getStringCellValue())
                    .isEqualTo("Trial Balance");
        }
    }

    @Test
    void singleReportExportIsUnchanged_oneSheetCalledReport() throws Exception {
        try (Workbook wb = WorkbookFactory.create(
                new ByteArrayInputStream(renderer.render(model("T", "1.00"))))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(1);
            assertThat(wb.getSheetName(0)).isEqualTo("Report");
        }
    }

    @Test
    void sheetNamesAreMadeExcelSafeAndUnique() {
        Set<String> used = new HashSet<>();
        assertThat(TabularXlsxRenderer.uniqueSheetName("AR/AP: recon?", used))
                .doesNotContain("/", ":", "?");
        assertThat(TabularXlsxRenderer.uniqueSheetName("Payroll", used)).isEqualTo("Payroll");
        assertThat(TabularXlsxRenderer.uniqueSheetName("payroll", used)).isEqualTo("payroll (2)");
        String longName = "A very long sheet name that Excel would refuse";
        String first = TabularXlsxRenderer.uniqueSheetName(longName, used);
        String second = TabularXlsxRenderer.uniqueSheetName(longName, used);
        assertThat(first).hasSizeLessThanOrEqualTo(31);
        assertThat(second).hasSizeLessThanOrEqualTo(31).endsWith(" (2)").isNotEqualTo(first);
    }
}
