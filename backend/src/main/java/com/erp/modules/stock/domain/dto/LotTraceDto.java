package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Where a lot came from, where it is and who bought it. */
public record LotTraceDto(
        Product product, String lotNumber, LocalDate expiryDate, BigDecimal onHand,
        BigDecimal received, BigDecimal sold, List<Movement> movements) {

    public record Product(String uid, String code, String name, String unitName) {
    }

    /** {@code type} is the movement type, or ASSIGN for stock put into the lot by hand. */
    public record Movement(
            Instant occurredAt, String type, String documentType, String documentUid,
            String documentNumber, String partyName, String partyPhone, String branchName,
            String locationName, BigDecimal quantity) {
    }
}
