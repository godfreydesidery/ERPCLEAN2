package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.domain.dto.RestaurantDeliveryRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.entity.RestaurantDelivery;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.enums.RestaurantDeliveryStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.repository.RestaurantOrderLineRepository;
import com.erp.modules.sales.repository.RestaurantOrderRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Every change locks the ORDER row first, like the rest of the restaurant. */
@Service
@Transactional
public class RestaurantDeliveryServiceImpl implements RestaurantDeliveryService {

    private final RestaurantOrderRepository orderRows;
    private final RestaurantOrderLineRepository lines;
    private final RestaurantOrderService orders;
    private final RestaurantDeliveryStore store;
    private final RestaurantScope scope;
    private final CompanyCalendar calendar;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    private final RestaurantHeldPayments heldPayments;

    public RestaurantDeliveryServiceImpl(RestaurantOrderRepository orderRows,
                                         RestaurantOrderLineRepository lines,
                                         RestaurantOrderService orders,
                                         RestaurantDeliveryStore store, RestaurantScope scope,
                                         CompanyCalendar calendar, AuditService audit,
                                         JdbcTemplate jdbc,
                                         RestaurantHeldPayments heldPayments) {
        this.heldPayments = heldPayments;
        this.orderRows = orderRows;
        this.lines     = lines;
        this.orders    = orders;
        this.store     = store;
        this.scope     = scope;
        this.calendar  = calendar;
        this.audit     = audit;
        this.jdbc      = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RestaurantOrderDto> list(String branchUid, List<RestaurantDeliveryStatus> statuses,
                                         String riderUid, LocalDate from, LocalDate to) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(branchUid);
        boolean dated = from != null || to != null;
        LocalDate first = from != null ? from : to != null ? to : calendar.today(companyId);
        LocalDate last = to != null ? to : from != null ? from : first;
        if (last.isBefore(first)) {
            throw new IllegalArgumentException("The end date cannot be before the start date.");
        }
        StringBuilder sql = new StringBuilder("""
                SELECT o.id FROM restaurant_deliveries d
                JOIN restaurant_orders o ON o.id = d.restaurant_order_id
                LEFT JOIN restaurant_riders r ON r.id = d.rider_id
                WHERE d.company_id = ? AND d.branch_id = ?
                  AND ((o.opened_at >= ? AND o.opened_at < ?)
                """);
        List<Object> params = new ArrayList<>(List.of(companyId, branchId,
                Timestamp.from(calendar.startOfDay(companyId, first)),
                Timestamp.from(calendar.endOfDayExclusive(companyId, last))));
        sql.append(dated ? ")" : " OR o.status IN ('OPEN', 'BILLED'))");
        if (statuses != null && !statuses.isEmpty()) {
            sql.append(" AND d.status IN (")
                    .append(String.join(",", statuses.stream().map(s -> "?").toList())).append(")");
            statuses.forEach(s -> params.add(s.name()));
        }
        if (riderUid != null && !riderUid.isBlank()) {
            sql.append(" AND r.uid = ?");
            params.add(riderUid.trim());
        }
        return orders.listByIds(jdbc.queryForList(sql.toString(), Long.class, params.toArray()));
    }

    @Override
    public RestaurantOrderDto change(String orderUid, RestaurantDeliveryRequest req) {
        var order = lock(orderUid);
        if (order.getStatus() == RestaurantOrderStatus.PAID) {
            throw new IllegalStateException("This order has already been paid.");
        }
        RestaurantDelivery d = store.of(order);
        String phone = req.phone() == null ? d.getPhone() : req.phone().trim();
        String address = req.address() == null ? d.getAddress() : req.address().trim();
        if (phone.isEmpty()) {
            throw new IllegalArgumentException("Enter the customer's phone number for a delivery.");
        }
        if (address.isEmpty()) {
            throw new IllegalArgumentException("Enter the delivery address.");
        }
        Long riderId = d.getRiderId();
        if (req.riderUid() != null) {
            riderId = req.riderUid().isBlank() ? null
                    : store.activeRider(order, req.riderUid()).getId();
        }
        BigDecimal feeBefore = d.getFeeAmount();
        BigDecimal fee = req.feeAmount() == null ? feeBefore
                : store.feeFor(order, req.feeAmount());
        if (fee.compareTo(feeBefore) != 0 && !heldPayments.heldAmong(List.of(order)).isEmpty()) {
            throw PosSaleFlowException.rejected(RestaurantHeldPayments.WAITING, "PAYMENT_HELD");
        }
        Instant now = Instant.now();
        d.change(phone, address, fee, riderId, scope.actorId(), now);
        if (fee.compareTo(feeBefore) != 0) {
            // The printed bill no longer shows the right total.
            order.reopenAfterChange();
            order.setUpdatedAt(now);
            order.setUpdatedBy(scope.actorId());
        }
        audit(AuditActions.RESTAURANT_DELIVERY_UPDATE, order, d,
                Map.of("fee", fee.toPlainString(), "feeBefore", feeBefore.toPlainString()));
        return orders.get(orderUid);
    }

    @Override
    public RestaurantOrderDto sendOut(String orderUid, String riderUid) {
        var order = lock(orderUid);
        RestaurantDelivery d = store.of(order);
        if (lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId()).stream()
                .allMatch(l -> l.isVoided())) {
            throw new IllegalArgumentException("Add at least one item before sending the order out.");
        }
        Long riderId = riderUid == null || riderUid.isBlank() ? d.getRiderId()
                : store.activeRider(order, riderUid).getId();
        d.sendOut(riderId, scope.actorId(), Instant.now());
        audit(AuditActions.RESTAURANT_DELIVERY_OUT, order, d, Map.of());
        return orders.get(orderUid);
    }

    @Override
    public RestaurantOrderDto delivered(String orderUid) {
        var order = lock(orderUid);
        RestaurantDelivery d = store.of(order);
        d.markDelivered(scope.actorId(), Instant.now());
        audit(AuditActions.RESTAURANT_DELIVERY_DELIVERED, order, d, Map.of());
        return orders.get(orderUid);
    }

    @Override
    public RestaurantOrderDto returned(String orderUid, String reason) {
        var order = lock(orderUid);
        RestaurantDelivery d = store.of(order);
        d.markReturned(reason.trim(), scope.actorId(), Instant.now());
        audit(AuditActions.RESTAURANT_DELIVERY_RETURNED, order, d, Map.of("reason", reason.trim()));
        return orders.get(orderUid);
    }

    /** A paid order may still be on its way: only a cancelled one is refused here. */
    private RestaurantOrder lock(String uid) {
        var order = orderRows.findByCompanyIdAndUidForUpdate(scope.companyId(), uid)
                .orElseThrow(() -> NotFoundException.of("RestaurantOrder", uid));
        scope.assertCanActOn(order.getCompanyId(), order.getBranchId());
        if (order.getStatus() == RestaurantOrderStatus.CANCELLED) {
            throw new IllegalStateException("This order was cancelled.");
        }
        return order;
    }

    private void audit(String action, RestaurantOrder order, RestaurantDelivery d,
                       Map<String, Object> more) {
        Map<String, Object> detail = new LinkedHashMap<>(more);
        detail.put("orderNumber", order.getOrderNumber());
        detail.put("riderId", d.getRiderId() == null ? "" : String.valueOf(d.getRiderId()));
        audit.record(AuditEvent.of(action, "restaurant_deliveries", d.getId(), d.getUid())
                .detail(detail));
    }
}
