package com.erp.modules.subscription.repository;

import com.erp.modules.subscription.domain.entity.SubscriptionPrice;
import com.erp.modules.subscription.domain.enums.BillableItem;
import com.erp.modules.subscription.domain.enums.BillingCycle;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** The operator's price list (ADR-0075 D-1). Platform data: not tenant-scoped. */
public interface SubscriptionPriceRepository extends JpaRepository<SubscriptionPrice, Long> {

    Optional<SubscriptionPrice> findByItemAndBillingCycle(BillableItem item, BillingCycle cycle);

    List<SubscriptionPrice> findAllByOrderByItemAscBillingCycleAsc();
}
