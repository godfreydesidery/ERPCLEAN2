package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.MobileTillStatusDto;
import com.erp.modules.sales.domain.dto.OpenMobileTillSessionRequest;

/** The caller's own phone till at their current branch (ADR-0074 D-3). */
public interface MobileTillService {

    /** Reads the caller's state without changing anything. */
    MobileTillStatusDto status();

    /**
     * Finds or creates the caller's phone till at the current branch and opens its shift when none
     * is open. Idempotent: a second call returns the same open shift. Refused, with the same
     * message {@link #status()} reports, whenever the caller cannot sell.
     */
    MobileTillStatusDto openSession(OpenMobileTillSessionRequest request);
}
