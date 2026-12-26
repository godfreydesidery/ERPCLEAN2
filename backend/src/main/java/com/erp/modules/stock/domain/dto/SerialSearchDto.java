package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * One unit found by its IMEI / serial number, with where it came from and every sale of it (ADR-0078).
 *
 * @param status       {@code IN_STOCK}, {@code SOLD}, or {@code OUT} when it left without a sale on file
 * @param branchName   where the unit is, or was last
 * @param locationName null once it left
 * @param supplierName only for a user who may view goods receipts, like {@code unitCost}; else null
 * @param unitCost     cost of one base unit on that receipt, in {@code costCurrency}
 * @param sales        newest first; draft invoices are left out
 * @param draft        the draft invoice holding the unit, so nobody else can sell it; else null
 */
public record SerialSearchDto(
        String serialNumber,
        String productUid,
        Long productId,
        String productCode,
        String productName,
        String status,
        String branchName,
        String locationName,
        String receiptNumber,
        LocalDate receivedOn,
        String supplierName,
        BigDecimal unitCost,
        String costCurrency,
        List<Sale> sales,
        Draft draft
) {
    /** A draft invoice with this number on it. It has no document number yet. */
    public record Draft(
            String invoiceUid,
            String customerName,
            String branchName,
            LocalDate startedOn
    ) {
    }

    /**
     * One sale of the unit.
     *
     * @param documentType    {@code INVOICE} or {@code DELIVERY}
     * @param warrantyUntil   last day covered; null = no warranty
     * @param releasedReason  {@code VOID} or {@code RETURN} when the unit came back; null while with
     *                        the customer
     */
    public record Sale(
            String documentType,
            String documentUid,
            String documentNumber,
            LocalDate soldOn,
            String branchName,
            String customerName,
            Integer warrantyMonths,
            LocalDate warrantyUntil,
            String releasedReason,
            LocalDate releasedOn
    ) {
    }
}
