package com.erp.modules.sales.service;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.service.StepUpAuthService;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.OfflineOrderLine;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.OfflineRestaurantOrder;
import com.erp.modules.sales.domain.dto.OfflineSyncResultDto.RestaurantOrderResult;
import com.erp.modules.sales.domain.entity.PosTill;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.entity.RestaurantOrderLine;
import com.erp.modules.sales.domain.entity.RestaurantTable;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.repository.PrepStationCategoryRepository;
import com.erp.modules.sales.repository.PrepStationRepository;
import com.erp.modules.sales.repository.RestaurantOrderLineRepository;
import com.erp.modules.sales.repository.RestaurantOrderRepository;
import com.erp.modules.sales.repository.RestaurantTableRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves the restaurant orders a main till took without internet (ADR-0085 D-4). The till only adds:
 * a line the server already has is skipped, nothing is overwritten, and what phones or the web added
 * meanwhile stays. One transaction per order.
 *
 * <p>Nothing here asks whether an item is sold out or still on the menu: the food was served.
 */
@Component
class RestaurantOfflineOrders {

    /**
     * The order a till means. {@code base} is the one it names; {@code current} is where its items
     * go now — a later one when the base was cancelled or paid; {@code nextKey} names the next.
     */
    record Found(RestaurantOrder base, RestaurantOrder current, String nextKey) {}

    private static final int MAX_KEY = 64;

    private final RestaurantOrderRepository orders;
    private final RestaurantOrderLineRepository lines;
    private final RestaurantTableRepository tables;
    private final PrepStationRepository stations;
    private final PrepStationCategoryRepository routes;
    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final ProductBulkPackRepository bulkPacks;
    private final SalesDepthNumberGenerator numberGen;
    private final RestaurantCharges charges;
    private final AppUserRepository users;
    private final StepUpAuthService stepUp;
    private final AuditService audit;

    RestaurantOfflineOrders(RestaurantOrderRepository orders, RestaurantOrderLineRepository lines,
                            RestaurantTableRepository tables, PrepStationRepository stations,
                            PrepStationCategoryRepository routes, ProductRepository products,
                            UnitOfMeasureRepository units, ProductBulkPackRepository bulkPacks,
                            SalesDepthNumberGenerator numberGen, RestaurantCharges charges,
                            AppUserRepository users, StepUpAuthService stepUp, AuditService audit) {
        this.orders = orders;
        this.lines = lines;
        this.tables = tables;
        this.stations = stations;
        this.routes = routes;
        this.products = products;
        this.units = units;
        this.bulkPacks = bulkPacks;
        this.numberGen = numberGen;
        this.charges = charges;
        this.users = users;
        this.stepUp = stepUp;
        this.audit = audit;
    }

    /** The till's key without the "~n" of a later order made for the same key. */
    static String baseKey(String key) {
        return key.replaceFirst("~\\d+$", "");
    }

    private static String laterKey(String key, int n) {
        String suffix = "~" + n;
        return (key.length() + suffix.length() > MAX_KEY
                ? key.substring(0, MAX_KEY - suffix.length()) : key) + suffix;
    }

