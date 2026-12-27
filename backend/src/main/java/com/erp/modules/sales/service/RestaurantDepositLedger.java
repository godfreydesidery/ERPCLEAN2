package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.RestaurantDepositDto;
import com.erp.modules.sales.domain.dto.SessionDepositsDto;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.RestaurantDeposit;
import com.erp.modules.sales.domain.entity.RestaurantReservation;
import com.erp.modules.sales.domain.enums.RestaurantDepositEntryType;
import com.erp.modules.sales.repository.RestaurantDepositRepository;
import com.erp.modules.sales.repository.RestaurantReservationRepository;
import com.erp.modules.iam.service.UserLookupService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * What is held of each booking's deposit (ADR-0085 C-2): TAKEN - USED - REFUNDED - KEPT. A USED row
 * whose sale was voided does not count, so voiding the sale is all it takes to hold the money again.
 * To spend a balance, lock the booking first.
 */
@Component
class RestaurantDepositLedger {

    record Account(BigDecimal held, List<RestaurantDepositDto> entries) {
        static final Account EMPTY = new Account(BigDecimal.ZERO, List.of());
    }

    /** What one booking puts towards a bill. */
    record Share(RestaurantReservation booking, BigDecimal amount) {}

    private final RestaurantDepositRepository deposits;
    private final RestaurantReservationRepository reservations;
    private final UserLookupService userLookup;

    RestaurantDepositLedger(RestaurantDepositRepository deposits,
                            RestaurantReservationRepository reservations,
                            UserLookupService userLookup) {
        this.deposits     = deposits;
        this.reservations = reservations;
        this.userLookup   = userLookup;
    }

    /** Held for each order through the bookings seated on it; an order without any is absent. */
    Map<Long, BigDecimal> heldByOrder(Long companyId, Collection<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        var seated = reservations.findByCompanyIdAndRestaurantOrderIdInOrderByIdAsc(companyId, orderIds);
        Map<Long, Account> held = accounts(companyId,
                seated.stream().map(RestaurantReservation::getId).toList());
        Map<Long, BigDecimal> out = new HashMap<>();
        for (RestaurantReservation r : seated) {
            BigDecimal amount = held.getOrDefault(r.getId(), Account.EMPTY).held();
            if (amount.signum() > 0) {
                out.merge(r.getRestaurantOrderId(), amount, BigDecimal::add);
            }
        }
        return out;
    }

    /**
     * What the order's bookings put towards {@code bill}, oldest booking first; empty when nothing is
     * held. Locks the bookings, so call it before the shift is locked and in the paying transaction.
     */
    List<Share> shares(Long companyId, Long orderId, BigDecimal bill) {
        List<Share> out = new ArrayList<>();
        BigDecimal rest = bill;
        for (RestaurantReservation r
                : reservations.findByCompanyIdAndOrderIdForUpdate(companyId, orderId)) {
            BigDecimal amount = held(companyId, r.getId()).min(rest);
            if (amount.signum() > 0) {
                out.add(new Share(r, amount));
                rest = rest.subtract(amount);
            }
        }
        return out;
    }

    /** True when all the money behind these shares is in this currency. */
    boolean heldIn(List<Share> shares, String currency) {
        return accounts(shares.get(0).booking().getCompanyId(),
                shares.stream().map(s -> s.booking().getId()).toList()).values().stream()
                .flatMap(a -> a.entries().stream()).allMatch(e -> e.currency().equals(currency));
    }

    void use(List<Share> shares, Long sessionId, Long invoiceId, String currency, Long actorId) {
        shares.forEach(s -> deposits.save(RestaurantDeposit.used(s.booking(), sessionId, invoiceId,
                s.amount(), currency, actorId)));
    }

    /** What the shift took and used. */
    SessionDepositsDto ofSession(PosSession session) {
        BigDecimal used = deposits.sumUsedInSession(session.getCompanyId(), session.getId());
        return new SessionDepositsDto(
                deposits.sumTakenInSession(session.getCompanyId(), session.getId()),
                used == null ? BigDecimal.ZERO : used);
    }

    BigDecimal held(Long companyId, Long reservationId) {
        return accounts(companyId, List.of(reservationId))
                .getOrDefault(reservationId, Account.EMPTY).held();
    }

    /** By booking id; a booking without any deposit is absent. */
    Map<Long, Account> accounts(Long companyId, Collection<Long> reservationIds) {
        if (reservationIds.isEmpty()) {
            return Map.of();
        }
        List<RestaurantDeposit> rows = deposits
                .findByCompanyIdAndRestaurantReservationIdInOrderByIdAsc(companyId, reservationIds);
        if (rows.isEmpty()) {
            return Map.of();
        }
        Set<Long> voided = rows.stream()
                .noneMatch(d -> d.getEntryType() == RestaurantDepositEntryType.USED) ? Set.of()
                : new HashSet<>(deposits.findIdsUsedOnVoidedSales(companyId, reservationIds));
        Map<Long, String> names = userLookup.displayNamesByIds(rows.stream()
                .map(RestaurantDeposit::getCreatedBy).collect(Collectors.toSet()));
        Map<Long, BigDecimal> held = new HashMap<>();
        Map<Long, List<RestaurantDepositDto>> entries = new HashMap<>();
        for (RestaurantDeposit d : rows) {
            boolean returned = voided.contains(d.getId());
            BigDecimal change = d.getEntryType() == RestaurantDepositEntryType.TAKEN ? d.getAmount()
                    : returned ? BigDecimal.ZERO : d.getAmount().negate();
            held.merge(d.getRestaurantReservationId(), change, BigDecimal::add);
            entries.computeIfAbsent(d.getRestaurantReservationId(), k -> new ArrayList<>())
                    .add(new RestaurantDepositDto(d.getUid(), d.getEntryType(), d.getTenderType(),
                            d.getAmount(), d.getCurrency(), d.getReference(), d.getReason(),
                            d.getCreatedAt(), names.get(d.getCreatedBy()), returned));
        }
        Map<Long, Account> out = new HashMap<>();
        entries.forEach((id, list) -> out.put(id, new Account(held.get(id), list)));
        return out;
    }
}
