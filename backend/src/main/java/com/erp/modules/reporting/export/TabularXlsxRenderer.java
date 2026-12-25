package com.erp.modules.reporting.export;

import com.erp.platform.common.time.PrintedStamp;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

/**
 * XLSX renderer for {@link TabularRenderModel} using Apache POI. Sibling of
 * {@link XlsxStatementRenderer} (fixed 3-column financial shape); this one handles an arbitrary
 * number of columns, one cell style per column (created ONCE, reused for every row — a workbook
 * has a hard cap on distinct cell styles, and this report can be long).
 *
 * <p>Figures stay figures: a cell in a RIGHT-aligned column whose text is a plain number
 * ({@code 1,234.50}, {@code -3}, {@code 0.25}) is written as a NUMBER, formatted with the same
 * decimals it was printed with, so the sheet can be summed and sorted in Excel. Anything else —
 * blanks, percentages, dates, words, leading-zero codes ({@code 007}) — is written as text
 * exactly as before.
 */
@Component
public class TabularXlsxRenderer {

    /** A plain number as the report prints it: optional minus, optional thousands commas, decimals. */
    private static final Pattern PLAIN_NUMBER =
            Pattern.compile("-?(0|[1-9]\\d{0,2}(,\\d{3})+|[1-9]\\d*)(\\.\\d+)?");

    /** Past this many digits a double loses precision, so the value stays text. */
    private static final int MAX_NUMERIC_DIGITS = 15;

    public byte[] render(TabularRenderModel model) {
        return renderWorkbook(List.of(new NamedSheet("Report", model)));
    }

    /** One sheet of a multi-sheet workbook: its tab name and its table. */
    public record NamedSheet(String name, TabularRenderModel model) {}

