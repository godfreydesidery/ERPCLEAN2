package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.RestaurantDepositDto;
import com.erp.modules.sales.domain.entity.RestaurantDeposit;
import com.erp.modules.sales.domain.enums.RestaurantDepositEntryType;
import com.erp.modules.sales.repository.RestaurantDepositRepository;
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

    private final RestaurantDepositRepository deposits;
    private final UserLookupService userLookup;

    RestaurantDepositLedger(RestaurantDepositRepository deposits, UserLookupService userLookup) {
        this.deposits   = deposits;
        this.userLookup = userLookup;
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
