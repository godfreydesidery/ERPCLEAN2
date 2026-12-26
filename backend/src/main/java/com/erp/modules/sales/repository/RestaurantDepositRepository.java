package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.RestaurantDeposit;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantDepositRepository extends JpaRepository<RestaurantDeposit, Long> {

    List<RestaurantDeposit> findByCompanyIdAndRestaurantReservationIdInOrderByIdAsc(
            Long companyId, Collection<Long> reservationIds);

    /** The deposit rows of these bookings whose sale was voided: that money is held again. */
    @Query("SELECT d.id FROM RestaurantDeposit d, SalesInvoice i "
            + "WHERE d.companyId = :companyId AND d.restaurantReservationId IN :reservationIds "
            + "AND i.id = d.salesInvoiceId "
            + "AND i.status = com.erp.modules.sales.domain.enums.InvoiceStatus.VOID")
    List<Long> findIdsUsedOnVoidedSales(@Param("companyId") Long companyId,
                                        @Param("reservationIds") Collection<Long> reservationIds);
}
