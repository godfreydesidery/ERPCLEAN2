package com.erp.modules.documents.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.erp.modules.documents.render.DocumentPdfRenderer;
import com.erp.modules.documents.repository.DocumentBrandingRepository;
import com.erp.modules.subscription.domain.dto.PaymentMethodDto;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoicePrintDto;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class SubscriptionInvoicePdfTest {

    private final SubscriptionInvoicePdf pdf = new SubscriptionInvoicePdf(new DocumentPdfRenderer(),
            mock(DocumentBrandingRepository.class));

    private static SubscriptionInvoicePrintDto print(String status, LocalDate paidOn,
                                                     List<PaymentMethodDto> methods) {
        return new SubscriptionInvoicePrintDto(new SubscriptionInvoiceDto("I1", "SUB-000007", "T1",
                "Shop", "BASIC", "Basic", "MONTHLY", LocalDate.of(2027, 1, 1),
                LocalDate.of(2027, 1, 31), LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 31),
                "TZS", new BigDecimal("50000.00"), new BigDecimal("18.00"), new BigDecimal("9000.00"),
                new BigDecimal("59000.00"), status, paidOn, null,
                new SubscriptionInvoiceDto.Party("Orbix Systems", "111-222-333", "40-000111-X"),
                new SubscriptionInvoiceDto.Party("Shop Ltd", "444-555-666", null),
                List.of(new SubscriptionInvoiceDto.Line(1, "BASIC", "Basic (Monthly)",
                        new BigDecimal("50000.00"),
                        null, null)), "SUBSCRIPTION",
                "PAID".equals(status) ? new BigDecimal("59000.00") : BigDecimal.ZERO,
                "PAID".equals(status) ? BigDecimal.ZERO : new BigDecimal("59000.00"), null), null, methods);
    }

    private String text(SubscriptionInvoicePrintDto print) throws IOException {
        PdfReader reader = new PdfReader(pdf.render(print));
        try {
            return new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+", " ");
        } finally {
            reader.close();
        }
    }

    @Test
    void anUnpaidInvoiceShowsBothPartiesTheTotalAndHowToPay() throws IOException {
        String text = text(print("OPEN", null, List.of(new PaymentMethodDto("M1", "BANK", "CRDB Bank",
                "Orbix Systems", "0150111222333", null, null, "TZS", null, 1, true))));
        assertThat(text).contains("SUBSCRIPTION INVOICE", "SUB-000007", "31 Dec 2026", "Orbix Systems",
                "TIN: 111-222-333", "VRN: 40-000111-X", "Shop Ltd", "TIN: 444-555-666",
                "Basic (Monthly)", "VAT 18%", "9,000.00", "59,000.00", "How to pay", "0150111222333");
    }

    @Test
    void aPaidInvoiceSaysSoAndDoesNotAskForMoney() throws IOException {
        assertThat(text(print("PAID", LocalDate.of(2026, 12, 28), List.of())))
                .contains("Paid on", "28 Dec 2026").doesNotContain("How to pay");
    }

    @Test
    void aVoidInvoiceIsMarked() throws IOException {
        assertThat(text(print("VOID", null, List.of()))).contains("VOID");
    }
}
