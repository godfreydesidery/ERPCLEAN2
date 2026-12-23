package com.erp.modules.gl.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/**
 * What the GL knows about go-live opening balances (G-52), for the sub-ledger opening imports.
 */
public interface OpeningBalanceLedger {

    /** Source-ref prefix of the journals the opening trial balance import books. */
    String TRIAL_BALANCE_REF_PREFIX = "OPENING-TB:";

    /**
     * The go-live date of the opening trial balance, once one has been imported for the company.
     * From then on the TB is the single GL source for control-account openings, so a sub-ledger
     * opening import books its open items without a second GL posting.
     */
    Optional<LocalDate> openingTrialBalanceDate(Long companyId);

    /** One account's balance at {@code asOf} (all branches), debit positive. */
    BigDecimal accountBalanceAsOf(Long companyId, Long accountId, LocalDate asOf);
}
