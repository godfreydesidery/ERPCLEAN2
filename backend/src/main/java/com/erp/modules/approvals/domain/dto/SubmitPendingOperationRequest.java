package com.erp.modules.approvals.domain.dto;

import com.erp.modules.approvals.domain.enums.PendingOperationType;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;

/** {@code payload} is the body of the document's normal endpoint. */
public record SubmitPendingOperationRequest(
        @NotNull PendingOperationType documentType,
        @NotNull JsonNode payload
) {}
