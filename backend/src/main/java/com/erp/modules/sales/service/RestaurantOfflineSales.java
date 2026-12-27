package com.erp.modules.sales.service;

import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.enums.PriceSource;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.sales.domain.dto.BillExtra;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.BilledLine;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.OfflineRestaurant;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.OfflineSale;
import com.erp.modules.sales.domain.dto.RestaurantTipRequest;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.PosTill;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.entity.RestaurantOrderLine;
import com.erp.modules.sales.domain.entity.RestaurantSettings;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.domain.enums.RestaurantVoidOutcome;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.RestaurantOrderLineRepository;
import com.erp.modules.sales.repository.RestaurantOrderRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.money.CurrencyMinorUnits;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The restaurant part of an offline sale (ADR-0085 D-5): the service charge line, the order it pays,
 * and its tips. All of it in the sale's own transaction, so sale, order and tips commit together.
 */
@Component
class RestaurantOfflineSales {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MAX_PERCENT = BigDecimal.valueOf(30);
    private static final Set<TenderType> TIP_TENDERS =
            EnumSet.of(TenderType.CASH, TenderType.MOBILE_MONEY, TenderType.CARD);

    /** What paying the order found: notes for the manager, and the order made for the rest. */
    record Completed(List<String> notes, String followOnOrderUid) {}

    private final RestaurantOfflineOrders offlineOrders;
    private final RestaurantOrderRepository orders;
    private final RestaurantOrderLineRepository lines;
    private final RestaurantCharges charges;
    private final ProductRepository products;
    private final SalesInvoiceService invoiceService;
    private final CurrencyMinorUnits minorUnits;
    private final SalesDepthNumberGenerator numberGen;
    private final RestaurantTipService tips;
    private final AuditService audit;

    RestaurantOfflineSales(RestaurantOfflineOrders offlineOrders, RestaurantOrderRepository orders,
                           RestaurantOrderLineRepository lines, RestaurantCharges charges,
                           ProductRepository products, SalesInvoiceService invoiceService,
                           CurrencyMinorUnits minorUnits, SalesDepthNumberGenerator numberGen,
                           RestaurantTipService tips, AuditService audit) {
        this.offlineOrders = offlineOrders;
        this.orders = orders;
        this.lines = lines;
        this.charges = charges;
        this.products = products;
        this.invoiceService = invoiceService;
        this.minorUnits = minorUnits;
        this.numberGen = numberGen;
        this.tips = tips;
        this.audit = audit;
    }

