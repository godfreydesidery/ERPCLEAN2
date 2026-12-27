package com.erp.modules.pharmacy.domain.enums;

/** Dispense rows are append-only: a void or return adds a REVERSAL. */
public enum DispenseKind {
    DISPENSE,
    REVERSAL
}