    /**
     * Several tables as one workbook, one sheet each, in the order given (the audit pack, G-59).
     * Each sheet is laid out exactly like a single-report export. Tab names are made Excel-safe
     * (31 characters, no {@code []:*?/\}) and de-duplicated.
     */
    public byte[] renderWorkbook(List<NamedSheet> sheets) {
        try (Workbook wb = new XSSFWorkbook()) {
            CellStyle titleStyle  = boldStyle(wb, false, null);
            CellStyle normalStyle = wb.createCellStyle();
            CellStyle headerStyle = boldStyle(wb, true, IndexedColors.GREY_25_PERCENT);

            Set<String> used = new HashSet<>();
            for (NamedSheet named : sheets) {
                Sheet sheet = wb.createSheet(uniqueSheetName(named.name(), used));
                writeSheet(wb, sheet, named.model(), titleStyle, normalStyle, headerStyle);
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            wb.write(baos);
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("XLSX generation failed", e);
        }
    }

    private void writeSheet(Workbook wb, Sheet sheet, TabularRenderModel model,
                            CellStyle titleStyle, CellStyle normalStyle, CellStyle headerStyle) {
        int columnCount = model.columns().size();

        int rowIdx = 0;
        rowIdx = writeTextRow(sheet, rowIdx, model.title(), titleStyle);
        if (model.headerLines() != null) {
            for (String line : model.headerLines()) {
                rowIdx = writeTextRow(sheet, rowIdx, line, normalStyle);
            }
        }
        rowIdx = writeTextRow(sheet, rowIdx, "Generated: " + PrintedStamp.of(model.generatedAt()), normalStyle);
        rowIdx = writeTextRow(sheet, rowIdx, "", normalStyle);

        // Column headings
        Row headRow = sheet.createRow(rowIdx++);
        for (int c = 0; c < columnCount; c++) {
            Cell cell = headRow.createCell(c);
            cell.setCellValue(model.columns().get(c).header());
            cell.setCellStyle(headerStyle);
        }
        sheet.createFreezePane(0, rowIdx);

        // One data style + one totals style PER COLUMN, created once (not per row/cell).
        CellStyle[] dataStyles   = new CellStyle[columnCount];
        CellStyle[] totalsStyles = new CellStyle[columnCount];
        for (int c = 0; c < columnCount; c++) {
            HorizontalAlignment align = toPoiAlign(model.columns().get(c).align());
            dataStyles[c]   = alignedStyle(wb, align, false);
            totalsStyles[c] = alignedStyle(wb, align, true);
        }

        // Number styles, created on first use per (column, decimals, totals) — a handful at most.
        Map<String, CellStyle> numberStyles = new HashMap<>();

        for (List<String> dataRow : model.rows()) {
            Row xlRow = sheet.createRow(rowIdx++);
            for (int c = 0; c < dataRow.size(); c++) {
                writeCell(wb, xlRow.createCell(c), dataRow.get(c), c, model, dataStyles,
                        numberStyles, false);
            }
        }

        if (model.totalsRow() != null) {
            Row totalsXlRow = sheet.createRow(rowIdx++);
            for (int c = 0; c < model.totalsRow().size(); c++) {
                writeCell(wb, totalsXlRow.createCell(c), model.totalsRow().get(c), c, model,
                        totalsStyles, numberStyles, true);
            }
        }

        for (String line : model.footerLines()) {
            rowIdx = writeTextRow(sheet, rowIdx, line != null ? line : "", normalStyle);
        }

        for (int c = 0; c < columnCount; c++) {
            sheet.setColumnWidth(c, 4500);
        }
        if (columnCount > 0) {
            sheet.setColumnWidth(0, 5000);
        }
        if (columnCount > 1) {
            sheet.setColumnWidth(1, 12000);
        }
    }

    /**
     * Several reports in ONE workbook, one sheet each, named after the report title (made safe and
     * unique) — the management-accounts pack (G-60). Built on {@link #renderWorkbook}.
     */
    public byte[] renderAll(List<TabularRenderModel> models) {
        Set<String> used = new HashSet<>();
        List<NamedSheet> sheets = new java.util.ArrayList<>(models.size());
        for (TabularRenderModel model : models) {
            sheets.add(new NamedSheet(sheetName(model.title(), used), model));
        }
        return renderWorkbook(sheets);
    }

    /** A legal (≤31 chars, no []:*?/\\), case-insensitively unique sheet name (G-60 pack). */
    static String sheetName(String title, Set<String> used) {
        String base = WorkbookUtil.createSafeSheetName(
                title == null || title.isBlank() ? "Report" : title, '-');
        if (base.length() > 28) {
            base = base.substring(0, 28).strip();
        }
        String name = base;
        for (int i = 2; used.contains(name.toLowerCase(java.util.Locale.ROOT)); i++) {
            name = base + " " + i;
        }
        used.add(name.toLowerCase(java.util.Locale.ROOT));
        return name;
    }

    /** Excel-safe, unique tab name: at most 31 characters, none of []:*?/\ . */
    static String uniqueSheetName(String wanted, Set<String> used) {
        String base = WorkbookUtil.createSafeSheetName(
                wanted == null || wanted.isBlank() ? "Sheet" : wanted.trim());
        String name = base;
        int n = 2;
        while (used.contains(name.toLowerCase())) {
            String suffix = " (" + n++ + ")";
            name = (base.length() + suffix.length() > 31
                    ? base.substring(0, 31 - suffix.length()) : base) + suffix;
        }
        used.add(name.toLowerCase());
        return name;
    }

    // -------------------------------------------------------------------------

    /**
     * One table cell: a number in a right-aligned column when the text is a plain number,
     * otherwise the text as given.
     */
    private void writeCell(Workbook wb, Cell cell, String text, int c, TabularRenderModel model,
                           CellStyle[] textStyles, Map<String, CellStyle> numberStyles,
                           boolean totals) {
        boolean numericColumn = c < model.columns().size()
                && model.columns().get(c).align() == TabularRenderModel.Align.RIGHT;
        if (numericColumn && text != null && PLAIN_NUMBER.matcher(text).matches()
                && text.chars().filter(Character::isDigit).count() <= MAX_NUMERIC_DIGITS) {
            BigDecimal value = new BigDecimal(text.replace(",", ""));
            int decimals = Math.max(value.scale(), 0);
            String key = c + ":" + decimals + ":" + totals;
            CellStyle style = numberStyles.computeIfAbsent(key, k -> {
                CellStyle ns = wb.createCellStyle();
                ns.cloneStyleFrom(textStyles[c]);
                ns.setDataFormat(wb.createDataFormat().getFormat(
                        decimals == 0 ? "#,##0" : "#,##0." + "0".repeat(decimals)));
                return ns;
            });
            cell.setCellValue(value.doubleValue());
            cell.setCellStyle(style);
            return;
        }
        cell.setCellValue(text);
        cell.setCellStyle(c < textStyles.length ? textStyles[c] : null);
    }

    private int writeTextRow(Sheet sheet, int rowIdx, String text, CellStyle style) {
        Row r = sheet.createRow(rowIdx);
        Cell c = r.createCell(0);
        c.setCellValue(text != null ? text : "");
        c.setCellStyle(style);
        return rowIdx + 1;
    }

    private HorizontalAlignment toPoiAlign(TabularRenderModel.Align align) {
        return switch (align) {
            case LEFT   -> HorizontalAlignment.LEFT;
            case RIGHT  -> HorizontalAlignment.RIGHT;
            case CENTER -> HorizontalAlignment.CENTER;
        };
    }

    private CellStyle alignedStyle(Workbook wb, HorizontalAlignment align, boolean bold) {
        CellStyle s = wb.createCellStyle();
        s.setAlignment(align);
        if (bold) {
            Font f = wb.createFont();
            f.setBold(true);
            s.setFont(f);
            s.setBorderTop(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        }
        return s;
    }

    private CellStyle boldStyle(Workbook wb, boolean shaded, IndexedColors bg) {
        CellStyle s = wb.createCellStyle();
        Font f = wb.createFont();
        f.setBold(true);
        s.setFont(f);
        if (shaded) {
            s.setFillForegroundColor(bg.getIndex());
            s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        return s;
    }
}