    /** Why this sale cannot pay its order, or null. Writes nothing. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String refusal(PosTill till, OfflineSale sale) {
        OfflineRestaurant r = sale.restaurant();
        BigDecimal percent = nz(r.serviceChargePercent());
        if (percent.compareTo(MAX_PERCENT) > 0) {
            return "The service charge is more than 30%.";
        }
        if (r.tips() != null
                && r.tips().stream().anyMatch(t -> !TIP_TENDERS.contains(t.tenderType()))) {
            return "A tip can be given in cash, by mobile money or by card.";
        }
        var found = offlineOrders.find(till, r.orderUid(), r.clientKey());
        if (found.base() == null) {
            return "The restaurant order this sale paid is not on the server.";
        }
        if (found.base().getStatus() == RestaurantOrderStatus.PAID
                || found.current().getStatus() == RestaurantOrderStatus.PAID) {
            return "This order was already paid on the server. Check whether the guest paid twice.";
        }
        if (nz(r.serviceChargeAmount()).signum() > 0) {
            RestaurantSettings s = charges.settingsOf(till.getCompanyId(), till.getBranchId());
            if (s == null || s.getServiceChargeProductId() == null) {
                return "No service charge item is set up for this branch, so the charge cannot be"
                        + " recorded.";
            }
        }
        return null;
    }

    /**
     * Adds the charge the guest paid to the draft, as the ordinary charge line.
     *
     * @param foodGross the food on the draft, VAT included
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void addCharge(String invoiceUid, PosTill till, OfflineSale sale, BigDecimal foodGross) {
        BigDecimal amount = nz(sale.restaurant().serviceChargeAmount());
        if (amount.signum() <= 0) {
            return;
        }
        // One minor unit of slack for the rounding of the till's own food total.
        BigDecimal limit = foodGross.multiply(MAX_PERCENT)
                .divide(HUNDRED, minorUnits.of(sale.currency()), RoundingMode.HALF_UP)
                .add(BigDecimal.ONE.movePointLeft(minorUnits.of(sale.currency())));
        if (amount.compareTo(limit) > 0) {
            throw new IllegalArgumentException("The service charge is more than 30% of the bill.");
        }
        RestaurantSettings s = charges.settingsOf(till.getCompanyId(), till.getBranchId());
        invoiceService.addBillExtraLine(invoiceUid, new BillExtra(PriceSource.SERVICE_CHARGE,
                s.getServiceChargeProductId(), amount));
    }

    /**
     * Marks the order paid by the posted invoice and books the tips. What the guest was not billed
     * for moves to a new open order on the same table.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Completed complete(PosTill till, OfflineSale sale, SalesInvoice invoice,
                              PosSession session, boolean intoClosedShift, Long actorId) {
        OfflineRestaurant r = sale.restaurant();
        Long companyId = till.getCompanyId();
        var found = offlineOrders.find(till, r.orderUid(), r.clientKey());
        List<String> notes = new ArrayList<>();

        RestaurantOrder order = found.current();
        boolean replaced = found.base().getStatus() == RestaurantOrderStatus.CANCELLED;
        if (!order.getStatus().isLive()) {
            order = followingOrder(found.base(), found.nextKey(), sale.soldAt());
        }
        if (replaced) {
            notes.add("Order " + found.base().getOrderNumber() + " was cancelled on the server; the"
                    + " payment is on new order " + order.getOrderNumber() + ".");
        }

        RestaurantSettings s = charges.settingsOf(companyId, till.getBranchId());
        BigDecimal now = RestaurantCharges.percentFor(order, s);
        BigDecimal used = nz(r.serviceChargePercent());
        if (now.compareTo(used) != 0) {
            notes.add("Service charge: the till used " + plain(used) + "%, the server has "
                    + plain(now) + "%.");
        }

        var all = lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId());
        Map<String, BigDecimal> billed = new LinkedHashMap<>();
        if (r.lines() != null) {
            for (BilledLine l : r.lines()) {
                billed.merge(l.uid(), l.quantity(), BigDecimal::add);
            }
        }
        if (!replaced) {
            voidedSinceBilled(companyId, billed, all, notes);
        }
        String followOnUid = billed.isEmpty() ? null
                : moveUnbilled(order, all, billed, sale.soldAt(), actorId);

        order.setCustomerId(sale.customerId());
        order.markPaid(invoice.getId(), invoice.getUid(), RestaurantOfflineOrders.past(sale.soldAt()));
        order.recordServiceCharge(nz(r.serviceChargeAmount()));
        order.setUpdatedAt(Instant.now());
        order.setUpdatedBy(actorId);
        orders.saveAndFlush(order);

        if (r.tips() != null && !r.tips().isEmpty()) {
            tips.recordWithOfflineSale(order, session, r.tips().stream()
                            .map(t -> new RestaurantTipRequest(t.tenderType(), t.amount(), null,
                                    t.reference()))
                            .toList(),
                    RestaurantOfflineOrders.past(sale.soldAt()), intoClosedShift);
        }
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_PAY, "restaurant_orders",
                order.getId(), order.getUid())
                .detail(Map.of("invoiceUid", invoice.getUid(),
                        "offlineNumber", sale.offlineNumber(),
                        "grossTotal", invoice.getGrossTotalAmount().toPlainString())));
        return new Completed(notes, followOnUid);
    }

    /** A billed item that is no longer on the order: the sale still posts as the guest paid it. */
    private void voidedSinceBilled(Long companyId, Map<String, BigDecimal> billed,
                                   List<RestaurantOrderLine> all, List<String> notes) {
        Map<String, RestaurantOrderLine> byUid = new HashMap<>();
        all.forEach(l -> byUid.put(l.getUid(), l));
        for (var e : billed.entrySet()) {
            RestaurantOrderLine line = byUid.get(e.getKey());
            BigDecimal live = line == null || line.isVoided() ? BigDecimal.ZERO : line.getQuantity();
            BigDecimal missing = e.getValue().subtract(live);
            if (missing.signum() <= 0) {
                continue;
            }
            if (line == null) {
                notes.add(plain(missing) + " billed item is no longer on the order.");
                continue;
            }
            String name = products.findByCompanyIdAndId(companyId, line.getProductId())
                    .map(Product::getName).orElse("An item");
            boolean made = all.stream().anyMatch(l -> l.isVoided()
                    && l.getProductId().equals(line.getProductId())
                    && l.getVoidOutcome() == RestaurantVoidOutcome.MADE);
            notes.add(name + ": " + plain(missing) + " billed but voided or moved on the server."
                    + (made ? " It was voided as made, so its stock left twice." : ""));
        }
    }

