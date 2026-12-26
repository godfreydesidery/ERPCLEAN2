package com.erp.modules.products.domain.dto;

import com.erp.platform.common.domain.MasterStatus;
import java.util.List;

/** An attribute with all its values (#489). */
public record ProductAttributeDto(Long id, String uid, Long companyId, String name,
                                  MasterStatus status, List<Value> values) {

    public record Value(Long id, String uid, String value, int sortOrder, MasterStatus status) {}
}
