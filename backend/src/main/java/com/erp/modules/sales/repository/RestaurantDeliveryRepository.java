package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.RestaurantDelivery;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantDeliveryRepository extends JpaRepository<RestaurantDelivery, Long> {

    Optional<RestaurantDelivery> findByCompanyIdAndRestaurantOrderId(Long companyId, Long orderId);

    List<RestaurantDelivery> findByCompanyIdAndRestaurantOrderIdIn(Long companyId,
                                                                   Collection<Long> orderIds);
}
