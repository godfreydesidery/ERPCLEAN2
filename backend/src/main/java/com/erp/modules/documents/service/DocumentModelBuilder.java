package com.erp.modules.documents.service;

import com.erp.modules.ap.domain.dto.ApDebitNotePrintDto;
import com.erp.modules.ar.domain.dto.ArCreditNoteDto;
import com.erp.modules.ar.domain.dto.ArInvoiceDto;
import com.erp.modules.ar.domain.dto.ArStatementDto;
import com.erp.modules.documents.domain.entity.DocumentBranding;
import com.erp.modules.documents.render.DocumentRenderModel;
import com.erp.modules.documents.render.DocumentRenderModel.BrandingBlock;
import com.erp.modules.documents.render.DocumentRenderModel.DocLine;
import com.erp.modules.documents.render.DocumentRenderModel.Layout;
import com.erp.modules.documents.render.DocumentRenderModel.MetaPair;
import com.erp.modules.documents.render.DocumentRenderModel.PartyBlock;
import com.erp.modules.documents.render.DocumentRenderModel.TaxRow;
import com.erp.modules.documents.render.DocumentRenderModel.TotalRow;
import com.erp.modules.hr.domain.dto.PayslipPrintDto;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.purchases.domain.dto.GoodsReceiptPrintDto;
import com.erp.modules.purchases.domain.dto.GoodsReceiptPrintLineDto;
import com.erp.modules.purchases.domain.dto.GoodsReceiptVatBandDto;
import com.erp.modules.purchases.domain.dto.PurchaseOrderDto;
import com.erp.modules.purchases.domain.dto.PurchaseOrderLineDto;
import com.erp.modules.purchases.domain.dto.PurchaseReturnPrintDto;
import com.erp.modules.purchases.domain.dto.PurchaseReturnPrintLineDto;
import com.erp.modules.reporting.export.StatementRenderModel;
import com.erp.modules.reporting.export.StatementRenderModel.Row;
import com.erp.modules.sales.domain.dto.DeliveryDto;
import com.erp.modules.sales.domain.dto.DeliveryLineDto;
import com.erp.modules.sales.domain.dto.QuotationDto;
import com.erp.modules.sales.domain.dto.QuotationLineDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.platform.common.tax.VatFacts;
import com.erp.platform.common.time.BusinessZone;
import com.erp.platform.common.time.CompanyCalendar;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Per-DocumentType: source DTO → DocumentRenderModel / StatementRenderModel (ADR-0023 D-5).
 * Reads amounts from the source DTO — no recomputation (NFR-DOC-02 / BR-DOC-09).
 */
@Component
public class DocumentModelBuilder {

    private final ObjectMapper objectMapper;
    private final CompanyRepository companies;
    private final CompanyCalendar calendar;
    private final CustomerPrintQuery customerPrint;
    private final VatFacts vatFacts;

    public DocumentModelBuilder(ObjectMapper objectMapper, CompanyRepository companies, CompanyCalendar calendar,
                                CustomerPrintQuery customerPrint, VatFacts vatFacts) {
        this.objectMapper = objectMapper;
        this.companies = companies;
        this.calendar  = calendar;
        this.customerPrint = customerPrint;
        this.vatFacts = vatFacts;
    }

    // -------------------------------------------------------------------------
    // INVOICE (ADR-0023 D-5)
    // -------------------------------------------------------------------------

    public DocumentRenderModel buildInvoice(SalesInvoiceDto inv,
                                             List<SalesInvoiceLineDto> lines,
                                             DocumentBranding branding,
                                             String title) {
        boolean isVoid = "VOID".equalsIgnoreCase(
                inv.status() != null ? inv.status().name() : "");

        BrandingBlock brand = toBrandingBlock(branding);

        List<MetaPair> meta = new ArrayList<>();
        meta.add(new MetaPair("Invoice No.", inv.invoiceNumber()));
        if (inv.finalisedAt() != null) meta.add(new MetaPair("Date", when(inv.finalisedAt(), zoneFor(branding))));
        if (inv.customerName() != null) meta.add(new MetaPair("Customer", inv.customerName()));
        if (inv.currency() != null) meta.add(new MetaPair("Currency", inv.currency()));
        if (inv.agentName() != null) meta.add(new MetaPair("Agent", inv.agentName()));
        // ADR-0087: patient text old tills put in the notes never prints.
        String notes = com.erp.platform.common.domain.PatientNotes.strip(inv.notes());
        if (notes != null) meta.add(new MetaPair("Notes", notes));

        String relief = vatReliefNote(inv);
        if (relief != null) meta.add(new MetaPair("VAT", relief));

        // The buyer as copied on the day of sale (G-18). Invoices finalised before that have the name
        // only: printing today's TIN on them would claim something the original did not show.
        PartyBlock party = inv.buyerName() != null
                ? CustomerPrintQuery.party(inv.buyerName(), inv.buyerAddress(), inv.buyerVrn(),
                        inv.buyerTin())
                : new PartyBlock(inv.customerName(), List.of(), null);

        List<DocLine> docLines = new ArrayList<>();
        for (SalesInvoiceLineDto l : lines) {
            docLines.add(new DocLine(
                    l.lineNo(), l.productCode(), l.productName(),
                    l.quantity(), l.unitName(),
                    l.unitPriceAmount(), l.lineDiscountAmount(),
                    l.vatStatus() != null ? l.vatStatus().name() : null,
                    l.grossAmount()));
        }

        // Tax summary from JSONB tax_summary (JSON array of band objects)
        List<TaxRow> taxRows = parseTaxSummary(inv.taxSummary());

        List<TotalRow> totals = new ArrayList<>();
        totals.add(new TotalRow("Net Total", inv.netTotalAmount(), false));
        totals.add(new TotalRow("VAT Total", inv.vatTotalAmount(), false));
        totals.add(new TotalRow("Gross Total", inv.grossTotalAmount(), true));

        return new DocumentRenderModel(invoiceTitle(inv, title), brand, meta, party, docLines,
                taxRows, totals, inv.currency(), printedNow(branding),
                isVoid ? "VOID" : null, Layout.plain());
    }

