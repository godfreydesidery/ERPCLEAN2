package com.erp.modules.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.documents.service.SubscriptionInvoicePdf;
import com.erp.modules.notifications.domain.entity.SubscriptionBillingEmail;
import com.erp.modules.notifications.repository.SubscriptionBillingEmailRepository;
import com.erp.modules.notifications.service.channel.ChannelAdapter.OutboundMessage;
import com.erp.modules.notifications.service.channel.SendFailure;
import com.erp.modules.subscription.domain.dto.PaymentMethodDto;
import com.erp.modules.subscription.domain.dto.SubscriptionBillingEmailPayload;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoicePrintDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class BillingEmailSenderTest {

    private final SubscriptionBillingEmailRepository emails =
            mock(SubscriptionBillingEmailRepository.class);
    private final SubscriptionInvoicePdf pdf = mock(SubscriptionInvoicePdf.class);
    private final PlatformMailer mailer = mock(PlatformMailer.class);
    private final BillingEmailSender sender = new BillingEmailSender(emails, pdf, mailer);
    private final SubscriptionBillingEmail email = new SubscriptionBillingEmail(5L, "INVOICE", 9L,
            null, "EVENT", "accounts@shop.example", null);

    @BeforeEach
    void found() {
        when(emails.findByIdAndOrganisationId(1L, 5L)).thenReturn(Optional.of(email));
        when(pdf.render(any())).thenReturn(new byte[] {1, 2, 3});
    }

    public static SubscriptionInvoicePrintDto print(boolean paid) {
        SubscriptionInvoiceDto invoice = new SubscriptionInvoiceDto("I1", "SUB-000007", "T1", "Shop",
                "BASIC", "Basic", "MONTHLY", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31),
                LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 31), "TZS",
                new BigDecimal("50000.00"), new BigDecimal("18.00"), new BigDecimal("9000.00"),
                new BigDecimal("59000.00"), paid ? "PAID" : "OPEN",
                paid ? LocalDate.of(2026, 12, 28) : null, null,
                new SubscriptionInvoiceDto.Party("Orbix Systems", "111-222-333", "40-000111-X"),
                new SubscriptionInvoiceDto.Party("Shop Ltd", "444-555-666", null),
                List.of(new SubscriptionInvoiceDto.Line(1, "BASIC", "Basic (Monthly)",
                        new BigDecimal("50000.00"),
                        null, null)), "SUBSCRIPTION",
                paid ? new BigDecimal("59000.00") : BigDecimal.ZERO,
                paid ? BigDecimal.ZERO : new BigDecimal("59000.00"), null);
        return new SubscriptionInvoicePrintDto(invoice, null, paid ? List.of() : List.of(
                new PaymentMethodDto("M1", "BANK", "CRDB Bank", "Orbix Systems", "0150111222333",
                        "Samora", "CORUTZTZ", "TZS", null, 1, true),
                new PaymentMethodDto("M2", "MOBILE_MONEY", "M-Pesa", "Orbix Systems", "0712000111",
                        null, null, null, "Lipa number", 2, true)));
    }

    private static SubscriptionBillingEmailPayload invoice(boolean paid) {
        return new SubscriptionBillingEmailPayload("INVOICE", 5L, 9L, null, null, null,
                "Orbix Systems", print(paid), null, null);
    }

    @Test
    void theInvoiceEmailSaysHowMuchByWhenAndHowToPay() throws Exception {
        sender.send(1L, invoice(false));

        ArgumentCaptor<OutboundMessage> sent = ArgumentCaptor.forClass(OutboundMessage.class);
        verify(mailer).sendOne(sent.capture());
        OutboundMessage m = sent.getValue();
        assertThat(m.to()).isEqualTo("accounts@shop.example");
        assertThat(m.senderName()).isEqualTo("Orbix Systems");
        assertThat(m.subject()).isEqualTo("Invoice SUB-000007 from Orbix Systems");
        assertThat(m.body()).contains("Amount to pay: TZS 59,000.00", "Due date: 31 Dec 2026",
                "CRDB Bank: 0150111222333, Orbix Systems, branch Samora, SWIFT CORUTZTZ",
                "M-Pesa: 0712000111, Orbix Systems. Lipa number",
                "use the invoice number, SUB-000007");
        assertThat(m.attachment().fileName()).isEqualTo("SUB-000007.pdf");
        assertThat(email.getStatus()).isEqualTo("SENT");
    }

    @Test
    void aPaidInvoiceNeverAsksForMoneyAgain() {
        assertThat(BillingEmailSender.body(invoice(true))).contains("It was paid on 28 Dec 2026.")
                .doesNotContain("Amount to pay", "How to pay");
    }

    @Test
    void thePaymentEmailConfirmsTheMoneyAndTheNewDate() {
        SubscriptionBillingEmailPayload p = new SubscriptionBillingEmailPayload("PAYMENT", 5L, 9L, 3L,
                null, null, "Orbix Systems", print(true), new SubscriptionBillingEmailPayload.Payment(
                        new BigDecimal("59000.00"), "TZS", LocalDate.of(2026, 12, 28),
                        LocalDate.of(2027, 1, 31), "TX-1"), null);
        assertThat(BillingEmailSender.subject(p)).isEqualTo("Payment received: TZS 59,000.00");
        assertThat(BillingEmailSender.body(p)).contains("paid until 31 Jan 2027", "TX-1",
                "Invoice SUB-000007 is now paid");
    }

    @Test
    void aRefusalFailsAndNoClearAnswerIsUnclear() throws Exception {
        doThrow(SendFailure.refused("The platform has no mail account turned on.", null))
                .when(mailer).sendOne(any());
        sender.send(1L, invoice(false));
        assertThat(email.getStatus()).isEqualTo("FAILED");
        assertThat(email.getProblem()).contains("no mail account");

        SubscriptionBillingEmail second = new SubscriptionBillingEmail(5L, "INVOICE", 9L, null, "E2",
                "a@b.example", null);
        when(emails.findByIdAndOrganisationId(2L, 5L)).thenReturn(Optional.of(second));
        doThrow(SendFailure.uncertain("No answer.", null)).when(mailer).sendOne(any());
        sender.send(2L, invoice(false));
        assertThat(second.getStatus()).isEqualTo("UNKNOWN");
    }

    @Test
    void withoutThePdfNothingIsSent() throws Exception {
        when(pdf.render(any())).thenThrow(new IllegalStateException("font"));
        sender.send(1L, invoice(false));
        verify(mailer, never()).sendOne(any());
        assertThat(email.getProblem()).isEqualTo("The invoice PDF could not be made.");
    }

    @Test
    void anEmailAlreadyDoneIsNotSentAgain() throws Exception {
        email.sent();
        sender.send(1L, invoice(false));
        verify(mailer, never()).sendOne(any());
    }
}
