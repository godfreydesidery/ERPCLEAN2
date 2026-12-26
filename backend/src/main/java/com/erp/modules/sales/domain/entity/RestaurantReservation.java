package com.erp.modules.sales.domain.entity;

import com.erp.modules.sales.domain.enums.RestaurantReservationStatus;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import lombok.Getter;
import org.hibernate.annotations.BatchSize;

/**
 * A table booking (ADR-0085 C-1). It holds its tables for its time; the service refuses an overlap
 * while it holds the table rows locked. Transitions are behaviour methods here.
 */
@Getter
@Entity
@Table(name = "restaurant_reservations")
public class RestaurantReservation extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    /** {@code RSV-####}, per company. */
    @Column(name = "reservation_number", nullable = false, length = 30, updatable = false)
    private String reservationNumber;

    @Column(name = "guest_name", nullable = false, length = 120)
    private String guestName;

    @Column(name = "guest_phone", length = 30)
    private String guestPhone;

    @Column(name = "party_size", nullable = false)
    private Short partySize;

    @Column(name = "reserved_from", nullable = false)
    private Instant reservedFrom;

    @Column(name = "reserved_until", nullable = false)
    private Instant reservedUntil;

    @Column(name = "note", length = 255)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 12)
    private RestaurantReservationStatus status = RestaurantReservationStatus.BOOKED;

    @Column(name = "restaurant_order_id")
    private Long restaurantOrderId;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private Long cancelledBy;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @ElementCollection
    @CollectionTable(name = "restaurant_reservation_tables",
            joinColumns = @JoinColumn(name = "restaurant_reservation_id"))
    @Column(name = "restaurant_table_id", nullable = false)
    @BatchSize(size = 100)
    private Set<Long> tableIds = new HashSet<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected RestaurantReservation() {}

    public RestaurantReservation(Long companyId, Long branchId, String reservationNumber,
                                 Long createdBy) {
        this.companyId         = companyId;
        this.branchId          = branchId;
        this.reservationNumber = reservationNumber;
        this.createdBy         = createdBy;
    }

    /** Who, when and at which tables. Only while BOOKED. */
    public void plan(String guestName, String guestPhone, Short partySize, Instant from,
                     Instant until, Collection<Long> tables, String note) {
        assertBooked();
        this.guestName     = guestName;
        this.guestPhone    = guestPhone;
        this.partySize     = partySize;
        this.reservedFrom  = from;
        this.reservedUntil = until;
        this.note          = note;
        this.tableIds.retainAll(tables);
        this.tableIds.addAll(tables);
    }

    public void seat(Long orderId, Long by, Instant at) {
        assertBooked();
        this.status            = RestaurantReservationStatus.SEATED;
        this.restaurantOrderId = orderId;
        touch(by, at);
    }

    /** The guests' order was merged into another one: the booking and its deposit follow it. */
    public void followOrder(Long orderId, Long by, Instant at) {
        this.restaurantOrderId = orderId;
        touch(by, at);
    }

    public void cancel(String reason, Long by, Instant at) {
        assertBooked();
        this.status       = RestaurantReservationStatus.CANCELLED;
        this.cancelReason = reason;
        this.cancelledBy  = by;
        this.cancelledAt  = at;
        touch(by, at);
    }

    public void noShow(Long by, Instant at) {
        assertBooked();
        if (at.isBefore(reservedFrom)) {
            throw new IllegalStateException(
                    "The booking has not started yet. Mark a no-show once its time has come.");
        }
        this.status = RestaurantReservationStatus.NO_SHOW;
        touch(by, at);
    }

    public void touch(Long by, Instant at) {
        this.updatedBy = by;
        this.updatedAt = at;
    }

    public void assertBooked() {
        switch (status) {
            case SEATED -> throw new IllegalStateException("These guests are already seated.");
            case CANCELLED -> throw new IllegalStateException("This booking was cancelled.");
            case NO_SHOW -> throw new IllegalStateException(
                    "This booking was marked as a no-show. Make a new booking instead.");
            default -> { }
        }
    }
}
