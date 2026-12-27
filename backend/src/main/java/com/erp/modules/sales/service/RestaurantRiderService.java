package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.RestaurantRiderDto;
import com.erp.modules.sales.domain.dto.RestaurantRiderRequest;
import com.erp.modules.sales.domain.dto.RiderOwingDto;
import com.erp.modules.sales.domain.dto.RiderSettlementDto;
import com.erp.modules.sales.domain.dto.SettleRiderRequest;
import java.util.List;

/** Riders and the money they carry (ADR-0085 C-3, C-4). */
public interface RestaurantRiderService {

    List<RestaurantRiderDto> list(String branchUid);

    RestaurantRiderDto create(RestaurantRiderRequest request);

    RestaurantRiderDto update(String uid, RestaurantRiderRequest request);

    /** The unpaid orders each rider took out, at what they come to now. */
    List<RiderOwingDto> owing(String branchUid);

    /** Pays each order in full on one till, all or none. */
    RiderSettlementDto settle(String riderUid, SettleRiderRequest request);
}