    /** Moves what was not billed to a new open order; returns its uid, or null when all was. */
    private String moveUnbilled(RestaurantOrder order, List<RestaurantOrderLine> all,
                                Map<String, BigDecimal> billed, Instant at, Long actorId) {
        Map<RestaurantOrderLine, BigDecimal> rest = new LinkedHashMap<>();
        all.stream()
                .filter(l -> !l.isVoided())
                // Items before their add-ons.
                .sorted(Comparator.comparing(RestaurantOrderLine::isChild))
                .forEach(l -> {
                    BigDecimal unbilled = l.getQuantity()
                            .subtract(billed.getOrDefault(l.getUid(), BigDecimal.ZERO));
                    if (unbilled.signum() > 0) {
                        rest.put(l, unbilled);
                    }
                });
        if (rest.isEmpty()) {
            return null;
        }
        RestaurantOrder next = followingOrder(order, null, at);
        // Old parent id to the id that parent has on the new order.
        Map<Long, Long> movedParents = new HashMap<>();
        int no = 0;
        for (var e : rest.entrySet()) {
            RestaurantOrderLine line = e.getKey();
            RestaurantOrderLine moved;
            if (e.getValue().compareTo(line.getQuantity()) >= 0) {
                line.moveTo(next, ++no, actorId, Instant.now());
                moved = line;
            } else {
                moved = line.splitOff(next, ++no, e.getValue(), actorId, Instant.now());
            }
            if (moved.isChild()) {
                moved.attachTo(movedParents.get(line.getParentLineId()));
            }
            moved = lines.saveAndFlush(moved);
            if (!line.isChild()) {
                movedParents.put(line.getId(), moved.getId());
            }
        }
        // An add-on left behind by an item that went whole stands on its own.
        all.stream()
                .filter(l -> l.isChild() && l.getRestaurantOrderId().equals(order.getId()))
                .filter(l -> all.stream().anyMatch(p -> p.getId().equals(l.getParentLineId())
                        && !p.getRestaurantOrderId().equals(order.getId())))
                .forEach(l -> l.attachTo(null));
        return next.getUid();
    }

    /** An open order at the same table as {@code like}, for the same waiter. */
    private RestaurantOrder followingOrder(RestaurantOrder like, String clientKey, Instant at) {
        var next = new RestaurantOrder(like.getCompanyId(), like.getBranchId(),
                numberGen.nextRestaurantOrder(like.getCompanyId()),
                like.getOrderType() == RestaurantOrderType.DELIVERY
                        ? RestaurantOrderType.TAKEAWAY : like.getOrderType(),
                like.getRestaurantTableId(), like.currentWaiter());
        next.setGuestCount(like.getGuestCount());
        next.setCustomerName(like.getCustomerName());
        next.setNotes(like.getNotes());
        if (clientKey != null) {
            next.recordOffline(clientKey, RestaurantOfflineOrders.past(at));
        }
        return orders.saveAndFlush(next);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }
}
