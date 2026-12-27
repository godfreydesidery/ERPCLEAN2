package com.erp.modules.stock.domain.enums;

/** Why a batch quantity changed (ADR-0083). */
public enum StockBatchEntryKind {
    /** A stock movement took from or put into the batch. */
    MOVEMENT,
    /** Stock already on hand without a batch was given one; on hand did not change. */
    ASSIGN
}