    /**
     * @param paidInThisBatch a sale of the same batch pays this order
     * @param actorId         the user sending the batch
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RestaurantOrderResult save(PosTill till, OfflineRestaurantOrder req,
                                      boolean paidInThisBatch, Long actorId) {
        if (!till.isOfflineAllowed()) {
            throw new IllegalArgumentException("This till is not allowed to work without internet.");
        }
        Long companyId = till.getCompanyId();
        Found found = find(till, req.orderUid(), req.clientKey());
        if (found.base() == null && req.orderUid() != null && !req.orderUid().isBlank()) {
            throw new IllegalArgumentException("That order was not found on the server.");
        }
        List<OfflineOrderLine> wanted = req.lines() == null ? List.of() : req.lines();
        List<OfflineOrderLine> added = unknown(till, found.current(), wanted);

        RestaurantOrder base = found.base();
        RestaurantOrder target = found.current();
        String followOnUid = null;
        boolean opened = false;
        Long waiter = null;

        if (base == null) {
            waiter = verified(companyId, req.waiterUid(), actorId);
            base = target = newOrder(till, req, req.clientKey(), waiter);
            opened = true;
        } else if (!target.getStatus().isLive()) {
            // Paid on the server and paid again by this batch: the sale is held, nothing is added.
            boolean paidTwice = target.getStatus() == RestaurantOrderStatus.PAID && paidInThisBatch;
            if (!added.isEmpty() && !paidTwice) {
                waiter = verified(companyId, req.waiterUid(), actorId);
                target = newOrder(till, req, found.nextKey(), waiter, base);
                followOnUid = target.getUid();
                opened = true;
            } else {
                added = List.of();
            }
        }

        if (!added.isEmpty()) {
            add(till, target, added, actorId);
            target.reopenAfterChange();
        }
        if (opened || !added.isEmpty()) {
            target.setUpdatedAt(Instant.now());
            target.setUpdatedBy(actorId);
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("orderNumber", target.getOrderNumber());
            detail.put("offlineNumber", req.offlineNumber() == null ? "" : req.offlineNumber());
            detail.put("tillUid", till.getUid());
            detail.put("items", String.valueOf(added.size()));
            detail.put("waiterUnconfirmed", String.valueOf(Boolean.TRUE.equals(req.waiterUnconfirmed())));
            detail.put("waiterUid", req.waiterUid() == null ? "" : req.waiterUid());
            audit.record(AuditEvent.of(opened ? AuditActions.RESTAURANT_ORDER_OPEN
                            : AuditActions.RESTAURANT_ORDER_UPDATE,
                    "restaurant_orders", target.getId(), target.getUid()).detail(detail));
        }
        if (!paidInThisBatch) {
            markBilled(target, req);
        }
        return new RestaurantOrderResult(req.clientKey(), base.getUid(), base.getOrderNumber(),
                "SAVED", followOnUid, null);
    }

    /** Finds, and locks, the order a till means. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Found find(PosTill till, String orderUid, String clientKey) {
        Long companyId = till.getCompanyId();
        RestaurantOrder base = (orderUid != null && !orderUid.isBlank()
                ? orders.findByCompanyIdAndUidForUpdate(companyId, orderUid)
                : byKey(companyId, clientKey))
                .orElse(null);
        if (base != null && !base.getBranchId().equals(till.getBranchId())) {
            throw new IllegalArgumentException("That order belongs to another branch.");
        }
        RestaurantOrder current = base;
        int n = 2;
        for (var next = byKey(companyId, laterKey(clientKey, n)); base != null && next.isPresent();
                next = byKey(companyId, laterKey(clientKey, ++n))) {
            if (!current.getStatus().isLive()
                    && next.get().getBranchId().equals(till.getBranchId())) {
                current = next.get();
            }
        }
        return new Found(base, current, laterKey(clientKey, n));
    }

    private java.util.Optional<RestaurantOrder> byKey(Long companyId, String key) {
        return orders.findByCompanyIdAndOfflineClientKey(companyId, key)
                .flatMap(o -> orders.findByCompanyIdAndUidForUpdate(companyId, o.getUid()));
    }

    /**
     * The lines the server does not have yet. One it has elsewhere is skipped when it is plainly the
     * same line (moved by a split, a merge or a payment), and refused when it is another item.
     */
    private List<OfflineOrderLine> unknown(PosTill till, RestaurantOrder current,
                                           List<OfflineOrderLine> wanted) {
        if (wanted.isEmpty()) {
            return List.of();
        }
        Set<String> uids = new HashSet<>();
        for (var l : wanted) {
            if (!uids.add(l.uid())) {
                throw new IllegalArgumentException("The same item is listed twice on this order.");
            }
        }
        Map<String, RestaurantOrderLine> known = lines
                .findByCompanyIdAndUidIn(till.getCompanyId(), uids).stream()
                .collect(Collectors.toMap(RestaurantOrderLine::getUid, Function.identity()));
        List<OfflineOrderLine> added = new ArrayList<>();
        for (var l : wanted) {
            RestaurantOrderLine has = known.get(l.uid());
            if (has == null) {
                added.add(l);
                continue;
            }
            boolean here = current != null && has.getRestaurantOrderId().equals(current.getId());
            if (!here && (!has.getBranchId().equals(till.getBranchId())
                    || !has.getProductId().equals(l.productId()))) {
                throw new IllegalArgumentException(
                        "An item of this order is already on another order.");
            }
        }
        return added;
    }

