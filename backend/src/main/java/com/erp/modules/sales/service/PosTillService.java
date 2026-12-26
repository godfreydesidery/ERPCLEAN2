package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.PosTillDto;
import java.util.List;

/**
 * CRUD for POS tills (ADR-0029 D-5).
 */
public interface PosTillService {

    PosTillDto createTill(CreatePosTillRequest request);

    PosTillDto getTillByUid(String uid);

    List<PosTillDto> listTillsByBranch(Long companyId, Long branchId);

    /** ADR-0084 A-1: rename a till, set or clear its safe. */
    PosTillDto updateTill(String uid, com.erp.modules.sales.domain.dto.UpdatePosTillRequest request);

    void deactivateTill(String uid);

    /** Brings a deactivated till back into use; refused for an active or archived one. */
    PosTillDto reactivateTill(String uid);

    /** ADR-0068 D-1: allow or stop offline selling on this till. */
    PosTillDto setOfflineAllowed(String uid, boolean offlineAllowed);

    /** ADR-0085 D-1: makes this till the branch's one restaurant main till, or stops it being it. */
    PosTillDto setRestaurantOfflineMain(String uid, boolean main);
}
