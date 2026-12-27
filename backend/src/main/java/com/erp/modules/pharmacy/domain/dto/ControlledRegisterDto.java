package com.erp.modules.pharmacy.domain.dto;

import java.util.List;

/** The register of one medicine at the caller's branch, read from stock. */
public record ControlledRegisterDto(
        ControlledProductDto product,
        List<ControlledRegisterRowDto> rows,
        List<BatchBalanceDto> balances,
        List<WaitingSaleDto> waiting) {
}
