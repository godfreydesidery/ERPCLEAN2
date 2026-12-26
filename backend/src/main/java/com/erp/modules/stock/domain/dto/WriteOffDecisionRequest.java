package com.erp.modules.stock.domain.dto;

import jakarta.validation.constraints.Size;

public record WriteOffDecisionRequest(
        @Size(max = 500, message = "The note is too long.") String note) {
}
