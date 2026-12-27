package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.PosReturnDisposition;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Typed payload of the {@code POS.SALE.RETURNED} outbox event (ADR-0072), written in the same
 * transaction as the return and the cash refund.
 *
 * <p>Consumers: stock (puts the returned stockable goods back at their ORIGINAL issue cost, Dr
 * Inventory / Cr COGS), GL (Dr Sales revenue, Dr VAT payable, Cr Cash as a {@code SALES_REVERSAL}
 * journal whose {@code source_ref} is {@code returnUid}) and the cash book (mirrors that journal's
 * cash leg as a {@code SALE_REFUND}). Amounts are in the invoice currency; the GL converts to base.
 */
public record PosSaleReturnedPayload(
        String returnUid,
        String returnNumber,
        String invoiceUid,
        String invoiceNumber,
        Long companyId,
        Long branchId,
        String currency,
        Instant returnedAt,
        BigDecimal netAmount,
        BigDecimal vatAmount,
        BigDecimal grossAmount,
        List<LineItem> lines,
        /** ADR-0085 A-4: the service charge inside {@code netAmount}; absent when there is none. */
        @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal serviceChargeNetAmount,
        /** ADR-0086: the part of the refund that went to a voucher; absent when none did. */
        @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal voucherRefundAmount,
        /** ADR-0086: the part given back as points; absent when none was. */
        @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal pointsRefundAmount
) {

    /** A return refunded in cash alone. */
    public PosSaleReturnedPayload(String returnUid, String returnNumber, String invoiceUid,
                                  String invoiceNumber, Long companyId, Long branchId,
                                  String currency, Instant returnedAt, BigDecimal netAmount,
                                  BigDecimal vatAmount, BigDecimal grossAmount,
                                  List<LineItem> lines, BigDecimal serviceChargeNetAmount) {
        this(returnUid, returnNumber, invoiceUid, invoiceNumber, companyId, branchId, currency,
                returnedAt, netAmount, vatAmount, grossAmount, lines, serviceChargeNetAmount,
                null, null);
    }

    /**
     * @param productId       the SOLD line's product (a kit/recipe is exploded by stock, not here)
     * @param productUid      its uid, for the recipe resolver
     * @param qtyReturnedBase the returned quantity in the product's base unit
     * @param disposition     {@code DAMAGED} sends the goods to quarantine. Absent on events queued
     *                        before ADR-0080, which means {@code SELLABLE}
     */
    public record LineItem(
            Long productId,
            String productUid,
            BigDecimal qtyReturnedBase,
            PosReturnDisposition disposition,
            /** ADR-0078: the IMEI / serial numbers returned; null on older events and untracked items. */
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> serialNumbers
    ) {

        /** Sellable goods without serial numbers. */
        public LineItem(Long productId, String productUid, BigDecimal qtyReturnedBase) {
            this(productId, productUid, qtyReturnedBase, null, null);
        }
    }
}
