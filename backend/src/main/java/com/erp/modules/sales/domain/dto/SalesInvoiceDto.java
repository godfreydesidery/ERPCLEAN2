package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.enums.DocumentType;
import com.erp.modules.sales.domain.enums.InvoiceStatus;
import com.erp.modules.sales.domain.enums.VatReliefKind;
import java.math.BigDecimal;

/**
 * Full response DTO for a SalesInvoice header (ADR-0008 D-12).
 * Carries both {@code id} (JSON string via global Long-as-string config) and {@code uid}.
 * Cross-module IDs are included for the frontend to display names; enrichment fields
 * (customerName, agentName, routeUid/routeCode/routeName) are populated by the service.
 * Route fields are nullable (BR-ROUTE-05 — a sale is never blocked when the route is blank).
 */
public record SalesInvoiceDto(
        Long id,
        String uid,
        Long companyId,
        Long branchId,
        DocumentType documentType,
        String invoiceNumber,
        InvoiceStatus status,
        // Read-time resolution of the posted SALES journal entry (null when not finalised/posted)
        String postedGlEntryUid,
        Long customerId,
        String customerName,
        Long agentId,
        String agentName,
        String currency,
        String customerPoNumber,
        Long paymentTermsId,
        BigDecimal docDiscountAmount,
        BigDecimal docDiscountPercent,
        BigDecimal netTotalAmount,
        BigDecimal vatTotalAmount,
        BigDecimal grossTotalAmount,
        String taxSummary,
        String finalisedAt,
        Long finalisedBy,
        String voidedAt,
        Long voidedBy,
        String voidReason,
        String notes,
        Long shipToAddressId,
        Long billToAddressId,
        String shipToAddressText,
        String billToAddressText,
        // Route reference — nullable (ADR-0012 D-6d, FR-ROUTE-13)
        Long routeId,
        String routeUid,
        String routeCode,
        String routeName,
        // The till session a POS sale was rung in (null for any other origin). Lets a till tell its
        // own shift's sales from a colleague's before it offers a refund the server would refuse.
        Long posSessionId,
        // Display name of the user who created the invoice — for a POS sale, the cashier who rang
        // it, which is what a reprinted receipt must name (not whoever is signed in to reprint).
        String createdByName,
        Long version,
        String createdAt,
        Long createdBy,
        String updatedAt,
        Long updatedBy,
        // SAL-28: the customer's uid, so a client can ask the price resolver for THIS customer's
        // price. Additive; null where the caller did not resolve it.
        String customerUid,
        // ADR-0068: rung on a till while offline; the offline receipt number it printed. Additive —
        // lets a reprint from the server keep the OFFLINE mark and the number the customer holds.
        boolean soldOffline,
        String offlineNumber,
        // ADR-0072: true once any item return exists against this sale — the till then hides
        // "Reverse" (the server refuses it) and offers "Return items" for what is left. Additive.
        boolean hasReturns,
        // Cash refunded by item returns against this sale so far (0 when none). Additive.
        BigDecimal returnedGross,
        // Display name of the user who finalised the invoice (null while unfinalised or unresolved).
        // Additive — screens showed the raw user id ("by 1") before.
        String finalisedByName,
        // ADR-0082: the buyer as copied at finalise (null on drafts and older invoices), and why the
        // sale carries no VAT (null for an ordinary sale). Additive.
        String buyerName,
        String buyerTin,
        String buyerVrn,
        String buyerAddress,
        VatReliefKind vatReliefKind,
        String vatReliefRef,
        // ADR-0086, all additive. The bill discount and offer saving are VAT included; null when
        // there is none. Points are filled once customer points exist.
        BigDecimal billDiscountAmount,
        String billDiscountReason,
        BigDecimal offerSavingAmount,
        Integer pointsEarned,
        Integer pointsBalance
) {

    /** The same invoice showing other notes (ADR-0087). */
    public SalesInvoiceDto withNotes(String shown) {
        return new SalesInvoiceDto(id, uid, companyId, branchId, documentType, invoiceNumber, status,
                postedGlEntryUid, customerId, customerName, agentId, agentName, currency,
                customerPoNumber, paymentTermsId, docDiscountAmount, docDiscountPercent,
                netTotalAmount, vatTotalAmount, grossTotalAmount, taxSummary, finalisedAt,
                finalisedBy, voidedAt, voidedBy, voidReason, shown, shipToAddressId, billToAddressId,
                shipToAddressText, billToAddressText, routeId, routeUid, routeCode, routeName,
                posSessionId, createdByName, version, createdAt, createdBy, updatedAt, updatedBy,
                customerUid, soldOffline, offlineNumber, hasReturns, returnedGross, finalisedByName, buyerName, buyerTin, buyerVrn, buyerAddress, vatReliefKind,
                vatReliefRef, billDiscountAmount, billDiscountReason, offerSavingAmount,
                pointsEarned, pointsBalance);
    }

    /** This DTO with the finalising user's display name filled in (resolved by the service). */
    public SalesInvoiceDto withFinalisedByName(String name) {
        return new SalesInvoiceDto(id, uid, companyId, branchId, documentType, invoiceNumber, status,
                postedGlEntryUid, customerId, customerName, agentId, agentName, currency,
                customerPoNumber, paymentTermsId, docDiscountAmount, docDiscountPercent,
                netTotalAmount, vatTotalAmount, grossTotalAmount, taxSummary, finalisedAt,
                finalisedBy, voidedAt, voidedBy, voidReason, notes, shipToAddressId, billToAddressId,
                shipToAddressText, billToAddressText, routeId, routeUid, routeCode, routeName,
                posSessionId, createdByName, version, createdAt, createdBy, updatedAt, updatedBy,
                customerUid, soldOffline, offlineNumber, hasReturns, returnedGross, name, buyerName, buyerTin, buyerVrn, buyerAddress, vatReliefKind,
                vatReliefRef, billDiscountAmount, billDiscountReason, offerSavingAmount,
                pointsEarned, pointsBalance);
    }

    /** ADR-0086: this DTO with what offers saved on the sale (VAT included). */
    public SalesInvoiceDto withPoints(Integer earned, Integer balance) {
        return new SalesInvoiceDto(id, uid, companyId, branchId, documentType, invoiceNumber, status,
                postedGlEntryUid, customerId, customerName, agentId, agentName, currency,
                customerPoNumber, paymentTermsId, docDiscountAmount, docDiscountPercent,
                netTotalAmount, vatTotalAmount, grossTotalAmount, taxSummary, finalisedAt,
                finalisedBy, voidedAt, voidedBy, voidReason, notes, shipToAddressId, billToAddressId,
                shipToAddressText, billToAddressText, routeId, routeUid, routeCode, routeName,
                posSessionId, createdByName, version, createdAt, createdBy, updatedAt, updatedBy,
                customerUid, soldOffline, offlineNumber, hasReturns, returnedGross, finalisedByName,
                buyerName, buyerTin, buyerVrn, buyerAddress, vatReliefKind, vatReliefRef,
                billDiscountAmount, billDiscountReason, offerSavingAmount, earned, balance);
    }

    public SalesInvoiceDto withOfferSaving(BigDecimal saving) {
        return new SalesInvoiceDto(id, uid, companyId, branchId, documentType, invoiceNumber, status,
                postedGlEntryUid, customerId, customerName, agentId, agentName, currency,
                customerPoNumber, paymentTermsId, docDiscountAmount, docDiscountPercent,
                netTotalAmount, vatTotalAmount, grossTotalAmount, taxSummary, finalisedAt,
                finalisedBy, voidedAt, voidedBy, voidReason, notes, shipToAddressId, billToAddressId,
                shipToAddressText, billToAddressText, routeId, routeUid, routeCode, routeName,
                posSessionId, createdByName, version, createdAt, createdBy, updatedAt, updatedBy,
                customerUid, soldOffline, offlineNumber, hasReturns, returnedGross, finalisedByName,
                buyerName, buyerTin, buyerVrn, buyerAddress, vatReliefKind, vatReliefRef,
                billDiscountAmount, billDiscountReason, saving, pointsEarned, pointsBalance);
    }

    /** ADR-0072: this DTO with the item-return summary filled in (the entity build leaves it empty). */
    public SalesInvoiceDto withReturns(boolean returned, BigDecimal refundedGross) {
        return new SalesInvoiceDto(id, uid, companyId, branchId, documentType, invoiceNumber, status,
                postedGlEntryUid, customerId, customerName, agentId, agentName, currency,
                customerPoNumber, paymentTermsId, docDiscountAmount, docDiscountPercent,
                netTotalAmount, vatTotalAmount, grossTotalAmount, taxSummary, finalisedAt,
                finalisedBy, voidedAt, voidedBy, voidReason, notes, shipToAddressId, billToAddressId,
                shipToAddressText, billToAddressText, routeId, routeUid, routeCode, routeName,
                posSessionId, createdByName, version, createdAt, createdBy, updatedAt, updatedBy,
                customerUid, soldOffline, offlineNumber, returned,
                refundedGross == null ? BigDecimal.ZERO : refundedGross, finalisedByName, buyerName, buyerTin, buyerVrn, buyerAddress, vatReliefKind,
                vatReliefRef, billDiscountAmount, billDiscountReason, offerSavingAmount,
                pointsEarned, pointsBalance);
    }

    /** Build from entity with enriched customer, agent, and optional route fields. */
    public static SalesInvoiceDto from(SalesInvoice inv, String customerName, String agentName,
                                       String routeUid, String routeCode, String routeName) {
        return from(inv, customerName, agentName, routeUid, routeCode, routeName, null);
    }

    /**
     * Build from entity with enriched customer, agent, route, and posted-journal fields.
     * {@code postedGlEntryUid} is resolved read-time by the service (null when the invoice isn't
     * finalised/posted, or when no matching journal entry is found).
     */
    public static SalesInvoiceDto from(SalesInvoice inv, String customerName, String agentName,
                                       String routeUid, String routeCode, String routeName,
                                       String postedGlEntryUid) {
        return from(inv, customerName, agentName, routeUid, routeCode, routeName,
                postedGlEntryUid, null);
    }

    /** As above, plus the creating user's display name (resolved by the service, batch-wise). */
    public static SalesInvoiceDto from(SalesInvoice inv, String customerName, String agentName,
                                       String routeUid, String routeCode, String routeName,
                                       String postedGlEntryUid, String createdByName) {
        return from(inv, customerName, agentName, routeUid, routeCode, routeName,
                postedGlEntryUid, createdByName, null);
    }

    /** As above, plus the customer's uid (SAL-28). */
    public static SalesInvoiceDto from(SalesInvoice inv, String customerName, String agentName,
                                       String routeUid, String routeCode, String routeName,
                                       String postedGlEntryUid, String createdByName,
                                       String customerUid) {
        return new SalesInvoiceDto(
                inv.getId(),
                inv.getUid(),
                inv.getCompanyId(),
                inv.getBranchId(),
                inv.getDocumentType(),
                inv.getInvoiceNumber(),
                inv.getStatus(),
                postedGlEntryUid,
                inv.getCustomerId(),
                customerName,
                inv.getAgentId(),
                agentName,
                inv.getCurrency().value(),
                inv.getCustomerPoNumber(),
                inv.getPaymentTermsId(),
                inv.getDocDiscountAmount(),
                inv.getDocDiscountPercent(),
                inv.getNetTotalAmount(),
                inv.getVatTotalAmount(),
                inv.getGrossTotalAmount(),
                inv.getTaxSummary(),
                inv.getFinalisedAt() != null ? inv.getFinalisedAt().toString() : null,
                inv.getFinalisedBy(),
                inv.getVoidedAt() != null ? inv.getVoidedAt().toString() : null,
                inv.getVoidedBy(),
                inv.getVoidReason(),
                inv.getNotes(),
                inv.getShipToAddressId(), inv.getBillToAddressId(),
                inv.getShipToAddressText(), inv.getBillToAddressText(),
                inv.getRouteId(),
                routeUid,
                routeCode,
                routeName,
                inv.getPosSessionId(),
                createdByName,
                inv.getVersion(),
                inv.getCreatedAt() != null ? inv.getCreatedAt().toString() : null,
                inv.getCreatedBy(),
                inv.getUpdatedAt() != null ? inv.getUpdatedAt().toString() : null,
                inv.getUpdatedBy(),
                customerUid,
                inv.isSoldOffline(),
                inv.getOfflineNumber(),
                false,
                BigDecimal.ZERO,
                null,
                inv.getBuyerName(), inv.getBuyerTin(), inv.getBuyerVrn(), inv.getBuyerAddress(),
                inv.getVatReliefKind(), inv.getVatReliefRef(),
                inv.getBillDiscountAmount(), inv.getBillDiscountReason(),
                null, null, null
        );
    }
}
