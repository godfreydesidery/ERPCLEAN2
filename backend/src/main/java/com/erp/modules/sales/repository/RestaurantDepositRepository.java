package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.dto.TenderSubtotalDto;
import com.erp.modules.sales.domain.entity.RestaurantDeposit;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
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

    Optional<RestaurantDeposit> findByCompanyIdAndIdempotencyKey(Long companyId, String idempotencyKey);

    /** Deposits this shift took, by payment type; none for a type it did not take. */
    @Query("SELECT new com.erp.modules.sales.domain.dto.TenderSubtotalDto(d.tenderType, SUM(d.amount)) "
            + "FROM RestaurantDeposit d "
            + "WHERE d.companyId = :companyId AND d.posSessionId = :sessionId AND d.entryType = "
            + "com.erp.modules.sales.domain.enums.RestaurantDepositEntryType.TAKEN "
            + "GROUP BY d.tenderType ORDER BY d.tenderType")
    List<TenderSubtotalDto> sumTakenInSession(@Param("companyId") Long companyId,
                                              @Param("sessionId") Long sessionId);

    /** Deposits used on this shift's sales, voided ones left out; null when there were none. */
    @Query("SELECT SUM(d.amount) FROM RestaurantDeposit d, SalesInvoice i "
            + "WHERE d.companyId = :companyId AND d.posSessionId = :sessionId "
            + "AND i.id = d.salesInvoiceId "
            + "AND i.status <> com.erp.modules.sales.domain.enums.InvoiceStatus.VOID")
    BigDecimal sumUsedInSession(@Param("companyId") Long companyId, @Param("sessionId") Long sessionId);
}
