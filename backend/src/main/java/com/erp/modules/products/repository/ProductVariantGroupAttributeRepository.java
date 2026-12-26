package com.erp.modules.products.repository;

import com.erp.modules.products.domain.entity.ProductVariantGroupAttribute;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductVariantGroupAttributeRepository
        extends JpaRepository<ProductVariantGroupAttribute, Long> {

    List<ProductVariantGroupAttribute> findByCompanyIdAndGroupIdInOrderByPositionAsc(
            Long companyId, Collection<Long> groupIds);
}
