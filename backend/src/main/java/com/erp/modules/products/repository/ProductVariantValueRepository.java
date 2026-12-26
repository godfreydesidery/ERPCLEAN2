package com.erp.modules.products.repository;

import com.erp.modules.products.domain.entity.ProductVariantValue;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductVariantValueRepository extends JpaRepository<ProductVariantValue, Long> {

    void deleteByCompanyIdAndProductId(Long companyId, Long productId);
}
