package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PosCustomerAccountDto;
import com.erp.modules.sales.domain.dto.PosDebtPaymentDto;
import com.erp.modules.sales.domain.dto.PosDebtPaymentRequest;

/**
 * A customer's account at the till (G-44, owner ruling 2026-12-23): the balance a cashier sees when
 * a named customer is picked, and debts paid off at the counter. Online only — the offline till
 * never reaches this service.
 */
public interface PosCustomerAccountService {

    /** The customer's balance, overdue amount, credit limit and whether they may buy on account. */
    PosCustomerAccountDto account(String customerUid);

    /**
     * Takes a debt payment on the caller's own open till session: an AR receipt applied to the
     * customer's oldest open invoices first. Cash goes into that session's expected drawer cash.
     *
     * @param idempotencyKey optional client key; a retry with the same key returns the original
     *                       receipt instead of recording the money twice
     */
    PosDebtPaymentDto takeDebtPayment(String sessionUid, String idempotencyKey,
                                      PosDebtPaymentRequest req);
}
