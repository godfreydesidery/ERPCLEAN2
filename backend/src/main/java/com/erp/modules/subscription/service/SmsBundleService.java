package com.erp.modules.subscription.service;

import com.erp.modules.subscription.domain.dto.SaveSmsBundleRequest;
import com.erp.modules.subscription.domain.dto.SmsBundleDto;
import java.util.List;

/** The SMS bundles the platform sells (ADR-0090). */
public interface SmsBundleService {

    /** Operator: every bundle, also those no longer sold. */
    List<SmsBundleDto> list();

    SmsBundleDto create(SaveSmsBundleRequest request);

    /** Issued invoices keep the size and price they were sold with. */
    SmsBundleDto update(String uid, SaveSmsBundleRequest request);

    /** The bundles on sale, for tenants to see. */
    List<SmsBundleDto> active();
}
