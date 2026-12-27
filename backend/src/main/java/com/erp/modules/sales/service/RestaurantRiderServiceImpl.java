package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PayRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.QuoteRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.RestaurantPaymentDto;
import com.erp.modules.sales.domain.dto.RestaurantRiderDto;
import com.erp.modules.sales.domain.dto.RestaurantRiderRequest;
import com.erp.modules.sales.domain.dto.RiderOwingDto;
import com.erp.modules.sales.domain.dto.RiderSettlementDto;
import com.erp.modules.sales.domain.dto.SettleRiderRequest;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.entity.RestaurantRider;
import com.erp.modules.sales.domain.enums.RestaurantDeliveryStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.RestaurantOrderRepository;
import com.erp.modules.sales.repository.RestaurantRiderRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RestaurantRiderServiceImpl implements RestaurantRiderService {

    /** What a rider can hand in. */
    private static final Set<TenderType> SETTLE_TENDERS =
            EnumSet.of(TenderType.CASH, TenderType.MOBILE_MONEY, TenderType.CARD);

    private final RestaurantRiderRepository riders;
    private final RestaurantOrderRepository orderRows;
    private final RestaurantOrderService orders;
    private final RestaurantDeliveryStore store;
    private final RestaurantScope scope;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public RestaurantRiderServiceImpl(RestaurantRiderRepository riders,
                                      RestaurantOrderRepository orderRows,
                                      RestaurantOrderService orders, RestaurantDeliveryStore store,
                                      RestaurantScope scope, AuditService audit,
                                      JdbcTemplate jdbc) {
        this.riders    = riders;
        this.orderRows = orderRows;
        this.orders    = orders;
        this.store     = store;
        this.scope     = scope;
        this.audit     = audit;
        this.jdbc      = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RestaurantRiderDto> list(String branchUid) {
        Long companyId = scope.companyId();
        return riders.findByCompanyIdAndBranchIdOrderByNameAsc(companyId, scope.branchId(branchUid))
                .stream().map(RestaurantRiderServiceImpl::toDto).toList();
    }

    @Override
    public RestaurantRiderDto create(RestaurantRiderRequest req) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(req.branchUid());
        String name = req.name().trim();
        assertNameFree(companyId, branchId, name, null);
        var r = new RestaurantRider(companyId, branchId, name, scope.actorId());
        r.setPhone(blankToNull(req.phone()));
        if (req.status() != null) {
            r.setStatus(req.status());
        }
        r = riders.save(r);
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_RIDER_CREATE, "restaurant_riders",
                r.getId(), r.getUid()).detail(Map.of("name", name)));
        return toDto(r);
    }

    @Override
    public RestaurantRiderDto update(String uid, RestaurantRiderRequest req) {
        var r = rider(uid);
        String name = req.name().trim();
        assertNameFree(r.getCompanyId(), r.getBranchId(), name, r.getId());
        r.setName(name);
        r.setPhone(blankToNull(req.phone()));
        if (req.status() != null) {
            r.setStatus(req.status());
        }
        r.setUpdatedAt(Instant.now());
        r.setUpdatedBy(scope.actorId());
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_RIDER_UPDATE, "restaurant_riders",
                r.getId(), r.getUid()).detail(Map.of("name", name, "status", r.getStatus().name())));
        return toDto(r);
    }

    // -------------------------------------------------------------------------
    // Rider money (C-4)
    // -------------------------------------------------------------------------

    private record Unpaid(String riderUid, String riderName, String orderUid, BigDecimal billed) {}

    /**
     * Runs outside a transaction so that each order is priced in its own: a refusal inside a shared
     * one would fail the whole list even after being caught.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public List<RiderOwingDto> owing(String branchUid) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(branchUid);
        String currency = jdbc.queryForObject("SELECT base_currency FROM companies WHERE id = ?",
                String.class, companyId);
        List<Unpaid> unpaid = jdbc.query("""
                SELECT r.uid AS rider_uid, r.name AS rider_name, o.uid AS order_uid,
                       CASE WHEN o.status = 'BILLED' THEN o.billed_total_amount END AS billed
                FROM restaurant_deliveries d
                JOIN restaurant_orders o ON o.id = d.restaurant_order_id
                JOIN restaurant_riders r ON r.id = d.rider_id
                WHERE d.company_id = ? AND d.branch_id = ?
                  AND d.status IN ('OUT', 'DELIVERED') AND o.status IN ('OPEN', 'BILLED')
                  AND EXISTS (SELECT 1 FROM restaurant_order_lines l
                               WHERE l.restaurant_order_id = o.id AND l.status <> 'VOIDED')
                ORDER BY r.name, r.id, o.id
                """,
                (rs, i) -> new Unpaid(rs.getString("rider_uid"), rs.getString("rider_name"),
                        rs.getString("order_uid"), rs.getBigDecimal("billed")),
                companyId, branchId);
        Map<String, RiderOwingDto> byRider = new LinkedHashMap<>();
        for (Unpaid u : unpaid) {
            BigDecimal amount = u.billed() != null ? u.billed()
                    : totalOrNull(u.orderUid(), currency);
            byRider.merge(u.riderUid(), new RiderOwingDto(u.riderUid(), u.riderName(), 1, amount,
                            amount == null ? 1 : 0),
                    (a, b) -> new RiderOwingDto(a.riderUid(), a.riderName(),
                            a.orders() + b.orders(),
                            a.amount() == null ? b.amount()
                                    : b.amount() == null ? a.amount() : a.amount().add(b.amount()),
                            a.unpriced() + b.unpriced()));
        }
        return List.copyOf(byRider.values());
    }

    @Override
    public RiderSettlementDto settle(String riderUid, SettleRiderRequest req) {
        var rider = rider(riderUid);
        if (!SETTLE_TENDERS.contains(req.tenderType())) {
            throw new IllegalArgumentException("A rider hands in cash, mobile money or card only.");
        }
        Set<String> uids = new LinkedHashSet<>();
        req.orderUids().forEach(u -> uids.add(u.trim()));
        // All the orders first, in one fixed order, so two settlements never wait on each other.
        Map<String, RestaurantOrder> locked = new LinkedHashMap<>();
        for (String uid : new TreeSet<>(uids)) {
            var order = orderRows.findByCompanyIdAndUidForUpdate(rider.getCompanyId(), uid)
                    .orElseThrow(() -> NotFoundException.of("RestaurantOrder", uid));
            var delivery = store.of(order);
            if (!rider.getId().equals(delivery.getRiderId())) {
                throw new IllegalArgumentException(order.getOrderNumber() + " is not with "
                        + rider.getName() + ". Refresh the list and try again.");
            }
            if (delivery.getStatus() != RestaurantDeliveryStatus.OUT
                    && delivery.getStatus() != RestaurantDeliveryStatus.DELIVERED) {
                throw new IllegalArgumentException(order.getOrderNumber()
                        + (delivery.getStatus() == RestaurantDeliveryStatus.RETURNED
                                ? " came back, so there is no money to hand in."
                                : " has not been sent out yet."));
            }
            locked.put(uid, order);
        }
        List<RestaurantPaymentDto> payments = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (String uid : uids) {
            var order = locked.get(uid);
            Long customerId = order.getCustomerId() != null ? order.getCustomerId() : req.customerId();
            // A paid order is only accepted when this same request paid it: pay() answers a repeat
            // from its own key and refuses anything else.
            BigDecimal due = order.getStatus().isLive() ? total(uid, customerId, req.currency()) : null;
            boolean mobile = req.tenderType() == TenderType.MOBILE_MONEY;
            boolean card = req.tenderType() == TenderType.CARD;
            var tenders = due == null ? null : List.of(new PosSaleRequest.PosTender(req.tenderType(),
                    due, req.reference(), req.cashBankAccountId(), null,
                    mobile ? req.reference() : null, card ? req.reference() : null));
            var paid = orders.pay(uid, req.idempotencyKey().trim() + ":" + uid,
                    new PayRestaurantOrderRequest(req.sessionUid(), customerId, req.currency(),
                            tenders, due, null, req.ageVerified(), null));
            payments.add(paid);
            total = total.add(paid.invoice().grossTotalAmount());
        }
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_RIDER_SETTLE, "restaurant_riders",
                rider.getId(), rider.getUid())
                .detail(Map.of("orders", String.valueOf(payments.size()),
                        "total", total.toPlainString(), "tenderType", req.tenderType().name(),
                        "sessionUid", req.sessionUid())));
        return new RiderSettlementDto(rider.getUid(), rider.getName(), total, req.currency(), payments);
    }

    /** {@link #total} for a list: null when the order cannot be priced, e.g. an item has no price. */
    private BigDecimal totalOrNull(String orderUid, String currency) {
        try {
            return total(orderUid, null, currency);
        } catch (IllegalArgumentException | IllegalStateException | NotFoundException ex) {
            return null;
        }
    }

    /** What the customer has to pay for the order now. */
    private BigDecimal total(String orderUid, Long customerId, String currency) {
        return orders.quote(orderUid, new QuoteRestaurantOrderRequest(customerId, currency, null, null))
                .grossTotal();
    }

    // -------------------------------------------------------------------------

    private RestaurantRider rider(String uid) {
        var r = riders.findByCompanyIdAndUid(scope.companyId(), uid)
                .orElseThrow(() -> NotFoundException.of("RestaurantRider", uid));
        scope.assertCanActOn(r.getCompanyId(), r.getBranchId());
        return r;
    }

    private void assertNameFree(Long companyId, Long branchId, String name, Long selfId) {
        boolean taken = riders.findByCompanyIdAndBranchIdOrderByNameAsc(companyId, branchId).stream()
                .anyMatch(o -> !o.getId().equals(selfId) && o.getName().equalsIgnoreCase(name));
        if (taken) {
            throw new ConflictException("This branch already has a rider called \"" + name + "\".");
        }
    }

    private static RestaurantRiderDto toDto(RestaurantRider r) {
        return new RestaurantRiderDto(r.getUid(), r.getName(), r.getPhone(), r.getStatus());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
