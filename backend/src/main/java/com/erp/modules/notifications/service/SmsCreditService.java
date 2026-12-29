package com.erp.modules.notifications.service;

import com.erp.modules.notifications.domain.dto.AdjustSmsCreditRequest;
import com.erp.modules.notifications.domain.dto.SmsCreditDto;

/** Prepaid SMS balances, for the operator and for the tenant itself (ADR-0090). */
public interface SmsCreditService {

    /** The caller's own tenant. */
    SmsCreditDto mine();

    /** Operator: one tenant's balance and its latest changes. */
    SmsCreditDto of(String organisationUid);

    /** Operator: correct a balance by hand, with a reason. */
    SmsCreditDto adjust(String organisationUid, AdjustSmsCreditRequest request);
}
