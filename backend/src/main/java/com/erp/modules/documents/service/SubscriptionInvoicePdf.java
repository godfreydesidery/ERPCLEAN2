package com.erp.modules.documents.service;

import com.erp.modules.documents.domain.entity.DocumentBranding;
import com.erp.modules.documents.render.DocumentPdfRenderer;
import com.erp.modules.documents.render.DocumentRenderModel;
import com.erp.modules.documents.render.DocumentRenderModel.BrandingBlock;
import com.erp.modules.documents.render.DocumentRenderModel.DocLine;
import com.erp.modules.documents.render.DocumentRenderModel.Layout;
import com.erp.modules.documents.render.DocumentRenderModel.MetaPair;
import com.erp.modules.documents.render.DocumentRenderModel.PartyBlock;
import com.erp.modules.documents.render.DocumentRenderModel.TotalRow;
import com.erp.modules.documents.repository.DocumentBrandingRepository;
import com.erp.modules.subscription.domain.dto.PaymentMethodDto;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoicePrintDto;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A subscription invoice as a PDF (ADR-0089). Rendered on request and never stored. The seller's
 * name, TIN and VRN are the ones copied when it was issued; only the logo and address are today's.
 * The caller has already checked who may see the invoice.
 */
@Service
@Transactional(readOnly = true)
public class SubscriptionInvoicePdf {

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final DocumentPdfRenderer renderer;
    private final DocumentBrandingRepository brandings;

    public SubscriptionInvoicePdf(DocumentPdfRenderer renderer,
                                  DocumentBrandingRepository brandings) {
        this.renderer = renderer;
        this.brandings = brandings;
    }

    public byte[] render(SubscriptionInvoicePrintDto print) {
        DocumentBranding branding = print.sellerCompanyId() == null ? null
                : brandings.findByCompanyId(print.sellerCompanyId()).orElse(null);
        return renderer.render(model(print, branding));
    }

    static DocumentRenderModel model(SubscriptionInvoicePrintDto print, DocumentBranding branding) {
        SubscriptionInvoiceDto inv = print.invoice();
        List<MetaPair> meta = new ArrayList<>();
        meta.add(new MetaPair("Invoice No.", inv.invoiceNo()));
        meta.add(new MetaPair("Issued", day(inv.issuedOn())));
        meta.add(new MetaPair("Due", day(inv.dueOn())));
        if (inv.planName() != null) {
            meta.add(new MetaPair("Plan", inv.planName()));
            meta.add(new MetaPair("Period",
                    day(inv.periodStart()) + " to " + day(inv.periodEnd())));
        }
        meta.add(new MetaPair("Currency", inv.currencyCode()));
        if (inv.paidOn() != null) {
            meta.add(new MetaPair("Paid on", day(inv.paidOn())));
        }

        List<DocLine> lines = inv.lines().stream()
                .map(l -> new DocLine(l.lineNo(), null, l.description(), l.quantity(), null,
                        l.unitPrice(), null, null, l.amount()))
                .toList();
        List<TotalRow> totals = new ArrayList<>(List.of(
                new TotalRow("Subtotal", inv.subtotal(), false),
                new TotalRow("VAT " + inv.vatRate().stripTrailingZeros().toPlainString() + "%",
                        inv.vatAmount(), false),
                new TotalRow("Total " + inv.currencyCode(), inv.total(), true)));
        if ("OPEN".equals(inv.status()) && inv.amountPaid().signum() > 0) {
            totals.add(new TotalRow("Paid", inv.amountPaid(), false));
            totals.add(new TotalRow("Balance " + inv.currencyCode(), inv.balance(), true));
        }

        SubscriptionInvoiceDto.Party buyer = inv.buyer();
        PartyBlock party = new PartyBlock(buyer.name(),
                buyer.vrn() == null ? List.of() : List.of("VRN: " + buyer.vrn()), buyer.tin());
        return new DocumentRenderModel(
                inv.planName() == null ? "INVOICE" : "SUBSCRIPTION INVOICE", seller(print, branding), meta,
                party, lines, List.of(), totals, inv.currencyCode(), Instant.now().toString(),
                "VOID".equals(inv.status()) ? "VOID" : null,
                new Layout(false, List.of(), null, null, "Description", howToPay(print)));
    }

    private static BrandingBlock seller(SubscriptionInvoicePrintDto print, DocumentBranding b) {
        List<String> address = b == null ? List.of() : filled(b.getAddressLine1(),
                b.getAddressLine2(), b.getCity(), b.getRegion(), b.getCountry());
        List<String> contact = b == null ? List.of()
                : filled(b.getContactPhone(), b.getContactEmail());
        SubscriptionInvoiceDto.Party seller = print.invoice().seller();
        return new BrandingBlock(seller.name(), null, seller.tin(), seller.vrn(), address,
                contact.isEmpty() ? null : String.join(" | ", contact), null,
                b == null ? null : b.getLogoDataUri(), null, null);
    }

    /** Empty once it is paid or void: nobody should pay it again. */
    private static List<String> howToPay(SubscriptionInvoicePrintDto print) {
        if (print.paymentMethods().isEmpty()) {
            return List.of();
        }
        return Stream.concat(print.paymentMethods().stream().map(PaymentMethodDto::oneLine),
                Stream.of("Please use the invoice number, " + print.invoice().invoiceNo()
                        + ", as the payment reference.")).toList();
    }

    private static List<String> filled(String... values) {
        return Stream.of(values).filter(s -> s != null && !s.isBlank()).toList();
    }

    private static String day(LocalDate d) {
        return d == null ? "-" : d.format(DAY);
    }
}
