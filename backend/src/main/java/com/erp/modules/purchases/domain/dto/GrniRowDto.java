package com.erp.modules.purchases.domain.dto;

import java.math.BigDecimal;

/**
 * One goods-receipt line received but not (fully) billed — a row of the GRNI report (B-15 / F-18).
 *
 * <p>Quantities are in the unit printed on the GRN (the unit supplier bills are keyed in).
 * {@code unitCost} and {@code unbilledValue} are null when the caller may not see stock values.
 *
 * @param receivedQty   quantity received on the line
 * @param returnedQty   quantity sent back to the supplier since (purchase returns)
 * @param billedQty     quantity claimed by supplier bills past DRAFT
 * @param unbilledQty   received − returned − billed
 * @param unbilledValue unbilledQty × the receipt's unit cost, excluding VAT, 2 dp; null when hidden
 * @param ageDays       whole days since the goods were received
 */
public record GrniRowDto(
        String     grnNumber,
        String     grnUid,
        String     receivedDate,
        String     supplierCode,
        String     supplierName,
        String     branchName,
        String     productCode,
        String     productName,
        String     unitName,
        BigDecimal receivedQty,
        BigDecimal returnedQty,
        BigDecimal billedQty,
        BigDecimal unbilledQty,
        BigDecimal unitCost,
        BigDecimal unbilledValue,
        String     currency,
        long       ageDays
) {}
