package com.erp.modules.purchases.service;

/**
 * Whether a product may only be received with its batch number, supplied by the module that knows
 * (ADR-0087: controlled medicines) so purchases never imports it.
 */
public interface BatchNumberRequirement {

    boolean requiresBatchNumber(Long companyId, Long productId);
}
