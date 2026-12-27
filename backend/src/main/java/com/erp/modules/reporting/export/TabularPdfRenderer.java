package com.erp.modules.reporting.export;

import com.erp.platform.common.time.PrintedStamp;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * PDF renderer for {@link TabularRenderModel} using OpenPDF (LGPL) — A4, N columns. Sibling of
 * {@link PdfStatementRenderer} (the fixed 3-column financial shape). Handles long reports (thousands
 * of rows) — OpenPDF streams the table; no in-memory row limit is imposed here.
 */
@Component
public class TabularPdfRenderer {

    private static final Font FONT_TITLE  = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12);
    private static final Font FONT_HEADER = FontFactory.getFont(FontFactory.HELVETICA, 9);
    private static final Font FONT_NORMAL = FontFactory.getFont(FontFactory.HELVETICA, 9);
    private static final Font FONT_TOTAL  = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);

    public byte[] render(TabularRenderModel model) {
        return renderAll(List.of(model));
    }

    /**
     * Several reports in ONE document, each starting on a new page — the management-accounts pack
     * (G-60). A single-model call is exactly {@link #render}.
     */
    public byte[] renderAll(List<TabularRenderModel> models) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 40, 40, 40, 40);
        PdfWriter.getInstance(doc, baos);
        boolean first = true;
        for (TabularRenderModel model : models) {
            // The page is chosen per report, before it starts: a wide one turns to landscape.
            Layout layout = layoutFor(model);
            doc.setPageSize(layout.landscape() ? PageSize.A4.rotate() : PageSize.A4);
            if (first) {
                doc.open();
            } else {
                doc.newPage();
            }
            first = false;
            writeModel(doc, model, layout);
        }
        doc.close();
        return baos.toByteArray();
    }

    private void writeModel(Document doc, TabularRenderModel model, Layout layout) {
        embedLogo(doc, model.logoDataUri());
        doc.add(new Paragraph(model.title(), FONT_TITLE));
        if (model.headerLines() != null) {
            for (String line : model.headerLines()) {
                doc.add(new Paragraph(line != null ? line : "", FONT_HEADER));
            }
        }
        doc.add(new Paragraph("Generated: " + PrintedStamp.of(model.generatedAt()), FONT_HEADER));
        doc.add(new Paragraph(" "));

        int columnCount = model.columns().size();
        PdfPTable table = new PdfPTable(columnCount);
        table.setWidthPercentage(100);
        table.setWidths(layout.widths());
        Font normal = sized(FONT_NORMAL, layout.fontSize());
        Font bold = sized(FONT_TOTAL, layout.fontSize());

        for (TabularRenderModel.Column col : model.columns()) {
            addCell(table, col.header(), bold, toPdfAlign(col.align()), true, new Color(230, 230, 230));
        }

        for (List<String> row : model.rows()) {
            for (int c = 0; c < columnCount; c++) {
                String cell = c < row.size() ? row.get(c) : "";
                addCell(table, cell, normal, toPdfAlign(model.columns().get(c).align()), false, null);
            }
        }

        if (model.totalsRow() != null) {
            for (int c = 0; c < columnCount; c++) {
                String cell = c < model.totalsRow().size() ? model.totalsRow().get(c) : "";
                addCell(table, cell, bold, toPdfAlign(model.columns().get(c).align()), true, null);
            }
        }

        doc.add(table);

        // Foot of the document: the print footprint, and any sign-off rules. Below the table, which
        // is where a reader looks for "who produced this and when" — the header already carries what
        // the document IS.
        if (!model.footerLines().isEmpty()) {
            doc.add(new Paragraph(" "));
            for (String line : model.footerLines()) {
                doc.add(new Paragraph(line != null ? line : "", FONT_HEADER));
            }
        }
    }

    /**
     * Draw the company logo above the title, mirroring the documents module's own header so a
     * transfer and a goods-received note from the same company look like they came from it.
     *
     * <p>Best-effort by design: a missing, malformed or unsupported logo leaves a text-only
     * document rather than failing the export. Nobody should be unable to print a transfer note
     * because somebody uploaded a corrupt image.
     */
    private void embedLogo(Document doc, String dataUri) {
        if (dataUri == null || dataUri.isBlank()) {
            return;
        }
        int comma = dataUri.indexOf(',');
        if (comma < 0) {
            return;
        }
        try {
            byte[] bytes = java.util.Base64.getDecoder().decode(dataUri.substring(comma + 1).trim());
            com.lowagie.text.Image logo = com.lowagie.text.Image.getInstance(bytes);
            logo.scaleToFit(57f, 57f);   // ~2 cm at 72 dpi, same as the document renderer
            doc.add(logo);
        } catch (Exception ignored) {
            // Unsupported or corrupt bytes — text-only header.
        }
    }

    // -------------------------------------------------------------------------

    /** How one report is laid out: page direction, table font size and column widths in points. */
    private record Layout(boolean landscape, float fontSize, float[] widths) {}

    private static final float MARGIN = 40f;
    /** OpenPDF's own left + right cell padding, plus a hair for rounding. */
    private static final float CELL_PADDING = 5f;
    /** A description may wrap, even inside a very long word; it must not push the amounts out. */
    private static final float MAX_TEXT_MINIMUM = 110f;

    /**
     * The first layout in which no amount has to break in the middle of the number (#563 W11):
     * portrait at the usual size when it fits, then smaller, then landscape.
     */
    private Layout layoutFor(TabularRenderModel model) {
        boolean[] landscapes = {false, false, true, true, true, true};
        float[] sizes = {9f, 8f, 9f, 8f, 7f, 6f};
        float[] weights = columnWidths(model.columns());
        for (int i = 0; i < sizes.length; i++) {
            float available = (landscapes[i] ? PageSize.A4.getHeight() : PageSize.A4.getWidth()) - 2 * MARGIN;
            float[] minimums = minimumWidths(model, sizes[i]);
            float spare = available - sum(minimums);
            if (spare >= 0) {
                return new Layout(landscapes[i], sizes[i], spread(weights, minimums, available, spare));
            }
        }
        return new Layout(true, 6f, minimumWidths(model, 6f));
    }

    /** The usual proportions when they fit; otherwise each minimum plus a share of what is left. */
    private static float[] spread(float[] weights, float[] minimums, float available, float spare) {
        float total = sum(weights);
        float[] usual = new float[weights.length];
        boolean fits = true;
        for (int i = 0; i < weights.length; i++) {
            usual[i] = available * weights[i] / total;
            fits &= usual[i] >= minimums[i];
        }
        if (fits) {
            return usual;
        }
        float[] widths = new float[weights.length];
        for (int i = 0; i < weights.length; i++) {
            widths[i] = minimums[i] + spare * weights[i] / total;
        }
        return widths;
    }

    /** Per column, the width of its longest unbreakable word (an amount is one word). */
    private float[] minimumWidths(TabularRenderModel model, float fontSize) {
        // Bold is the wider face, and headers and totals are bold.
        BaseFont face = FONT_TOTAL.getCalculatedBaseFont(true);
        List<String> totals = model.totalsRow();
        float[] widths = new float[model.columns().size()];
        for (int c = 0; c < widths.length; c++) {
            float longest = longestWord(face, model.columns().get(c).header(), fontSize);
            for (List<String> row : model.rows()) {
                longest = Math.max(longest, longestWord(face, c < row.size() ? row.get(c) : "", fontSize));
            }
            if (totals != null && c < totals.size()) {
                longest = Math.max(longest, longestWord(face, totals.get(c), fontSize));
            }
            boolean text = model.columns().get(c).align() == TabularRenderModel.Align.LEFT;
            widths[c] = CELL_PADDING + (text ? Math.min(longest, MAX_TEXT_MINIMUM) : longest);
        }
        return widths;
    }

    private static float longestWord(BaseFont face, String text, float fontSize) {
        float longest = 0f;
        if (text != null) {
            for (String word : text.split("\\s+")) {
                longest = Math.max(longest, face.getWidthPoint(word, fontSize));
            }
        }
        return longest;
    }

    private static float sum(float[] values) {
        float total = 0f;
        for (float v : values) {
            total += v;
        }
        return total;
    }

    private static Font sized(Font font, float size) {
        Font copy = new Font(font);
        copy.setSize(size);
        return copy;
    }

    /** LEFT columns (typically code/description text) get twice the relative width of RIGHT/CENTER. */
    private float[] columnWidths(List<TabularRenderModel.Column> columns) {
        float[] widths = new float[columns.size()];
        for (int i = 0; i < columns.size(); i++) {
            widths[i] = columns.get(i).align() == TabularRenderModel.Align.LEFT ? 2f : 1f;
        }
        return widths;
    }

    private int toPdfAlign(TabularRenderModel.Align align) {
        return switch (align) {
            case LEFT   -> Element.ALIGN_LEFT;
            case RIGHT  -> Element.ALIGN_RIGHT;
            case CENTER -> Element.ALIGN_CENTER;
        };
    }

    private void addCell(PdfPTable table, String text, Font font, int align,
                          boolean topBorder, Color bg) {
        PdfPCell cell = new PdfPCell(new Phrase(text != null ? text : "", font));
        cell.setHorizontalAlignment(align);
        cell.setPaddingBottom(3);
        cell.setPaddingTop(3);
        cell.setBorderWidth(0);
        if (topBorder) cell.setBorderWidthTop(0.5f);
        if (bg != null) cell.setBackgroundColor(bg);
        table.addCell(cell);
    }
}
