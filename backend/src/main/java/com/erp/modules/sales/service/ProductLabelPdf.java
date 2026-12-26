package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PrintLabelsRequest.Kind;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.Barcode;
import com.lowagie.text.pdf.Barcode128;
import com.lowagie.text.pdf.BarcodeEAN;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfWriter;
import java.io.ByteArrayOutputStream;
import java.util.List;

/** Draws labels on A4, 3 across and 8 down (70 x 36 mm, the common 24-up sticker sheet). */
final class ProductLabelPdf {

    private static final float MM = 72f / 25.4f;
    private static final int COLUMNS = 3;
    private static final int ROWS = 8;
    private static final float WIDTH = 70 * MM;
    private static final float HEIGHT = 36 * MM;
    private static final float PAD = 4 * MM;

    private static final Font NAME = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);
    private static final Font SMALL = FontFactory.getFont(FontFactory.HELVETICA, 7);
    private static final Font PRICE_BIG = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 17);
    private static final Font PRICE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);

    /** One product's label; {@code price} and {@code barcode} may be null. */
    record Label(String name, String code, String unit, String price, String barcode, int copies) {}

    private ProductLabelPdf() {
    }

    static byte[] render(Kind kind, List<Label> labels) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 0, 0, 0, 0);
        PdfWriter writer = PdfWriter.getInstance(doc, out);
        doc.open();
        float top = PageSize.A4.getHeight() - (PageSize.A4.getHeight() - ROWS * HEIGHT) / 2;
        int n = 0;
        for (Label label : labels) {
            for (int copy = 0; copy < label.copies(); copy++, n++) {
                int cell = n % (COLUMNS * ROWS);
                if (n > 0 && cell == 0) {
                    doc.newPage();
                }
                draw(writer.getDirectContent(), kind, label, (cell % COLUMNS) * WIDTH,
                        top - (cell / COLUMNS + 1) * HEIGHT);
            }
        }
        doc.close();
        return out.toByteArray();
    }

    private static void draw(PdfContentByte cb, Kind kind, Label label, float x, float y) {
        float left = x + PAD;
        float right = x + WIDTH - PAD;
        ColumnText name = new ColumnText(cb);
        name.setSimpleColumn(new Phrase(label.name(), NAME), left, y + HEIGHT - PAD - 21, right,
                y + HEIGHT - PAD + 2, 10, Element.ALIGN_LEFT);
        name.go();
        String price = label.price() == null ? "No price set" : label.price();
        if (kind == Kind.SHELF) {
            float mid = y + HEIGHT - PAD - 38;
            text(cb, Element.ALIGN_LEFT, price, label.price() == null ? PRICE : PRICE_BIG, left, mid);
            text(cb, Element.ALIGN_RIGHT, "per " + label.unit(), SMALL, right, mid);
            barcode(cb, label.barcode(), left, y + PAD, right - left, 24);
        } else {
            barcode(cb, label.barcode(), left, y + PAD + 11, right - left, 30);
            text(cb, Element.ALIGN_LEFT, label.code(), SMALL, left, y + PAD);
            text(cb, Element.ALIGN_RIGHT, price, PRICE, right, y + PAD);
        }
    }

    private static void text(PdfContentByte cb, int align, String s, Font font, float x, float y) {
        ColumnText.showTextAligned(cb, align, new Phrase(s, font), x, y, 0);
    }

    private static void barcode(PdfContentByte cb, String value, float x, float y, float maxWidth,
                                float barHeight) {
        if (value == null) {
            return;
        }
        Barcode code;
        if (isEan13(value)) {
            code = new BarcodeEAN();
            code.setCodeType(Barcode.EAN13);
        } else if (value.chars().allMatch(c -> c >= 32 && c < 127)) {
            code = new Barcode128();
        } else {
            text(cb, Element.ALIGN_LEFT, value, SMALL, x, y);
            return;
        }
        code.setCode(value);
        code.setBarHeight(barHeight);
        code.setX(0.94f); // 0.33 mm, the nominal EAN bar width
        code.setSize(7);
        code.setBaseline(7);
        Rectangle size = code.getBarcodeSize();
        Image image = code.createImageWithBarcode(cb, null, null);
        if (size.getWidth() > maxWidth) {
            image.scaleAbsoluteWidth(maxWidth);
        }
        image.setAbsolutePosition(x, y);
        cb.addImage(image);
    }

    static boolean isEan13(String v) {
        if (!v.matches("[0-9]{13}")) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (v.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        }
        return (10 - sum % 10) % 10 == v.charAt(12) - '0';
    }
}
