package com.erp.modules.stock.domain.dto;

import com.erp.modules.stock.domain.enums.WriteOffReason;
import java.math.BigDecimal;

public record WriteOffSummaryRowDto(
        WriteOffReason reason, int documents, BigDecimal quantity, BigDecimal value) {
}
