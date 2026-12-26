package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.CreateRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationRequest;
import com.erp.modules.sales.domain.dto.SeatReservationRequest;
import com.erp.modules.sales.domain.entity.RestaurantReservation;
import com.erp.modules.sales.domain.entity.RestaurantTable;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.domain.enums.RestaurantReservationStatus;
import com.erp.modules.sales.repository.RestaurantOrderRepository;
import com.erp.modules.sales.repository.RestaurantReservationRepository;
import com.erp.modules.sales.repository.RestaurantTableRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.time.CompanyCalendar;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RestaurantReservationServiceImpl implements RestaurantReservationService {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM HH:mm");
    private static final Comparator<RestaurantTable> FLOOR_ORDER = Comparator
            .comparing(RestaurantTable::getSortOrder).thenComparing(RestaurantTable::getName);

    private final RestaurantReservationRepository reservations;
    private final RestaurantTableRepository tables;
    private final RestaurantOrderRepository orderRows;
    private final RestaurantOrderService orders;
    private final RestaurantDepositLedger deposits;
    private final SalesDepthNumberGenerator numberGen;
    private final RestaurantScope scope;
    private final CompanyCalendar calendar;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public RestaurantReservationServiceImpl(RestaurantReservationRepository reservations,
                                            RestaurantTableRepository tables,
                                            RestaurantOrderRepository orderRows,
                                            RestaurantOrderService orders,
                                            RestaurantDepositLedger deposits,
                                            SalesDepthNumberGenerator numberGen,
                                            RestaurantScope scope, CompanyCalendar calendar,
                                            AuditService audit, JdbcTemplate jdbc) {
        this.reservations = reservations;
        this.tables       = tables;
        this.orderRows    = orderRows;
        this.orders       = orders;
        this.deposits     = deposits;
        this.numberGen    = numberGen;
        this.scope        = scope;
        this.calendar     = calendar;
        this.audit        = audit;
        this.jdbc         = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RestaurantReservationDto> list(String branchUid, LocalDate from, LocalDate to,
                                               List<RestaurantReservationStatus> statuses) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(branchUid);
        LocalDate first = from != null ? from : to != null ? to : calendar.today(companyId);
        LocalDate last = to != null ? to : first;
        if (last.isBefore(first)) {
            throw new IllegalArgumentException("The end date cannot be before the start date.");
        }
        return toDtos(companyId, reservations.findStartingBetween(companyId, branchId,
                        calendar.startOfDay(companyId, first),
                        calendar.endOfDayExclusive(companyId, last)).stream()
                .filter(r -> statuses == null || statuses.isEmpty() || statuses.contains(r.getStatus()))
                .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public RestaurantReservationDto get(String uid) {
        var r = reservations.findByCompanyIdAndUid(scope.companyId(), uid)
                .orElseThrow(() -> NotFoundException.of("RestaurantReservation", uid));
        scope.assertCanActOn(r.getCompanyId(), r.getBranchId());
        return toDto(r);
    }

    @Override
    public RestaurantReservationDto create(RestaurantReservationRequest req) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(req.branchUid());
        // Tables first: the lock also keeps two first-ever bookings from racing for one number.
        List<RestaurantTable> held = lockFreeTables(companyId, branchId, -1L, req);
        var r = new RestaurantReservation(companyId, branchId,
                numberGen.nextRestaurantReservation(companyId), scope.actorId());
        plan(r, req, held);
        r = reservations.save(r);
        audit(AuditActions.RESTAURANT_RESERVATION_CREATE, r, planDetail(r, held));
        return toDto(r);
    }

    @Override
    public RestaurantReservationDto update(String uid, RestaurantReservationRequest req) {
        var r = lock(uid);
        r.assertBooked();
        List<RestaurantTable> held =
                lockFreeTables(r.getCompanyId(), r.getBranchId(), r.getId(), req);
        plan(r, req, held);
        r.touch(scope.actorId(), Instant.now());
        audit(AuditActions.RESTAURANT_RESERVATION_UPDATE, r, planDetail(r, held));
        return toDto(r);
    }

    @Override
    public RestaurantOrderDto seat(String uid, SeatReservationRequest req) {
        var r = lock(uid);
        r.assertBooked();
        if (!r.getBranchId().equals(scope.branchId(null))) {
            throw new IllegalArgumentException(
                    "This booking is for another branch. Switch to that branch to seat the guests.");
        }
        String tableUid = req == null || req.tableUid() == null || req.tableUid().isBlank() ? null
                : req.tableUid().trim();
        if (tableUid == null) {
            tableUid = tables.findByCompanyIdAndIdIn(r.getCompanyId(), r.getTableIds()).stream()
                    .min(FLOOR_ORDER).map(RestaurantTable::getUid)
                    .orElseThrow(() -> new IllegalArgumentException("Choose a table for these guests."));
        }
        // A table with guests on it is allowed: the till warns, and one table may hold two orders.
        RestaurantOrderDto order = orders.open(new CreateRestaurantOrderRequest(
                RestaurantOrderType.DINE_IN, tableUid, r.getPartySize(), r.getNote(),
                req == null ? null : req.waiterUid(), r.getGuestName()));
        r.seat(order.id(), scope.actorId(), Instant.now());
        audit(AuditActions.RESTAURANT_RESERVATION_SEAT, r,
                Map.of("orderNumber", order.orderNumber(), "table", order.tableName()));
        return order;
    }

    @Override
    public RestaurantReservationDto cancel(String uid, String reason) {
        var r = lock(uid);
        r.assertBooked();
        BigDecimal held = deposits.held(r.getCompanyId(), r.getId());
        if (held.signum() > 0) {
            throw new IllegalStateException("This booking still holds a deposit of "
                    + held.stripTrailingZeros().toPlainString()
                    + ". Give the deposit back first, then cancel the booking.");
        }
        r.cancel(reason.trim(), scope.actorId(), Instant.now());
        audit(AuditActions.RESTAURANT_RESERVATION_CANCEL, r, Map.of("reason", r.getCancelReason()));
        return toDto(r);
    }

    @Override
    public RestaurantReservationDto noShow(String uid) {
        var r = lock(uid);
        r.noShow(scope.actorId(), Instant.now());
        audit(AuditActions.RESTAURANT_RESERVATION_NO_SHOW, r, Map.of());
        return toDto(r);
    }

    // -------------------------------------------------------------------------

    private RestaurantReservation lock(String uid) {
        var r = reservations.findByCompanyIdAndUidForUpdate(scope.companyId(), uid)
                .orElseThrow(() -> NotFoundException.of("RestaurantReservation", uid));
        scope.assertCanActOn(r.getCompanyId(), r.getBranchId());
        return r;
    }

    /**
     * Checks the time, locks the tables in id order and only then looks for another booking, so of
     * two people booking one table at the same moment the second one sees the first one's booking.
     */
    private List<RestaurantTable> lockFreeTables(Long companyId, Long branchId, Long selfId,
                                                 RestaurantReservationRequest req) {
        if (!req.reservedUntil().isAfter(req.reservedFrom())) {
            throw new IllegalArgumentException("The booking must end after it starts.");
        }
        if (!req.reservedUntil().isAfter(Instant.now())) {
            throw new IllegalArgumentException("This time has already passed. Choose a later time.");
        }
        Set<String> uids = req.tableUids() == null ? Set.of()
                : req.tableUids().stream().map(String::trim).collect(Collectors.toSet());
        if (uids.isEmpty()) {
            return List.of();
        }
        List<RestaurantTable> held = tables.findByCompanyIdAndUidInForUpdate(companyId, uids);
        if (held.size() != uids.size()) {
            throw new NotFoundException("One of the tables was not found.");
        }
        for (RestaurantTable t : held) {
            if (!t.getBranchId().equals(branchId)) {
                throw new IllegalArgumentException("That table belongs to another branch.");
            }
            if (t.getStatus() != MasterStatus.ACTIVE) {
                throw new IllegalArgumentException("Table " + t.getName() + " is not in use.");
            }
        }
        Map<Long, RestaurantTable> byId = held.stream()
                .collect(Collectors.toMap(RestaurantTable::getId, Function.identity()));
        reservations.findOverlapping(companyId, byId.keySet(), selfId, req.reservedFrom(),
                req.reservedUntil()).stream().findFirst().ifPresent(other -> {
                    String names = other.getTableIds().stream().map(byId::get)
                            .filter(Objects::nonNull).sorted(FLOOR_ORDER)
                            .map(RestaurantTable::getName).collect(Collectors.joining(", "));
                    ZoneId zone = calendar.zoneOf(companyId);
                    throw new ConflictException("Table " + names + " is already booked from "
                            + WHEN.format(other.getReservedFrom().atZone(zone)) + " to "
                            + WHEN.format(other.getReservedUntil().atZone(zone)) + " ("
                            + other.getReservationNumber() + "). Choose another table or time.");
                });
        return held;
    }

    private static void plan(RestaurantReservation r, RestaurantReservationRequest req,
                             List<RestaurantTable> held) {
        r.plan(req.guestName().trim(), blankToNull(req.guestPhone()), req.partySize(),
                req.reservedFrom(), req.reservedUntil(),
                held.stream().map(RestaurantTable::getId).toList(), blankToNull(req.note()));
    }

    private static Map<String, Object> planDetail(RestaurantReservation r,
                                                  List<RestaurantTable> held) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("guestName", r.getGuestName());
        d.put("partySize", String.valueOf(r.getPartySize()));
        d.put("from", r.getReservedFrom().toString());
        d.put("until", r.getReservedUntil().toString());
        d.put("tables", held.stream().map(RestaurantTable::getName).collect(Collectors.joining(", ")));
        return d;
    }

    private void audit(String action, RestaurantReservation r, Map<String, Object> detail) {
        Map<String, Object> d = new LinkedHashMap<>(detail);
        d.put("number", r.getReservationNumber());
        audit.record(AuditEvent.of(action, "restaurant_reservations", r.getId(), r.getUid()).detail(d));
    }

    private RestaurantReservationDto toDto(RestaurantReservation r) {
        return toDtos(r.getCompanyId(), List.of(r)).get(0);
    }

    private List<RestaurantReservationDto> toDtos(Long companyId, List<RestaurantReservation> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Set<Long> tableIds = new HashSet<>();
        list.forEach(r -> tableIds.addAll(r.getTableIds()));
        Map<Long, RestaurantTable> tableById = tableIds.isEmpty() ? Map.of()
                : tables.findByCompanyIdAndIdIn(companyId, tableIds).stream()
                        .collect(Collectors.toMap(RestaurantTable::getId, Function.identity()));
        Collection<Long> orderIds = list.stream().map(RestaurantReservation::getRestaurantOrderId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> orderUids = orderIds.isEmpty() ? Map.of()
                : orderRows.findByCompanyIdAndIdIn(companyId, orderIds).stream()
                        .collect(Collectors.toMap(o -> o.getId(), o -> o.getUid()));
        var accounts = deposits.accounts(companyId,
                list.stream().map(RestaurantReservation::getId).toList());
        String currency = jdbc.queryForObject("SELECT base_currency FROM companies WHERE id = ?",
                String.class, companyId);
        return list.stream().map(r -> {
            var account = accounts.getOrDefault(r.getId(), RestaurantDepositLedger.Account.EMPTY);
            return new RestaurantReservationDto(r.getUid(), r.getReservationNumber(),
                    r.getGuestName(), r.getGuestPhone(), r.getPartySize(), r.getReservedFrom(),
                    r.getReservedUntil(),
                    r.getTableIds().stream().map(tableById::get).filter(Objects::nonNull)
                            .sorted(FLOOR_ORDER)
                            .map(t -> new RestaurantReservationDto.Table(t.getUid(), t.getName()))
                            .toList(),
                    r.getNote(), r.getStatus(),
                    r.getRestaurantOrderId() == null ? null : orderUids.get(r.getRestaurantOrderId()),
                    account.held(), currency, account.entries(), r.getCancelReason());
        }).toList();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