    /** Why the invoice carries no VAT, with the document that proves it; null for an ordinary sale. */
    private static String vatReliefNote(SalesInvoiceDto inv) {
        if (inv.vatReliefKind() == null) {
            return null;
        }
        return switch (inv.vatReliefKind()) {
            case EXEMPT_CUSTOMER -> "Exempt — certificate " + inv.vatReliefRef();
            case EXPORT -> "Export, zero-rated — document " + inv.vatReliefRef();
        };
    }

    /**
     * A company that is not registered for VAT may not issue a "tax invoice". An invoice that did
     * charge VAT keeps its title, so a reprint from before the company left VAT stays true.
     */
    private String invoiceTitle(SalesInvoiceDto inv, String title) {
        boolean noVat = inv.vatTotalAmount() == null || inv.vatTotalAmount().signum() == 0;
        return noVat && title != null && "TAX INVOICE".equalsIgnoreCase(title.trim())
                && !vatFacts.registered(inv.companyId()) ? "INVOICE" : title;
    }

    // -------------------------------------------------------------------------
    // PURCHASE_ORDER (ADR-0023 D-5)
    // -------------------------------------------------------------------------

    public DocumentRenderModel buildPurchaseOrder(PurchaseOrderDto po,
                                                   List<PurchaseOrderLineDto> lines,
                                                   DocumentBranding branding,
                                                   String title) {
        boolean isVoid = "VOID".equalsIgnoreCase(
                po.status() != null ? po.status().name() : "");

        BrandingBlock brand = toBrandingBlock(branding);

        List<MetaPair> meta = new ArrayList<>();
        meta.add(new MetaPair("PO No.", po.orderNumber()));
        if (po.orderedAt() != null) meta.add(new MetaPair("Date", when(po.orderedAt(), zoneFor(branding))));
        if (po.expectedDate() != null) meta.add(new MetaPair("Expected", when(po.expectedDate(), zoneFor(branding))));
        if (po.supplierName() != null) meta.add(new MetaPair("Supplier", po.supplierName()));
        if (po.currency() != null) meta.add(new MetaPair("Currency", po.currency()));
        if (po.notes() != null) meta.add(new MetaPair("Notes", po.notes()));

        PartyBlock party = new PartyBlock(po.supplierName(), List.of(), null);

        List<DocLine> docLines = new ArrayList<>();
        for (PurchaseOrderLineDto l : lines) {
            docLines.add(new DocLine(
                    l.lineNo(), l.productCode(), l.productName(),
                    l.orderedQty(), l.unitName(),
                    l.unitCostAmount(), null, null,
                    l.lineTotalAmount()));
        }

        List<TotalRow> totals = new ArrayList<>();
        if (po.orderTotalAmount() != null) {
            totals.add(new TotalRow("Order Total", po.orderTotalAmount(), true));
        }

        return new DocumentRenderModel(title, brand, meta, party, docLines,
                List.of(), totals, po.currency(), printedNow(branding),
                isVoid ? "VOID" : null, Layout.plain());
    }

    // -------------------------------------------------------------------------
    // GOODS_RECEIPT — priced (ADR-0023 D-5 as amended 2026-08-12 / BR-DOC-07 as amended)
    //
    // Kilimanjaro K2: the GRN prints the per-line cost and the receipt value. The original qty-only
    // rule assumed a supplier copy; in practice the GRN is the internal receiving document the
    // storekeeper and the accounts clerk check the delivery and the supplier bill against, and a GRN
    // with no values cannot be checked against anything.
    //
    // Kilimanjaro K9 (2026-08-12) takes it the rest of the way to the note the client signs: item
    // code, selling price, previous cost price and the margin between them per line; VAT bands and a
    // Net / VAT / Rounding / Total foot; and the five-way sign-off row (Prepared / Checked / Auth. /
    // Accounts / Security). No schema moved for any of it — GoodsReceiptPrintQuery resolves the
    // derived columns from data the system already keeps.
    //
    // Every figure here is COPIED, never derived (BR-DOC-02 / BR-DOC-09). The one arithmetic step
    // below is scaling a stored VAT RATE fraction to a percentage for display, which is formatting.
    //
    // The DELIVERY_NOTE (below) shares this builder/renderer pair and deliberately stays qty-only —
    // it is a shipment document (ADR-0021 D-7) and must not disclose prices to whoever signs for it.
    // -------------------------------------------------------------------------

