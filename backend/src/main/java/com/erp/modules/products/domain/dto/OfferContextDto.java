package com.erp.modules.products.domain.dto;

import com.erp.modules.parties.domain.enums.CustomerSegment;
import java.time.LocalDate;
import java.util.Set;

/**
 * Who is buying what, where: the filters that do not depend on the time of day. All ids come from
 * the loaded document, never from the caller.
 */
public record OfferContextDto(
        Long companyId, Long branchId, Long customerId, CustomerSegment segment, String currency,
        LocalDate from, LocalDate to, Set<Long> productIds
) {
}
