package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.OfferContextDto;
import com.erp.modules.products.domain.dto.OfferRuleDto;
import com.erp.modules.products.domain.dto.PosOfferDto;
import java.time.LocalDate;
import java.util.List;

/** Which offers a sale or a till may use (ADR-0086). Read-only. */
public interface OfferService {

    /**
     * The offers open to this customer, at this branch, for these items. The caller still asks each
     * rule whether it is running at the line's own time.
     */
    List<OfferRuleDto> offersFor(OfferContextDto context);

    /**
     * The offers a till may apply without the server: single items only, with no spend threshold,
     * use limit, coupon, customer or customer group.
     *
     * @param today the company's date; offers that ended before yesterday are left out
     */
    List<PosOfferDto> offlineOffers(Long companyId, Long branchId, LocalDate today);

    /**
     * The offer an offline sale names, as it applies to one item; empty when the company has no
     * such offer. The caller still asks the rule whether it was running at the time of the sale.
     */
    java.util.Optional<com.erp.modules.products.domain.dto.SoldOfferDto> offerAsSold(
            Long companyId, Long branchId, String offerUid, Long productId, java.time.Instant soldAt);
}