    public DocumentRenderModel buildGoodsReceipt(GoodsReceiptPrintDto gr,
                                                  DocumentBranding branding,
                                                  String title,
                                                  String printedByName) {
        boolean isVoid = "VOID".equalsIgnoreCase(gr.status() != null ? gr.status() : "");

        BrandingBlock brand = toBrandingBlock(branding);

        List<MetaPair> meta = new ArrayList<>();
        meta.add(new MetaPair("G.R.N. No.", gr.receiptNumber()));
        if (gr.receivedAt() != null) meta.add(new MetaPair("GRN Date", when(gr.receivedAt(), zoneFor(branding))));
        if (gr.purchaseOrderNumber() != null) meta.add(new MetaPair("Order No.", gr.purchaseOrderNumber()));
        // The renderer never reads model.currency(), so a priced document must state its currency as
        // a meta pair or the printed amounts are unlabelled figures.
        if (gr.currency() != null) meta.add(new MetaPair("Currency", gr.currency()));
        if (gr.branchName() != null) meta.add(new MetaPair("Branch", gr.branchName()));
        if (gr.notes() != null) meta.add(new MetaPair("Notes", gr.notes()));

        // Supplier block: name, then whatever address the supplier master actually holds, then TIN.
        // Fall back to a blank name rather than printing an internal database id on a document a
        // human reads.
        PartyBlock party = new PartyBlock(
                gr.supplierName() != null ? gr.supplierName() : "",
                gr.supplierAddressLines() != null ? gr.supplierAddressLines() : List.of(),
                gr.supplierTin());

        List<DocLine> docLines = new ArrayList<>();
        for (GoodsReceiptPrintLineDto l : gr.lines()) {
            docLines.add(new DocLine(
                    l.lineNo(), l.productCode(), l.productName(),
                    l.receivedQty(), l.unitName(),
                    l.costPrice(),
                    // A goods receipt has no discount concept — leaving this null tells the renderer
                    // to drop the Discount column instead of printing an empty one (K2).
                    null,
                    null,
                    l.amount(),
                    l.sellingPrice(), l.lastCostPrice(), l.marginPercent()));
        }

        // Band table at the foot, one row per VAT status, so the goods value behind the VAT figure
        // is visible rather than asserted. Rate travels as the stored fraction; the renderer shows a
        // percentage, so scale it here — the one place that knows it is a rate and not an amount.
        List<TaxRow> taxRows = new ArrayList<>();
        for (GoodsReceiptVatBandDto b : gr.vatBands()) {
            taxRows.add(new TaxRow(
                    b.vatStatus(), b.goodsValue(),
                    b.rate() != null ? b.rate().movePointRight(2) : null,
                    b.vatAmount()));
        }

        // Net / VAT / Rounding / Total — the foot the client reconciles against. Every figure is
        // copied from the print DTO, which resolved it in the purchases module (BR-DOC-02/09).
        List<TotalRow> totals = new ArrayList<>();
        totals.add(new TotalRow("Net Amount", gr.netAmount(), false));
        // No bands means the company prints no VAT on receiving at all (V105 NONE, ADR-0063), and a
        // "Vat Amount 0.00" line would undo exactly what that setting was chosen for: a business
        // that is not VAT registered has NO VAT here, not zero VAT, and a row of zeros invites the
        // reader to wonder what went wrong. Read off the bands rather than a new DTO field, so this
        // stays a presentation choice and the documents module still derives no amount (BR-DOC-02).
        if (!gr.vatBands().isEmpty()) {
            totals.add(new TotalRow("Vat Amount", gr.vatAmount(), false));
        }
        totals.add(new TotalRow("Rounding Amount", gr.roundingAmount(), false));
        totals.add(new TotalRow("Total Amount", gr.totalAmount(), true));

        // Sign-off row. "Prepared By" is the only one the system knows — it is the user who received
        // the stock — so it prints their name above the rule; the rest are ruled blanks for wet
        // signatures, which is exactly what the paper process wants.
        List<String> signatories = List.of(
                gr.preparedByName() != null && !gr.preparedByName().isBlank()
                        ? "Prepared By: " + gr.preparedByName()
                        : "Prepared By",
                "Checked By", "Auth. By", "Accounts", "Security");

        Layout layout = new Layout(true, signatories, printFooter(gr, printedByName, branding));

        return new DocumentRenderModel(title, brand, meta, party, docLines,
                taxRows, totals,
                gr.currency(),
                printedNow(branding), isVoid ? "VOID" : null, layout);
    }

