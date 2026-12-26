package com.erp.modules.sales.domain.enums;

/**
 * What condition the goods of a returned line came back in (V129, ADR-0080). Mirrors
 * {@code chk_pos_sale_return_line_disposition}.
 */
public enum PosReturnDisposition {
    /** Back on the shelf: the goods return to the branch's default location. */
    SELLABLE,
    /** Not to be sold: the goods are moved to the branch's quarantine location. */
    DAMAGED
}
