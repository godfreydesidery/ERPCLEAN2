package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** A product's batches at one location, earliest expiry first, and its stock with no batch (ADR-0083). */
public record ProductBatches(List<Lot> lots, BigDecimal unbatched) {

    public record Lot(String uid, String lotNumber, LocalDate expiryDate, BigDecimal qty) {
    }
}