    /**
     * The print footprint: who printed this copy, when, and from where. A GRN circulates as paper and
     * gets reprinted; without it, two copies showing different figures (because a price list moved
     * between prints) are indistinguishable.
     */
    private String printFooter(GoodsReceiptPrintDto gr, String printedByName,
                               DocumentBranding branding) {
        ZonedDateTime now = ZonedDateTime.now(zoneFor(branding));
        StringBuilder sb = new StringBuilder("Printed On: ").append(PRINT_DATE.format(now))
                .append("    Printed At: ").append(PRINT_TIME.format(now));
        if (printedByName != null && !printedByName.isBlank()) {
            sb.append("    Printed By: ").append(printedByName);
        }
        if (gr.branchName() != null && !gr.branchName().isBlank()) {
            sb.append("    Printed From: ").append(gr.branchName());
        }
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // PURCHASE RETURN / DEBIT NOTE — stream-only (Kilimanjaro: "cannot print purchase return")
    //
    // Same renderer and the same face as the GRN it reverses: letterhead, the meta block beside the
    // supplier block, priced lines with the item code, the Net / VAT / Total foot and a ruled
    // sign-off row. It is never logged to generated_documents — the purchase-return export endpoint
    // streams it and stores nothing. (The AP debit note the return raises prints separately, as the
    // DEBIT_NOTE document type — buildDebitNote.)
    // Every figure is copied from PurchaseReturnPrintDto (BR-DOC-02 / BR-DOC-09).
    // -------------------------------------------------------------------------

    /** Title printed on the purchase return. Fixed: the stream-only print reads no template row. */
    public static final String PURCHASE_RETURN_TITLE = "PURCHASE RETURN / DEBIT NOTE";

    private static final DateTimeFormatter PRINT_DATE =
            DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter PRINT_TIME =
            DateTimeFormatter.ofPattern("h:mm:ss a", Locale.ENGLISH);

    public DocumentRenderModel buildPurchaseReturn(PurchaseReturnPrintDto pr,
                                                    DocumentBranding branding,
                                                    String printedByName,
                                                    Instant now) {
        BrandingBlock brand = toBrandingBlock(branding);

        List<MetaPair> meta = new ArrayList<>();
        meta.add(new MetaPair("Return No.", pr.returnNumber()));
        if (pr.returnDate() != null) meta.add(new MetaPair("Return Date", pr.returnDate()));
        if (pr.status() != null) meta.add(new MetaPair("Status", pr.status()));
        if (pr.goodsReceiptNumber() != null) meta.add(new MetaPair("G.R.N. No.", pr.goodsReceiptNumber()));
        if (pr.purchaseOrderNumber() != null) meta.add(new MetaPair("Order No.", pr.purchaseOrderNumber()));
        if (pr.debitNoteNumber() != null) meta.add(new MetaPair("Debit Note No.", pr.debitNoteNumber()));
        // The renderer never reads model.currency(): a priced document states it as a meta pair.
        if (pr.currency() != null) meta.add(new MetaPair("Currency", pr.currency()));
        if (pr.branchName() != null) meta.add(new MetaPair("Branch", pr.branchName()));
        if (pr.reason() != null) meta.add(new MetaPair("Reason", pr.reason()));

        // Supplier block: name, address, then VRN as its own line (the renderer prints the TIN).
        List<String> supplierLines = new ArrayList<>(pr.supplierAddressLines());
        if (pr.supplierVrn() != null) supplierLines.add("VRN: " + pr.supplierVrn());
        PartyBlock party = new PartyBlock(
                pr.supplierName() != null ? pr.supplierName() : "", supplierLines, pr.supplierTin());

        List<DocLine> docLines = new ArrayList<>();
        for (PurchaseReturnPrintLineDto l : pr.lines()) {
            // Quantity, unit and cost all in the LINE's unit — what the supplier counts back.
            docLines.add(new DocLine(
                    l.lineNo(), l.productCode(), l.productName(),
                    l.returnedQty(), l.unitName(),
                    l.unitCost(), null, null, l.lineValue()));
        }

        List<TotalRow> totals = new ArrayList<>();
        totals.add(new TotalRow("Net Amount", pr.netAmount(), false));
        // No VAT row when the return carries none — "VAT 0.00" reads as a fault, not a fact.
        if (pr.hasVat()) {
            totals.add(new TotalRow("VAT Amount", pr.vatAmount(), false));
        }
        totals.add(new TotalRow("Total Amount", pr.totalAmount(), true));

        List<String> signatories = List.of(
                pr.preparedByName() != null ? "Prepared By: " + pr.preparedByName() : "Prepared By",
                "Authorised By",
                "Received by Supplier");

        ZoneId zone = zoneOrDefault(pr.timeZone());
        String printedOn = PRINT_DATE.format(now.atZone(zone));
        String printedAt = PRINT_TIME.format(now.atZone(zone));
        StringBuilder footer = new StringBuilder("Printed On: ").append(printedOn)
                .append("    Printed At: ").append(printedAt);
        if (printedByName != null && !printedByName.isBlank()) {
            footer.append("    Printed By: ").append(printedByName);
        }
        if (pr.branchName() != null && !pr.branchName().isBlank()) {
            footer.append("    Printed From: ").append(pr.branchName());
        }
        Layout layout = new Layout(true, signatories, footer.toString());

        // A DRAFT has not left stock and has no debit note yet; stamp it so the paper cannot pass
        // for a confirmed return.
        return new DocumentRenderModel(PURCHASE_RETURN_TITLE, brand, meta, party, docLines,
                List.of(), totals, pr.currency(), printedOn + " " + printedAt,
                pr.isDraft() ? "DRAFT - NOT CONFIRMED" : null, layout);
    }

    private static ZoneId zoneOrDefault(String timeZone) {
        return BusinessZone.parse(timeZone);
    }

    // -------------------------------------------------------------------------
    // Printed dates — the company's zone, dd-MMM-yyyy (owner ruling 2026-10-10: store UTC,
    // display in the time zone; never a raw ISO "2026-10-10T03:21:19Z" on paper).
    // -------------------------------------------------------------------------

    /** The zone of the company whose branding heads the document; Dar es Salaam when unknown. */
    private ZoneId zoneFor(DocumentBranding branding) {
        return calendar.zoneOf(branding != null ? branding.getCompanyId() : null);
    }

    /** "Generated" stamp: now, in the company's zone. */
    private String printedNow(DocumentBranding branding) {
        return BusinessZone.formatDateTime(ZonedDateTime.now(zoneFor(branding)));
    }

    /**
     * A document date for print: an instant (or its ISO string, as some DTOs carry it) becomes
     * {@code dd-MMM-yyyy HH:mm} in {@code zone}; a calendar date becomes {@code dd-MMM-yyyy}.
     * Anything unparseable prints as given rather than failing the document.
     */
    static String when(Object value, ZoneId zone) {
        if (value == null) {
            return "";
        }
        if (value instanceof Instant i) {
            return BusinessZone.formatDateTime(i, zone);
        }
        if (value instanceof java.time.OffsetDateTime o) {
            return BusinessZone.formatDateTime(o.toInstant(), zone);
        }
        if (value instanceof java.time.LocalDate d) {
            return PRINT_DATE.format(d);
        }
        String s = value.toString();
        try {
            return BusinessZone.formatDateTime(Instant.parse(s), zone);
        } catch (java.time.format.DateTimeParseException notAnInstant) {
            try {
                return PRINT_DATE.format(java.time.LocalDate.parse(s));
            } catch (java.time.format.DateTimeParseException notADate) {
                return s;
            }
        }
    }

    // -------------------------------------------------------------------------
    // DELIVERY_NOTE — qty-only, no prices (ADR-0023 D-5 / ADR-0021 D-7 / BR-DOC-07)
    // -------------------------------------------------------------------------

    public DocumentRenderModel buildDeliveryNote(DeliveryDto del,
                                                  List<DeliveryLineDto> lines,
                                                  DocumentBranding branding,
                                                  String title) {
        BrandingBlock brand = toBrandingBlock(branding);

        List<MetaPair> meta = new ArrayList<>();
        meta.add(new MetaPair("Delivery No.", del.deliveryNumber()));
        if (del.deliveryDate() != null) meta.add(new MetaPair("Date", when(del.deliveryDate(), zoneFor(branding))));
        if (del.salesOrderUid() != null) meta.add(new MetaPair("Sales Order", del.salesOrderUid()));
        if (del.notes() != null) meta.add(new MetaPair("Notes", del.notes()));

        // The DTO holds the customer's id only.
        PartyBlock party = customerPrint.customer(del.companyId(), del.customerId());

        // qty-only: no prices
        List<DocLine> docLines = new ArrayList<>();
        for (DeliveryLineDto l : lines) {
            docLines.add(new DocLine(
                    l.lineNo(), l.productCode(), l.productName(),
                    l.qtyDelivered(), l.unitName(),
                    null, null, null, null));
        }

        return new DocumentRenderModel(title, brand, meta, party, docLines,
                List.of(), List.of(), null, printedNow(branding), null, Layout.plain());
    }

    // -------------------------------------------------------------------------
    // CREDIT_NOTE (ADR-0023 D-5)
    // -------------------------------------------------------------------------

    public DocumentRenderModel buildCreditNote(ArCreditNoteDto cn,
                                               DocumentBranding branding,
                                               String title) {
        BrandingBlock brand = toBrandingBlock(branding);

        List<MetaPair> meta = new ArrayList<>();
        meta.add(new MetaPair("Credit Note No.", cn.creditNoteNumber()));
        if (cn.noteDate() != null) meta.add(new MetaPair("Date", when(cn.noteDate(), zoneFor(branding))));
        if (cn.reason() != null) meta.add(new MetaPair("Reason", cn.reason()));
        if (cn.currency() != null) meta.add(new MetaPair("Currency", cn.currency()));

        CustomerPrintQuery.OriginalInvoice original =
                customerPrint.originalInvoice(cn.companyId(), cn.arInvoiceId());
        if (original != null) {
            meta.add(new MetaPair("Original Invoice", original.number()));
            if (original.date() != null) {
                meta.add(new MetaPair("Invoice Date", when(original.date(), zoneFor(branding))));
            }
        }

        PartyBlock party = customerPrint.customer(cn.companyId(), cn.customerId());

        // Single credited amount as one line
        List<DocLine> docLines = List.of(new DocLine(
                1, "CN", "Credit note", BigDecimal.ONE, "EA",
                cn.netAmount(), null, null, cn.netAmount()));

        List<TotalRow> totals = new ArrayList<>();
        totals.add(new TotalRow("Net Amount", cn.netAmount(), false));
        totals.add(new TotalRow("VAT Amount", cn.vatAmount(), false));
        totals.add(new TotalRow("Total Credit", cn.amount(), true));

        return new DocumentRenderModel(title, brand, meta, party, docLines,
                List.of(), totals, cn.currency(), printedNow(branding), null, Layout.plain());
    }

    // -------------------------------------------------------------------------
    // PAYSLIP (P-06) — handed to the employee
    //
    // The line table lists what was earned and what was taken off, one row each, with the code
    // column naming the kind ("Earning" / "Deduction") so the two read apart; the foot carries the
    // gross, total deductions and net pay. Employer contributions are information, not deductions,
    // so they sit in the header block with the year-to-date figures — never in the table the net
    // pay is read off. Every figure is copied from PayslipPrintDto (BR-DOC-02 / BR-DOC-09).
    // -------------------------------------------------------------------------

    public DocumentRenderModel buildPayslip(PayslipPrintDto p, DocumentBranding branding, String title) {
        BrandingBlock brand = toBrandingBlock(branding);

        List<MetaPair> meta = new ArrayList<>();
        meta.add(new MetaPair("Payslip No.", p.payslipNumber()));
        String period = payPeriod(p.periodYear(), p.periodMonth());
        if (period != null) meta.add(new MetaPair("Pay Period", period));
        if (p.payDate() != null) meta.add(new MetaPair("Pay Date", when(p.payDate(), zoneFor(branding))));
        if (p.runNumber() != null) meta.add(new MetaPair("Payroll Run", p.runNumber()));
        if (p.currency() != null) meta.add(new MetaPair("Currency", p.currency()));
        if (p.payeeMethod() != null) {
            meta.add(new MetaPair("Paid By", p.payeeBankName() != null
                    ? p.payeeMethod() + " — " + p.payeeBankName() : p.payeeMethod()));
        }
        for (PayslipPrintDto.Item e : p.employerContributions()) {
            meta.add(new MetaPair("Employer " + e.label(), money(e.amount())));
        }
        if (p.ytdGross() != null) meta.add(new MetaPair("YTD Gross", money(p.ytdGross())));
        if (p.ytdPaye() != null) meta.add(new MetaPair("YTD PAYE", money(p.ytdPaye())));
        if (p.ytdNssfEmployee() != null) meta.add(new MetaPair("YTD NSSF", money(p.ytdNssfEmployee())));
        if (p.ytdNet() != null) meta.add(new MetaPair("YTD Net", money(p.ytdNet())));

        List<String> employeeLines = new ArrayList<>();
        if (p.employeeNumber() != null) employeeLines.add("Employee No.: " + p.employeeNumber());
        if (p.departmentName() != null) employeeLines.add("Department: " + p.departmentName());
        PartyBlock party = new PartyBlock(p.employeeName() != null ? p.employeeName() : "",
                employeeLines, null);

        List<DocLine> docLines = new ArrayList<>();
        int n = 0;
        for (PayslipPrintDto.Item e : p.earnings()) {
            docLines.add(new DocLine(++n, "Earning", e.label(), null, null, null, null, null, e.amount()));
        }
        for (PayslipPrintDto.Item d : p.deductions()) {
            docLines.add(new DocLine(++n, "Deduction", d.label(), null, null, null, null, null, d.amount()));
        }

        List<TotalRow> totals = new ArrayList<>();
        totals.add(new TotalRow("Gross Pay", p.grossAmount(), false));
        totals.add(new TotalRow("Total Deductions", p.deductionAmount(), false));
        totals.add(new TotalRow("Net Pay", p.netAmount(), true));

        Layout layout = new Layout(true, List.of("Employee Signature", "Authorised By"), null,
                "Type", "Description");
        return new DocumentRenderModel(title, brand, meta, party, docLines,
                List.of(), totals, p.currency(), printedNow(branding),
                "REVERSED".equals(p.runStatus()) ? "REVERSED" : null, layout);
    }

    /** "June 2026" — the month the payroll run covers; null when the run is unknown. */
    static String payPeriod(Short year, Short month) {
        if (year == null || month == null || month < 1 || month > 12) {
            return null;
        }
        return java.time.Month.of(month).getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + year;
    }

    private static String money(BigDecimal amount) {
        return amount == null ? "" : String.format("%,.2f", amount);
    }

    // -------------------------------------------------------------------------
    // DEBIT_NOTE — AP debit note (P-22 / S-05)
    //
    // The supplier-facing note: who it is to (name, address, TIN, VRN), what it refers to (the bill
    // it was raised against, the purchase return it came from, the bills it has been applied to)
    // and the amount, with VAT shown only when the note carries some. A debit note stores no lines —
    // one amount and a reason — so it prints as one line, like the credit note. The purchase return
    // itself prints its own itemised "PURCHASE RETURN / DEBIT NOTE" (buildPurchaseReturn).
    // Every figure is copied from ApDebitNotePrintDto (BR-DOC-02 / BR-DOC-09).
    // -------------------------------------------------------------------------

    public DocumentRenderModel buildDebitNote(ApDebitNotePrintDto dn, DocumentBranding branding,
                                              String title) {
        BrandingBlock brand = toBrandingBlock(branding);

        List<MetaPair> meta = new ArrayList<>();
        meta.add(new MetaPair("Debit Note No.", dn.debitNoteNumber()));
        if (dn.noteDate() != null) meta.add(new MetaPair("Date", when(dn.noteDate(), zoneFor(branding))));
        if (dn.currency() != null) meta.add(new MetaPair("Currency", dn.currency()));
        if (dn.billNumber() != null) meta.add(new MetaPair("Bill No.", dn.billNumber()));
        if (dn.supplierInvoiceNo() != null) meta.add(new MetaPair("Your Invoice No.", dn.supplierInvoiceNo()));
        if (dn.purchaseReturnNumber() != null) meta.add(new MetaPair("Purchase Return", dn.purchaseReturnNumber()));
        List<String> applied = dn.appliedToBills().stream()
                .filter(b -> !b.equals(dn.billNumber())).toList();
        if (!applied.isEmpty()) meta.add(new MetaPair("Applied To", String.join(", ", applied)));

        List<String> supplierLines = new ArrayList<>(dn.supplierAddressLines());
        if (dn.supplierVrn() != null) supplierLines.add("VRN: " + dn.supplierVrn());
        PartyBlock party = new PartyBlock(dn.supplierName() != null ? dn.supplierName() : "",
                supplierLines, dn.supplierTin());

        List<DocLine> docLines = List.of(new DocLine(1, null,
                dn.reason() != null && !dn.reason().isBlank() ? dn.reason() : "Debit note",
                null, null, null, null, null, dn.netAmount()));

        List<TotalRow> totals = new ArrayList<>();
        totals.add(new TotalRow("Net Amount", dn.netAmount(), false));
        // No VAT row when the note carries none — "VAT 0.00" reads as a fault, not a fact.
        if (dn.vatAmount() != null && dn.vatAmount().signum() != 0) {
            totals.add(new TotalRow("VAT Amount", dn.vatAmount(), false));
        }
        totals.add(new TotalRow("Total Amount", dn.amount(), true));

        Layout layout = new Layout(false, List.of("Prepared By", "Authorised By"), null,
                null, "Description");
        return new DocumentRenderModel(title, brand, meta, party, docLines,
                List.of(), totals, dn.currency(), printedNow(branding), null, layout);
    }

    // -------------------------------------------------------------------------
    // QUOTATION — printed as "PROFORMA INVOICE" (K5, Kilimanjaro 2026-08-08)
    // -------------------------------------------------------------------------

    /**
     * Builds the proforma from a priced quotation.
     *
     * <p>The title is NOT hardcoded here — it arrives from the company's {@code document_templates}
     * row, seeded as "PROFORMA INVOICE" by {@code DocumentBrandingSeeder}. Same as every other type,
     * so a tenant can rename it without a code change.
     *
     * <p>Shape matches the tax invoice on purpose: the whole point of a proforma is that the
     * customer can read it as the invoice they are about to receive. Branded header, addressed to
     * the customer by name, one row per line showing unit and unit price, then net / VAT / gross.
     * Amounts are read off the DTO, never recomputed (NFR-DOC-02 / BR-DOC-09); the only arithmetic
     * is summing already-stored per-line VAT into bands for the summary table, which the quotation —
     * unlike the invoice — does not persist as a JSONB snapshot.
     *
     * <p>Rendering is read-only: no stock move, no GL posting, no mutation of the quotation. A
     * proforma is a promise, not a transaction.
     */
    public DocumentRenderModel buildQuotation(QuotationDto q,
                                              List<QuotationLineDto> lines,
                                              DocumentBranding branding,
                                              String title) {
        BrandingBlock brand = toBrandingBlock(branding);

        List<MetaPair> meta = new ArrayList<>();
        // Labelled "Document No." rather than "Proforma No." or "Quotation No.": the title is
        // per-company configurable, so a label that names either one is wrong for the tenant that
        // renamed the template. The QUOTE- prefix on the number already says which series it is.
        // A DRAFT quote has no number yet, and the render service refuses to print one — but the
        // builder still must not print the literal "null" if it is ever called with one.
        if (q.quoteNumber() != null) meta.add(new MetaPair("Document No.", q.quoteNumber()));
        if (q.quoteDate()    != null) meta.add(new MetaPair("Date", when(q.quoteDate(), zoneFor(branding))));
        if (q.validUntil()   != null) meta.add(new MetaPair("Valid Until", when(q.validUntil(), zoneFor(branding))));
        if (q.customerName() != null) meta.add(new MetaPair("Customer", q.customerName()));
        if (q.customerPoNumber() != null) meta.add(new MetaPair("Your Ref.", q.customerPoNumber()));
        if (q.currency()     != null) meta.add(new MetaPair("Currency", q.currency()));
        if (q.notes()        != null) meta.add(new MetaPair("Notes", q.notes()));

        PartyBlock party = new PartyBlock(q.customerName(), List.of(), null);

        List<DocLine> docLines = new ArrayList<>();
        for (QuotationLineDto l : lines) {
            docLines.add(new DocLine(
                    l.lineNo(), l.productCode(), l.productName(),
                    l.quantity(), l.unitName(),
                    l.unitPriceAmount(), l.lineDiscountAmount(),
                    l.vatStatus(),
                    l.grossAmount()));
        }

        List<TotalRow> totals = new ArrayList<>();
        totals.add(new TotalRow("Net Total", q.netTotalAmount(), false));
        totals.add(new TotalRow("VAT Total", q.vatTotalAmount(), false));
        totals.add(new TotalRow("Gross Total", q.grossTotalAmount(), true));

        return new DocumentRenderModel(title, brand, meta, party, docLines,
                quotationTaxRows(lines), totals, q.currency(), printedNow(branding),
                quotationStamp(q.status()), Layout.plain());
    }

    /**
     * VAT bands for a quotation, aggregated from the lines' own stored net/VAT amounts.
     * Grouped by (VAT status, rate) and printed in first-appearance order so the table reads in the
     * same order as the lines above it.
     */
    private static List<TaxRow> quotationTaxRows(List<QuotationLineDto> lines) {
        Map<String, TaxRow> bands = new LinkedHashMap<>();
        for (QuotationLineDto l : lines) {
            String status = l.vatStatus() != null ? l.vatStatus() : "";
            BigDecimal rate = l.vatRate() != null ? l.vatRate() : BigDecimal.ZERO;
            String key = status + "|" + rate.toPlainString();
            TaxRow seen = bands.get(key);
            BigDecimal net = seen == null ? BigDecimal.ZERO : seen.base();
            BigDecimal vat = seen == null ? BigDecimal.ZERO : seen.vat();
            bands.put(key, new TaxRow(status,
                    net.add(l.netAmount() != null ? l.netAmount() : BigDecimal.ZERO),
                    rate,
                    vat.add(l.vatAmount() != null ? l.vatAmount() : BigDecimal.ZERO)));
        }
        return List.copyOf(bands.values());
    }

    /**
     * The status stamp printed across a proforma. A quotation that is no longer live must say so on
     * its face — reprinting an expired or rejected quote with nothing to distinguish it from a live
     * one is how a stale price gets honoured. SENT/DRAFT print clean; ACCEPTED is stamped too, so a
     * proforma cannot be mistaken for the tax invoice that follows it.
     */
    private static String quotationStamp(String status) {
        if (status == null) return null;
        return switch (status) {
            case "EXPIRED"  -> "EXPIRED";
            case "REJECTED" -> "REJECTED";
            case "ACCEPTED" -> "ACCEPTED — NOT A TAX INVOICE";
            default -> null;
        };
    }

    // -------------------------------------------------------------------------
    // AR_STATEMENT — reuses StatementRenderModel + PdfStatementRenderer (ADR-0023 D-5)
    // -------------------------------------------------------------------------

    public StatementRenderModel buildArStatement(ArStatementDto stmt,
                                                  DocumentBranding branding,
                                                  String title) {
        List<Row> rows = new ArrayList<>();

        rows.add(Row.sectionHeader("Open Invoices"));
        if (stmt.openItems() != null) {
            for (ArInvoiceDto inv : stmt.openItems()) {
                // An invoice in another currency says so — its amount is not in the base total.
                boolean foreign = inv.currency() != null && !inv.currency().equals(stmt.currency());
                rows.add(Row.line(
                        inv.documentNo() + " due " + when(inv.dueDate(), zoneFor(branding))
                                + (foreign ? " (" + inv.currency() + ")" : ""),
                        inv.outstandingAmount(),
                        null));
            }
        }
        rows.add(Row.total("Total Outstanding", stmt.totalOutstanding(), null));
        // Foreign-currency balances are totalled separately, never added into the base total.
        if (stmt.totalsByCurrency() != null) {
            stmt.totalsByCurrency().forEach((ccy, amount) -> {
                if (!ccy.equals(stmt.currency())) {
                    rows.add(Row.total("Total Outstanding (" + ccy + ")", amount, null));
                }
            });
        }

        String companyName = branding != null ? branding.getDisplayName() : "";
        return new StatementRenderModel(
                title, companyName, stmt.currency(),
                "As at " + when(stmt.asAt(), zoneFor(branding)),
                null,
                printedNow(branding),
                rows);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private BrandingBlock toBrandingBlock(DocumentBranding b) {
        if (b == null) {
            return new BrandingBlock("", null, null, null, List.of(), null, null, null, null, null);
        }
        List<String> addr = new ArrayList<>();
        if (b.getAddressLine1() != null) addr.add(b.getAddressLine1());
        if (b.getAddressLine2() != null) addr.add(b.getAddressLine2());
        if (b.getCity() != null || b.getRegion() != null || b.getPostalCode() != null) {
            String cityLine = String.join(", ",
                    nonNull(b.getCity()), nonNull(b.getRegion()), nonNull(b.getPostalCode()))
                    .replaceAll("^, |, $|, ,", "").trim();
            if (!cityLine.isEmpty()) addr.add(cityLine);
        }
        if (b.getCountry() != null) addr.add(b.getCountry());

        String contactLine = null;
        if (b.getContactPhone() != null || b.getContactEmail() != null) {
            contactLine = List.of(nonNull(b.getContactPhone()), nonNull(b.getContactEmail()))
                    .stream().filter(s -> !s.isEmpty()).reduce((a, c) -> a + " | " + c).orElse(null);
        }

        // Loaded once per rendered document. It used to be conditional — only when one of the two
        // identity snapshots was missing — but the VRN has no snapshot to prefer at all
        // (document_branding has no vrn column), so the company row is now always the source for it
        // and the condition would never be false in practice. One findScopedById per PDF is the
        // price of printing a legally required number.
        //
        // Keyed on the BRANDING ROW's company, never a caller-supplied id, and read through
        // findScopedById — the named self-scope finder, not a bare findById — so a document can
        // never print another tenant's identity.
        Company source = b.getCompanyId() != null
                ? companies.findScopedById(b.getCompanyId()).orElse(null)
                : null;

        return new BrandingBlock(
                b.getDisplayName(),
                identityOrCompany(b.getLegalName(), source == null ? null : source.getLegalName()),
                identityOrCompany(b.getTaxId(), source == null ? null : source.getTaxId()),
                source == null ? null : source.getVrn(),
                addr, contactLine, b.getLogoRef(), b.getLogoDataUri(),
                b.getFooterTerms(), b.getBankDetails());
    }

    /**
     * A printed identity value — legal name or TIN — taking the branding snapshot when the row has
     * one and the company's when the row has never had one.
     *
     * <p><b>Why the fallback exists.</b> {@code DocumentBrandingSeeder} copies
     * {@code companies.legal_name} and {@code companies.tax_id} into the branding row ONCE, on the
     * pass that creates it, and never again. A tenant that filled either in afterwards — on the
     * Company screen, or any tenant provisioned before the create path captured them — has the value
     * in every standard report header and on no printed document at all: the page prints "TAX
     * INVOICE" with the TIN line silently omitted, which is not a valid Tanzanian tax invoice. Both
     * are healed, not just the TIN: a tax invoice must name the registered supplier as well as
     * identify it. {@code DocumentBrandingServiceImpl.fallbackFromCompany} (BR-DOC-06) already treats
     * the pair together for the branding screen; this is the same pair on the printed page.
     *
     * <p><b>Why null and blank are NOT the same thing here.</b> Null means the column was never
     * written, so the company row is the better source. Blank means somebody SAVED the Document
     * Branding screen with the field empty — {@code document-branding.component.ts} sends {@code ""}
     * for every empty field and {@code DocumentBrandingServiceImpl.update} stores it — and that is
     * the only way an administrator can keep a superseded {@code companies.tax_id} off the face of a
     * tax document. Falling back on blank too would make an explicit clear indistinguishable from
     * never-set: the screen would show the field empty while every invoice, GRN, purchase order,
     * delivery note, credit note and proforma went on printing the old number, and the only remaining
     * way to stop it would be to clear {@code companies.tax_id} — which simultaneously blanks it from
     * the Company screen and all six standard report headers. <b>Do not widen this to
     * {@code isBlank()}.</b>
     *
     * <p>Either source is normalised to null when empty, because
     * {@code DocumentPdfRenderer.renderBranding} guards on null: a blank string would print a bare
     * "TIN/VAT:" label with nothing after it.
     *
     * <p>Read-side and lazy on purpose. Nothing is written, so there is no row to be idempotent about
     * and no way for the repair to corrupt a company that has traded for years. It must NOT be done
     * by setting the field on the loaded {@code DocumentBranding} either — render() is read-write and
     * download() is readOnly, so a dirty check would persist on one path and not the other.
     */
    private static String identityOrCompany(String snapshot, String companyValue) {
        String value = snapshot != null ? snapshot : companyValue;
        return value == null || value.isBlank() ? null : value;
    }

    private String nonNull(String s) { return s != null ? s : ""; }

    /**
     * Parse the tax_summary JSONB into printable rows. The array is written by
     * InvoiceTotalsCalculator.buildTaxSummary as {status, rate, net, vat} — the band label is
     * {@code status} and the taxable base is {@code net} (reading "bandLabel"/"base" left the
     * printed invoice's Band + Base columns blank).
     */
    @SuppressWarnings("unchecked")
    private List<TaxRow> parseTaxSummary(String taxSummaryJson) {
        if (taxSummaryJson == null || taxSummaryJson.isBlank()) return List.of();
        try {
            List<Map<String, Object>> bands = objectMapper.readValue(taxSummaryJson,
                    new TypeReference<List<Map<String, Object>>>() {});
            List<TaxRow> rows = new ArrayList<>();
            for (Map<String, Object> band : bands) {
                rows.add(new TaxRow(
                        str(band.get("status")),
                        decimal(band.get("net")),
                        decimal(band.get("rate")),
                        decimal(band.get("vat"))));
            }
            return rows;
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private String str(Object o) { return o != null ? o.toString() : ""; }
    private BigDecimal decimal(Object o) {
        if (o == null) return null;
        try { return new BigDecimal(o.toString()); } catch (NumberFormatException e) { return null; }
    }
}
