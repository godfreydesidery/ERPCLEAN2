package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;

/**
 * Where one tender's takings go (ADR-0077). Null branch = the whole company; null till = every till
 * of the branch.
 */
public record PosTenderAccountDto(
        String uid,
        TenderType tenderType,
        String branchUid,
        String branchName,
        String tillUid,
        String tillName,
        String cashBankAccountUid,
        String accountCode,
        String accountName,
        /** The account's ledger account is missing or switched off, so its takings are booked as Cash. */
        boolean bookedAsCash
) {}
