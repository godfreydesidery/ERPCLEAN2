package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.sales.domain.dto.PrintLabelsRequest.Kind;
import com.erp.modules.sales.service.ProductLabelPdf.Label;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProductLabelPdfTest {

    private static final List<Label> LABELS = List.of(
            new Label("Sugar (loose)", "SUG", "Kilogram", "TZS 3,000", "2900000006676", 20),
            new Label("A very long product name that needs two lines on the label 500ml", "LONG-01",
                    "Piece", "TZS 1,250,000", "6001087340014", 3),
            new Label("Code 128 item", "C128", "Piece", null, "ABC-12345", 2));

    @Test
    void twentyFourToAPage() throws Exception {
        for (Kind kind : Kind.values()) {
            byte[] pdf = ProductLabelPdf.render(kind, LABELS);
            Files.write(Path.of("target", "labels-" + kind + ".pdf"), pdf);
            PdfReader reader = new PdfReader(pdf);
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
            String page2 = new PdfTextExtractor(reader).getTextFromPage(2);
            assertThat(page2).contains("No price set").doesNotContain("Sugar");
        }
    }

    @Test
    void onlyARealEan13IsDrawnAsOne() {
        assertThat(ProductLabelPdf.isEan13("6001087340014")).isTrue();
        assertThat(ProductLabelPdf.isEan13("6001087340015")).isFalse();
        assertThat(ProductLabelPdf.isEan13("600108734001")).isFalse();
    }
}
