package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.AddPaymentRequest;
import com.erp.modules.sales.domain.dto.BillExtra;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.FinaliseInvoiceRequest;
import com.erp.modules.sales.domain.dto.InvoicePostingTotalsDto;
import com.erp.modules.sales.domain.dto.MarkInvoiceExportRequest;
import com.erp.modules.sales.domain.dto.OverrideLinePriceRequest;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.modules.sales.domain.dto.SetLineBatchesRequest;
import com.erp.modules.sales.domain.dto.SalesInvoicePaymentDto;
import com.erp.modules.sales.domain.dto.CreateTaxRateRequest;
import com.erp.modules.sales.domain.dto.TaxRateDto;
import com.erp.modules.sales.domain.dto.UpdateInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.UpdateTaxRateRequest;
import com.erp.modules.sales.domain.dto.VatOutputSummaryDto;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface SalesInvoiceService {

    // --- Invoice lifecycle ---
    SalesInvoiceDto create(CreateSalesInvoiceRequest req);

    /**
     * Marks a draft as an export sale (ADR-0082): normally-taxed lines become zero-rated and VAT
     * comes out of prices that included it.
     */
    SalesInvoiceDto markExport(String uid, MarkInvoiceExportRequest req);

    SalesInvoiceDto getByUid(String uid);

    /**
     * ADR-0086: prices a till or restaurant draft once all its lines are on it: offers, quantity
     * prices and any discount on the whole bill.
     */
    void applyPricing(String invoiceUid, com.erp.modules.sales.domain.dto.SalePricingDto pricing);

    /** ADR-0086: what a till sale of these lines would cost. Records nothing. */
    com.erp.modules.sales.domain.dto.PosQuoteDto quoteTillSale(
            Long companyId, Long branchId, Long customerId, String currency,
            java.util.List<com.erp.modules.sales.domain.dto.AddInvoiceLineRequest> lines,
            com.erp.modules.sales.domain.dto.SalePricingDto pricing);

    /**
     * ADR-0086: the offer an offline till gave on a line it synced. Returns what did not match, or
     * null. The sale is posted as the till made it.
     */
    String applyOfflineOffer(String invoiceUid, String lineUid, String offerUid,
                             java.math.BigDecimal discount, java.math.BigDecimal quantity,
                             java.time.Instant soldAt);

    /** ADR-0086: re-prices a counter invoice draft for the offers running now. */
    SalesInvoiceDto refreshOffers(String uid);

    /**
     * Whether the company's invoice with this uid exists and is VOID. Never throws: an unknown
     * uid (e.g. a delivery uid) is simply "no".
     */
    boolean isVoid(Long companyId, String invoiceUid);

    /**
     * The human-readable number of the company's invoice with this uid, if it exists and has one.
     * Never throws: an unknown uid (e.g. a delivery uid) or a draft without a number is empty.
     */
    java.util.Optional<String> findInvoiceNumber(Long companyId, String invoiceUid);

    Page<SalesInvoiceDto> list(Long companyId, String q, Pageable pageable);

    /**
     * SAL-10: the invoice list with its filters applied — {@code q} matches the invoice number OR
     * the customer's name, {@code status} (DRAFT/FINALISED/VOID) and the creation-date window are
     * optional, and the result is newest first unless {@code pageable} carries a sort.
     */
    Page<SalesInvoiceDto> list(Long companyId, String q, String status,
                               java.time.LocalDate fromDate, java.time.LocalDate toDate,
                               Pageable pageable);

    /**
     * POS sales of one branch finalised at or after {@code from}, newest first — the till's
     * "Today's sales". Reversed (VOID) sales are included: a refund is part of the day, and the
     * till reprints it as REVERSED rather than letting it vanish from the list.
     */
    Page<SalesInvoiceDto> listPosSalesSince(Long companyId, Long branchId, Instant from,
                                            Pageable pageable);

    void finalise(String uid, FinaliseInvoiceRequest req);

    void voidInvoice(String uid, VoidInvoiceRequest req);

    /**
     * SAL-13 / LSF-17: discards an abandoned DRAFT invoice. A draft has no number and no postings
     * (no GL, stock or AR effect), and the schema only admits VOID with an invoice number, so the
     * draft — its lines and any not-yet-finalised tenders — is deleted outright rather than voided.
     * Quantities a delivery-billed draft reserved are released back to that delivery (SAL-07).
     * Refused for anything that is not a DRAFT, and for a till draft whose session is still open
     * (the till owns it).
     *
     * @param reason optional free text kept in the audit trail
     */
    void cancelDraft(String uid, String reason);

    /**
     * POS-specific reversal path (busy-day-simulation fix). Unlike {@link #voidInvoice}, this does
     * NOT block on the FLOW-ORDER-TO-CASH-027 direct-payment guard — every POS sale is paid at the
     * till, so that guard would make {@code POS.SALE.VOID} permanently unsatisfiable. The
     * AR-allocation guard still applies. Callers must restrict use to a POS-origin invoice on an
     * OPEN session (see {@code PosSaleServiceImpl#reverseSale}) — this method does not re-check
     * origin/session state itself.
     */
    void voidPosInvoice(String uid, VoidInvoiceRequest req);

    // --- Lines ---
    SalesInvoiceLineDto addLine(String invoiceUid, AddInvoiceLineRequest req);

    /**
     * ADR-0068 D-3/D-5: adds a line to an OFFLINE sale at the price the till charged
     * ({@code unitPriceOverride}) and that price's VAT stance. Only for a draft the offline sync has
     * marked as sold offline; no discounts. Not exposed through any controller.
     */
    SalesInvoiceLineDto addOfflineLine(String invoiceUid, AddInvoiceLineRequest req,
                                       boolean chargedPriceInclusive);

    /**
     * ADR-0085 A-3: adds the service charge or delivery fee to a till draft, sold as its item at
     * exactly the given amount including VAT. No price list and no discount. Only for the
     * restaurant payment; not exposed through any controller.
     */
    SalesInvoiceLineDto addBillExtraLine(String invoiceUid, BillExtra extra);

    /**
     * ADR-0085 C-2: puts a booking's deposit on a till draft as its DEPOSIT payment. The caller has
     * locked the booking and knows the money is held. Only for the restaurant payment; not exposed
     * through any controller, and {@link #addPayment} refuses the type.
     */
    SalesInvoicePaymentDto addDepositPayment(String invoiceUid, java.math.BigDecimal amount);

    /** A voucher or points payment (ADR-0086), written only after the money was taken from them. */
    SalesInvoicePaymentDto addRewardPayment(String invoiceUid,
                                            com.erp.modules.sales.domain.enums.TenderType tenderType,
                                            java.math.BigDecimal amount, String reference);

    SalesInvoiceLineDto updateLine(String invoiceUid, String lineUid, UpdateInvoiceLineRequest req);

    /** ADR-0078: replaces the IMEI / serial numbers on a draft line; an empty list clears them. */
    SalesInvoiceLineDto setLineSerials(String invoiceUid, String lineUid, List<String> serialNumbers);

    /** Picks the batches of a draft line; none = automatic (ADR-0083). */
    SalesInvoiceLineDto setLineBatches(String invoiceUid, String lineUid, SetLineBatchesRequest req);

    void removeLine(String invoiceUid, String lineUid);

    List<SalesInvoiceLineDto> listLines(String invoiceUid);

    SalesInvoiceLineDto overrideLinePrice(String invoiceUid, String lineUid, OverrideLinePriceRequest req);

    // --- Payments ---
    SalesInvoicePaymentDto addPayment(String invoiceUid, AddPaymentRequest req);

    void removePayment(String invoiceUid, String paymentUid);

    List<SalesInvoicePaymentDto> listPayments(String invoiceUid);

    // --- GL posting read (ADR-0013 D-12) ---
    /**
     * Returns the monetary totals a GL posting handler needs for a finalised invoice.
     * Company-scoped so no cross-tenant read is possible. GL imports this DTO, never the entity.
     */
    Optional<InvoicePostingTotalsDto> findPostingTotalsByUidAndCompany(String invoiceUid, Long companyId);

    /**
     * SAL-06 / ACC-05: the counter tenders on an invoice (amount net of change, and the cash/bank
     * account each landed in), so the GL sale posting can debit each tender's own account and AR
     * only for the outstanding. Company-scoped; empty when the invoice is not found.
     */
    List<com.erp.modules.sales.domain.dto.InvoicePostingTenderDto> findPostingTendersByUidAndCompany(
            String invoiceUid, Long companyId);

    // --- VAT computation read (ADR-0017 D-6) ---
    /**
     * Sums output VAT from FINALISED invoices whose finalised_at date falls in [start, end],
     * grouped by tax band. Used by the tax module's VatReturnComputationReader; company-scoped.
     * Tax module imports this DTO, never a Sales entity (NFR-VAT-06 / D-10).
     */
    VatOutputSummaryDto findVatSummaryForPeriod(Long companyId, LocalDate start, LocalDate end);

    /**
     * ACC-24: output VAT of previously-finalised invoices VOIDED in [start, end] (by voided_at),
     * grouped by tax band, in base currency at each invoice's stamped rate — the amounts the GL
     * void reversal debits back off VAT Payable. Returned as POSITIVE figures; the tax module
     * subtracts them in the void month. Company-scoped.
     *
     * <p>ADR-0072: also includes POS item returns paid in the window (a partial void — the net and
     * VAT refunded, by band), so a return lowers output VAT in the month it was refunded.
     */
    VatOutputSummaryDto findVatVoidSummaryForPeriod(Long companyId, LocalDate start, LocalDate end);

    // --- Tax rates ---
    TaxRateDto getTaxRateByUid(String uid);

    List<TaxRateDto> listTaxRates(Long companyId);

    TaxRateDto createTaxRate(CreateTaxRateRequest req);

    TaxRateDto updateTaxRate(String uid, UpdateTaxRateRequest req);
}
