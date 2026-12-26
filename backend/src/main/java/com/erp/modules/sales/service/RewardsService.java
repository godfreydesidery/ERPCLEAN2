package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.AdjustPointsRequest;
import com.erp.modules.sales.domain.dto.CustomerPointsDto;
import com.erp.modules.sales.domain.dto.PosRewardsDto;
import com.erp.modules.sales.domain.dto.RewardsSettingsDto;

/** A company's points and voucher settings, and each customer's points (ADR-0086). */
public interface RewardsService {

    RewardsSettingsDto settings(String companyUid);

    RewardsSettingsDto saveSettings(String companyUid, RewardsSettingsDto body);

    /** What the till may offer; {@code customerId} adds that customer's points. */
    PosRewardsDto forTill(Long companyId, Long customerId);

    CustomerPointsDto points(String customerUid);

    CustomerPointsDto adjust(String customerUid, AdjustPointsRequest req);

    /** Lapses idle points and closes expired vouchers of one company. */
    void expire(Long companyId);
}
