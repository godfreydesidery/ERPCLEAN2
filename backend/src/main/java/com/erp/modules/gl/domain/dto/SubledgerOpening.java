package com.erp.modules.gl.domain.dto;

import java.math.BigDecimal;
import java.util.Set;

/**
 * One sub-ledger's opening total as the GL should see it (G-52): the customer open items behind the
 * AR control, the supplier open items behind AP, the stock valuation behind Inventory, the asset
 * register behind Fixed Assets. {@code balance} is in base currency, debit positive (so AP and
 * accumulated depreciation are negative). {@code accountIds} are the GL accounts this sub-ledger is
 * the detail of; the opening trial balance import compares their booked total with {@code balance}.
 */
public record SubledgerOpening(String label, Set<Long> accountIds, BigDecimal balance) {
}
