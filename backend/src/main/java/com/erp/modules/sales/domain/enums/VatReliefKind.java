package com.erp.modules.sales.domain.enums;

/** Why a sales invoice carries no VAT on goods that are normally taxed (ADR-0082). */
public enum VatReliefKind {
    /** The customer holds a VAT exemption certificate; reported with exempt supplies. */
    EXEMPT_CUSTOMER,
    /** The goods left the country; reported with zero-rated supplies. */
    EXPORT
}
