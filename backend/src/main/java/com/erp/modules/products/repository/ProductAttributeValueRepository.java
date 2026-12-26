package com.erp.modules.products.repository;

import com.erp.modules.products.domain.entity.ProductAttributeValue;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductAttributeValueRepository extends JpaRepository<ProductAttributeValue, Long> {

    Optional<ProductAttributeValue> findByUid(String uid);

    List<ProductAttributeValue> findByCompanyIdOrderBySortOrderAscValueAsc(Long companyId);

    List<ProductAttributeValue> findByCompanyIdAndUidIn(Long companyId, Collection<String> uids);

    @Query("SELECT v FROM ProductAttributeValue v WHERE v.companyId = :companyId "
            + "AND v.attributeId = :attributeId AND LOWER(TRIM(v.value)) = LOWER(TRIM(:value))")
    Optional<ProductAttributeValue> findByValue(@Param("companyId") Long companyId,
                                                @Param("attributeId") Long attributeId,
                                                @Param("value") String value);

    @Query("SELECT COUNT(v) > 0 FROM ProductAttributeValue v WHERE v.companyId = :companyId "
            + "AND v.attributeId = :attributeId AND LOWER(TRIM(v.value)) = LOWER(TRIM(:value)) "
            + "AND v.id <> :exceptId")
    boolean valueTaken(@Param("companyId") Long companyId, @Param("attributeId") Long attributeId,
                       @Param("value") String value, @Param("exceptId") Long exceptId);
}
