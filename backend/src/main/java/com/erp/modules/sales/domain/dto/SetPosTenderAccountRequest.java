package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Sends a tender's takings to an account (ADR-0077). Neither branch nor till = the whole company;
 * a till implies its own branch. Setting the same scope again replaces its account.
 */
public record SetPosTenderAccountRequest(
        @NotBlank @Size(max = 26) String companyUid,
        @Size(max = 26) String branchUid,
        @Size(max = 26) String tillUid,
        @NotNull TenderType tenderType,
        @NotBlank @Size(max = 26) String cashBankAccountUid
) {}
