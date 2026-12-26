package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.SetSoldOutRequest;
import com.erp.modules.sales.domain.dto.SoldOutDto;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Items the kitchen has run out of, or has only a few of, today (ADR-0085 A-1). A mark ends by
 * itself the next day.
 */
public interface SoldOutService {

    /** Refusal code: none left. */
    String SOLD_OUT = "SOLD_OUT";

    /** Refusal code: fewer left than were asked for; the message says how many. */
    String ONLY_N_LEFT = "ONLY_N_LEFT";

    /** An item and how much of it is wanted, in {@code unitId} (null = the base unit). */
    record Wanted(Long productId, Long unitId, BigDecimal quantity) {}

    List<SoldOutDto> list(String branchUid);

    SoldOutDto set(SetSoldOutRequest request);

    /** Makes the item available again; nothing to do when it was not marked. */
    void clear(String branchUid, String productUid);

    /**
     * Refuses with {@link #SOLD_OUT} or {@link #ONLY_N_LEFT} when there is not enough. Holds the
     * marks until the caller's transaction ends, so two tills cannot take the last one. The caller
     * has proven the company and branch.
     */
    void assertAvailable(Long companyId, Long branchId, List<Wanted> wanted);

    /**
     * As {@link #assertAvailable}, for raising the quantity of lines ordered at {@code lineAddedAt}.
     * A line older than the mark is not counted against it, so the raise is taken off what is left.
     */
    void assertRaise(Long companyId, Long branchId, List<Wanted> raise, Instant lineAddedAt);
}
