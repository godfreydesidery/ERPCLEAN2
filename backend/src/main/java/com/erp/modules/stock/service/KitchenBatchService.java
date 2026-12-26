package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.KitchenBatchDto;
import com.erp.modules.stock.domain.dto.KitchenBatchPreviewDto;
import com.erp.modules.stock.domain.dto.KitchenBatchRequest;
import java.math.BigDecimal;

/** Items made in the kitchen first and then sold or used from stock (ADR-0085 B-4). */
public interface KitchenBatchService {

    /** Takes the ingredients out and puts the batch in. The same key again returns the first batch. */
    KitchenBatchDto create(KitchenBatchRequest request);

    /** Undoes a batch none of which was used. */
    KitchenBatchDto reverse(String uid, String reason);

    /** What the recipe says {@code quantity} needs, with what is on hand and what is missing. */
    KitchenBatchPreviewDto preview(String productUid, BigDecimal quantity, String branchUid,
                                   String locationUid);
}
