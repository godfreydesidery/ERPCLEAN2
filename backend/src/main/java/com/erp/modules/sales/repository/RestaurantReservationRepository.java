package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.RestaurantReservation;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantReservationRepository extends JpaRepository<RestaurantReservation, Long> {

    Optional<RestaurantReservation> findByCompanyIdAndUid(Long companyId, String uid);

    /** The booking row, locked: every change to it and every deposit event takes this lock first. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RestaurantReservation r WHERE r.companyId = :companyId AND r.uid = :uid")
    Optional<RestaurantReservation> findByCompanyIdAndUidForUpdate(@Param("companyId") Long companyId,
                                                                   @Param("uid") String uid);

    /** The bookings seated on one order (more than one after a merge), locked in id order. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RestaurantReservation r WHERE r.companyId = :companyId "
            + "AND r.restaurantOrderId = :orderId ORDER BY r.id")
    List<RestaurantReservation> findByCompanyIdAndOrderIdForUpdate(@Param("companyId") Long companyId,
                                                                   @Param("orderId") Long orderId);

    /** The bookings seated on these orders; read only. */
    List<RestaurantReservation> findByCompanyIdAndRestaurantOrderIdInOrderByIdAsc(
            Long companyId, Collection<Long> orderIds);

    /** The branch's bookings that start in [from, to). */
    @Query("SELECT r FROM RestaurantReservation r WHERE r.companyId = :companyId "
            + "AND r.branchId = :branchId AND r.reservedFrom >= :from AND r.reservedFrom < :to "
            + "ORDER BY r.reservedFrom, r.id")
    List<RestaurantReservation> findStartingBetween(@Param("companyId") Long companyId,
                                                    @Param("branchId") Long branchId,
                                                    @Param("from") Instant from,
                                                    @Param("to") Instant to);

    /**
     * Other bookings that hold one of these tables during [from, until): the ones still expected,
     * and the ones seated whose order is still open. Run it while the table rows are locked.
     */
    @Query("SELECT r FROM RestaurantReservation r "
            + "WHERE r.companyId = :companyId AND r.id <> :selfId "
            + "AND r.reservedFrom < :until AND r.reservedUntil > :from "
            + "AND EXISTS (SELECT 1 FROM RestaurantReservation h JOIN h.tableIds t "
            + "  WHERE h.id = r.id AND t IN :tableIds) "
            + "AND (r.status = com.erp.modules.sales.domain.enums.RestaurantReservationStatus.BOOKED "
            + "  OR (r.status = com.erp.modules.sales.domain.enums.RestaurantReservationStatus.SEATED "
            + "    AND EXISTS (SELECT 1 FROM RestaurantOrder o WHERE o.id = r.restaurantOrderId "
            + "      AND o.status IN (com.erp.modules.sales.domain.enums.RestaurantOrderStatus.OPEN, "
            + "                       com.erp.modules.sales.domain.enums.RestaurantOrderStatus.BILLED)))) "
            + "ORDER BY r.reservedFrom, r.id")
    List<RestaurantReservation> findOverlapping(@Param("companyId") Long companyId,
                                                @Param("tableIds") Collection<Long> tableIds,
                                                @Param("selfId") Long selfId,
                                                @Param("from") Instant from,
                                                @Param("until") Instant until);

    /** Bookings still expected that have started or start by {@code soon}, earliest first. */
    @Query("SELECT r FROM RestaurantReservation r WHERE r.companyId = :companyId "
            + "AND r.branchId = :branchId "
            + "AND r.status = com.erp.modules.sales.domain.enums.RestaurantReservationStatus.BOOKED "
            + "AND r.reservedFrom <= :soon AND r.reservedUntil > :now ORDER BY r.reservedFrom, r.id")
    List<RestaurantReservation> findExpected(@Param("companyId") Long companyId,
                                             @Param("branchId") Long branchId,
                                             @Param("now") Instant now, @Param("soon") Instant soon);
}