    private RestaurantOrder newOrder(PosTill till, OfflineRestaurantOrder req, String key,
                                     Long waiter) {
        return newOrder(till, req, key, waiter, null);
    }

    /** A new offline order; after a cancelled or paid {@code like}, at the same table. */
    private RestaurantOrder newOrder(PosTill till, OfflineRestaurantOrder req, String key,
                                     Long waiter, RestaurantOrder like) {
        Long companyId = till.getCompanyId();
        RestaurantOrderType type = like != null ? like.getOrderType()
                : req.orderType() != null ? req.orderType() : RestaurantOrderType.DINE_IN;
        if (type == RestaurantOrderType.DELIVERY) {
            if (like == null) {
                throw new IllegalArgumentException("A delivery cannot be taken without internet.");
            }
            type = RestaurantOrderType.TAKEAWAY;
        }
        Long tableId = like != null ? like.getRestaurantTableId() : null;
        if (like == null && type == RestaurantOrderType.DINE_IN) {
            // A table switched off meanwhile still takes it: the guests sat there.
            tableId = (req.tableUid() == null ? java.util.Optional.<RestaurantTable>empty()
                    : tables.findByCompanyIdAndUid(companyId, req.tableUid()))
                    .filter(t -> t.getBranchId().equals(till.getBranchId()))
                    .map(RestaurantTable::getId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "The table of this order was not found."));
        }
        var order = new RestaurantOrder(companyId, till.getBranchId(),
                numberGen.nextRestaurantOrder(companyId), type, tableId, waiter);
        order.setGuestCount(req.guestCount());
        order.setNotes(blankToNull(req.notes()));
        order.setCustomerName(blankToNull(req.customerName()));
        order.recordOffline(key, past(req.openedAt()));
        return orders.saveAndFlush(order);
    }

    private void add(PosTill till, RestaurantOrder order, List<OfflineOrderLine> added,
                     Long actorId) {
        Long companyId = till.getCompanyId();
        var existing = lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId());
        Map<String, RestaurantOrderLine> byUid = new HashMap<>();
        existing.forEach(l -> byUid.put(l.getUid(), l));
        int lineNo = lines.findMaxLineNo(order.getId());
        var router = RestaurantStationRouter.load(stations, routes, companyId, till.getBranchId());
        Map<String, Short> rounds = rounds(added, lines.findMaxFireRound(order.getId()));
        Map<String, Long> senders = new HashMap<>();

        // Items first, so an add-on can follow its item.
        var ordered = new ArrayList<>(added);
        ordered.sort(java.util.Comparator.comparing((OfflineOrderLine l) -> l.parentUid() != null));
        for (var l : ordered) {
            Product product = products.findByCompanyIdAndId(companyId, l.productId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "An item on this order no longer exists."));
            var unit = units.findByCompanyIdAndId(companyId, l.unitId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "A unit on this order no longer exists."));
            boolean baseUnit = product.getBaseUnit() != null
                    && unit.getId().equals(product.getBaseUnit().getId());
            if (!baseUnit
                    && bulkPacks.findByProductIdAndUnitId(product.getId(), unit.getId()).isEmpty()) {
                throw new IllegalArgumentException(
                        product.getName() + " is not sold in " + unit.getName() + ".");
            }
            if (SoldSerialService.isTracked(product)) {
                throw new IllegalArgumentException(product.getName()
                        + " is tracked by IMEI / serial number and cannot be on a restaurant order.");
            }
            charges.refuseOrderingByHand(order, product);

            var line = new RestaurantOrderLine(order, ++lineNo, product.getId(), unit.getId(),
                    l.quantity(), blankToNull(l.note()), actorId);
            Instant sentAt = l.sentAt() == null ? null : past(l.sentAt());
            line.recordOffline(l.uid(), sentAt != null ? sentAt : past(l.addedAt()));
            line.plan(l.course() == null ? 1 : l.course(),
                    sentAt == null && Boolean.TRUE.equals(l.held()), actorId, Instant.now());
            RestaurantOrderLine parent = null;
            if (l.parentUid() != null) {
                parent = byUid.get(l.parentUid());
                if (parent == null) {
                    throw new IllegalArgumentException("The item of an add-on is missing.");
                }
                line.attachTo(parent.getId());
            }
            if (sentAt != null) {
                Long station = parent != null && parent.getPrepStationId() != null
                        ? parent.getPrepStationId()
                        : router.stationFor(parent == null ? product.getCategory() : null);
                Long sender = senders.computeIfAbsent(
                        l.sentByUid() == null ? "" : l.sentByUid(),
                        uid -> verified(companyId, uid, actorId));
                line.markSent(rounds.get(roundKey(l)), station, sender, sentAt);
            }
            byUid.put(l.uid(), lines.saveAndFlush(line));
        }
    }

    private static String roundKey(OfflineOrderLine l) {
        return l.round() != null ? "r" + l.round() : "t" + l.sentAt();
    }

    /** The till's rounds, numbered after those the order already has, in the order sent. */
    private static Map<String, Short> rounds(List<OfflineOrderLine> added, int lastRound) {
        Map<String, Short> out = new HashMap<>();
        int next = lastRound;
        for (var l : added.stream().filter(x -> x.sentAt() != null)
                .sorted(java.util.Comparator.comparing(OfflineOrderLine::sentAt)).toList()) {
            if (!out.containsKey(roundKey(l))) {
                out.put(roundKey(l), (short) ++next);
            }
        }
        return out;
    }

    /**
     * Keeps a bill printed without internet as printed, unless something reached the order after it.
     * Payment later compares the total again, so a bill that no longer matches is refused there.
     */
    private void markBilled(RestaurantOrder order, OfflineRestaurantOrder req) {
        if (req.billedAt() == null || req.billedTotal() == null
                || order.getStatus() != RestaurantOrderStatus.OPEN) {
            return;
        }
        Instant billedAt = past(req.billedAt());
        var live = lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId()).stream()
                .filter(l -> !l.isVoided()).toList();
        if (!live.isEmpty() && live.stream().noneMatch(l -> l.getCreatedAt().isAfter(billedAt))) {
            order.markBilled(req.billedTotal().max(BigDecimal.ZERO), billedAt);
        }
    }

    /**
     * The named waiter or sender, when they are a real user who may take orders; else the user
     * sending the batch. The till could not check them without internet, so it is not refused.
     */
    private Long verified(Long companyId, String uid, Long actorId) {
        if (uid == null || uid.isBlank()) {
            return actorId;
        }
        AppUser user = users.findByUid(uid.trim()).orElse(null);
        if (user == null) {
            return actorId;
        }
        if (user.getId().equals(actorId)) {
            return actorId;
        }
        return stepUp.verifyAuthoriserUid(uid.trim(), "RESTAURANT.ORDER.MANAGE", companyId)
                .authorised() ? user.getId() : actorId;
    }

    /** A till clock running fast never puts anything in the future. Database precision. */
    static Instant past(Instant at) {
        Instant now = Instant.now();
        return (at == null || at.isAfter(now) ? now : at).truncatedTo(ChronoUnit.MICROS);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
