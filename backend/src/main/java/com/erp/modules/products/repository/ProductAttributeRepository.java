package com.erp.modules.products.repository;

import com.erp.modules.products.domain.entity.ProductAttribute;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductAttributeRepository extends JpaRepository<ProductAttribute, Long> {

    Optional<ProductAttribute> findByUid(String uid);

    List<ProductAttribute> findByCompanyIdOrderByNameAsc(Long companyId);

    List<ProductAttribute> findByCompanyIdAndUidIn(Long companyId, Collection<String> uids);

    List<ProductAttribute> findByCompanyIdAndIdIn(Long companyId, Collection<Long> ids);

    @Query("SELECT a FROM ProductAttribute a WHERE a.companyId = :companyId "
            + "AND LOWER(TRIM(a.name)) = LOWER(TRIM(:name))")
    Optional<ProductAttribute> findByName(@Param("companyId") Long companyId,
                                          @Param("name") String name);

    @Query("SELECT COUNT(a) > 0 FROM ProductAttribute a WHERE a.companyId = :companyId "
            + "AND LOWER(TRIM(a.name)) = LOWER(TRIM(:name)) AND a.id <> :exceptId")
    boolean nameTaken(@Param("companyId") Long companyId, @Param("name") String name,
                      @Param("exceptId") Long exceptId);
}
