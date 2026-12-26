package com.erp.modules.sales.service;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.service.StepUpAuthService;
import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.UnitOfMeasure;
import com.erp.modules.products.domain.enums.PriceSource;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.modules.products.service.BranchMenuService;
import com.erp.modules.sales.domain.dto.AddRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.dto.BillExtra;
import com.erp.modules.sales.domain.dto.BillRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CancelRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.FireRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.MergeRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.QuoteRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.RestaurantDeliveryDto;
import com.erp.modules.sales.domain.dto.RestaurantPaidOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantQuoteDto;
import com.erp.modules.sales.domain.dto.TransferRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.RestaurantSplitResultDto;
import com.erp.modules.sales.domain.dto.SplitRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.StationSlipsDto;
import com.erp.modules.sales.domain.dto.PayRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PrepSlipDto;
import com.erp.modules.sales.domain.dto.RestaurantBillDto;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantOrderLineDto;
import com.erp.modules.sales.domain.dto.RestaurantPaymentDto;
import com.erp.modules.sales.domain.dto.RestaurantSendResultDto;
import com.erp.modules.sales.domain.dto.RestaurantVoidResultDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SalesInvoicePaymentDto;
import com.erp.modules.sales.domain.dto.ServiceChargeChangeRequest;
import com.erp.modules.sales.domain.dto.UpdateRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.dto.UpdateRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.VoidRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.entity.ModifierGroup;
import com.erp.modules.sales.domain.entity.ModifierOption;
import com.erp.modules.sales.domain.entity.PrepStation;
import com.erp.modules.sales.domain.entity.PrepStationCategory;
import com.erp.modules.sales.domain.entity.ProductModifierGroup;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.entity.RestaurantOrderLine;
import com.erp.modules.sales.domain.entity.RestaurantSettings;
import com.erp.modules.sales.domain.entity.RestaurantTable;
import com.erp.modules.sales.domain.enums.PosSaleLookupVerdict;
import com.erp.modules.sales.domain.enums.PrepSlipKind;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.repository.ModifierGroupRepository;
import com.erp.modules.sales.repository.ModifierOptionRepository;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.PrepStationCategoryRepository;
import com.erp.modules.sales.repository.PrepStationRepository;
import com.erp.modules.sales.repository.ProductModifierGroupRepository;
import com.erp.modules.sales.repository.RestaurantOrderLineRepository;
import com.erp.modules.sales.repository.RestaurantOrderRepository;
import com.erp.modules.sales.repository.RestaurantReservationRepository;
import com.erp.modules.sales.repository.RestaurantTableRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RestaurantOrderServiceImpl implements RestaurantOrderService {

    /** The authority a void (or a cancel with sent items) needs — held, or proven by step-up. */
    static final String VOID_PERMISSION = "RESTAURANT.ORDER.VOID";

    private static final List<RestaurantOrderStatus> LIVE =
            List.of(RestaurantOrderStatus.OPEN, RestaurantOrderStatus.BILLED);

    /** Stands in for a user IAM can no longer name — never an id on a slip. */
    private static final String UNNAMED = "Staff";

    private final RestaurantOrderRepository orders;
    private final RestaurantOrderLineRepository lines;
    private final RestaurantTableRepository tables;
    private final PrepStationRepository stations;
    private final PrepStationCategoryRepository routes;
    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final ProductBulkPackRepository bulkPacks;
    private final CustomerRepository customers;
    private final PosSessionRepository sessions;
    private final PosSaleService posSales;
    private final SalesInvoiceService invoices;
    private final RestaurantBillCalculator calculator;
    private final SalesDepthNumberGenerator numberGen;
    private final RestaurantScope scope;
    private final PermissionResolver permissionResolver;
    private final StepUpAuthService stepUpAuth;
    private final AppUserRepository users;
    private final UserLookupService userLookup;
    private final AuditService audit;
    private final ModifierGroupRepository modifierGroups;
    private final ModifierOptionRepository modifierOptions;
    private final ProductModifierGroupRepository productModifierGroups;
    private final CompanyCalendar calendar;
    private final BranchMenuService branchMenu;
    private final RestaurantCharges charges;
    private final RestaurantDeliveryStore deliveries;
    private final RestaurantReservationRepository reservations;

    public RestaurantOrderServiceImpl(RestaurantOrderRepository orders,
                                      RestaurantOrderLineRepository lines,
                                      RestaurantTableRepository tables,
                                      PrepStationRepository stations,
                                      PrepStationCategoryRepository routes,
                                      ProductRepository products,
                                      UnitOfMeasureRepository units,
                                      ProductBulkPackRepository bulkPacks,
                                      CustomerRepository customers,
                                      PosSessionRepository sessions,
                                      PosSaleService posSales,
                                      SalesInvoiceService invoices,
                                      RestaurantBillCalculator calculator,
                                      SalesDepthNumberGenerator numberGen,
                                      RestaurantScope scope,
                                      PermissionResolver permissionResolver,
                                      StepUpAuthService stepUpAuth,
                                      AppUserRepository users,
                                      UserLookupService userLookup,
                                      AuditService audit,
                                      ModifierGroupRepository modifierGroups,
                                      ModifierOptionRepository modifierOptions,
                                      ProductModifierGroupRepository productModifierGroups,
                                      CompanyCalendar calendar,
                                      BranchMenuService branchMenu,
                                      RestaurantCharges charges,
                                      RestaurantDeliveryStore deliveries,
                                      RestaurantReservationRepository reservations) {
        this.orders             = orders;
        this.lines              = lines;
        this.tables             = tables;
        this.stations           = stations;
        this.routes             = routes;
        this.products           = products;
        this.units              = units;
        this.bulkPacks          = bulkPacks;
        this.customers          = customers;
        this.sessions           = sessions;
        this.posSales           = posSales;
        this.invoices           = invoices;
        this.calculator         = calculator;
        this.numberGen          = numberGen;
        this.scope              = scope;
        this.permissionResolver = permissionResolver;
        this.stepUpAuth         = stepUpAuth;
        this.users              = users;
        this.userLookup         = userLookup;
        this.audit              = audit;
        this.modifierGroups     = modifierGroups;
        this.modifierOptions    = modifierOptions;
        this.productModifierGroups = productModifierGroups;
        this.calendar = calendar;
        this.branchMenu = branchMenu;
        this.charges = charges;
        this.deliveries = deliveries;
        this.reservations = reservations;
    }

    /** Items sold out today (ADR-0085 A-1); a setter so hand-built services keep compiling. */
    private SoldOutService soldOut;

    @org.springframework.beans.factory.annotation.Autowired
    void setSoldOut(SoldOutService soldOut) {
        this.soldOut = soldOut;
    }

    /** Waiters' tips (ADR-0085 A-5); a setter so hand-built services keep compiling. */
    private RestaurantTipService tips;

    @org.springframework.beans.factory.annotation.Autowired
    void setTips(RestaurantTipService tips) {
        this.tips = tips;
    }

    /** Deposits held for the bookings seated on an order (ADR-0085 C-2). */
    private RestaurantDepositLedger deposits;

    @org.springframework.beans.factory.annotation.Autowired
    void setDeposits(RestaurantDepositLedger deposits) {
        this.deposits = deposits;
    }

    /** Payments taken without internet and still held (ADR-0085 D-7); setter as above. */
    private RestaurantHeldPayments heldPayments;

    @org.springframework.beans.factory.annotation.Autowired
    void setHeldPayments(RestaurantHeldPayments heldPayments) {
        this.heldPayments = heldPayments;
    }

    private Set<Long> paymentHeld(List<RestaurantOrder> list) {
        return heldPayments == null ? Set.of() : heldPayments.heldAmong(list);
    }

    private void refuseWhilePaymentHeld(RestaurantOrder order) {
        if (!paymentHeld(List.of(order)).isEmpty()) {
            throw PosSaleFlowException.rejected(RestaurantHeldPayments.WAITING, "PAYMENT_HELD");
        }
    }

    // -------------------------------------------------------------------------
    // Reads
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<RestaurantOrderDto> list(String branchUid, List<RestaurantOrderStatus> statuses,
                                         String tableUid) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(branchUid);
        Collection<RestaurantOrderStatus> wanted =
                statuses == null || statuses.isEmpty() ? LIVE : statuses;
        List<RestaurantOrder> found;
        if (tableUid == null || tableUid.isBlank()) {
            found = orders.findByCompanyIdAndBranchIdAndStatusInOrderByOpenedAtAsc(
                    companyId, branchId, wanted);
        } else {
            RestaurantTable table = requireTable(companyId, branchId, tableUid, false);
            found = orders.findByCompanyIdAndBranchIdAndRestaurantTableIdAndStatusInOrderByOpenedAtAsc(
                    companyId, branchId, table.getId(), wanted);
        }
        return toDtos(found);
    }

    @Override
    @Transactional(readOnly = true)
    public RestaurantOrderDto get(String uid) {
        var order = orders.findByCompanyIdAndUid(scope.companyId(), uid)
                .orElseThrow(() -> NotFoundException.of("RestaurantOrder", uid));
        scope.assertCanActOn(order.getCompanyId(), order.getBranchId());
        return toDto(order);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RestaurantOrderDto> listByIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        var found = orders.findByCompanyIdAndIdIn(scope.companyId(), ids).stream()
                .sorted(Comparator.comparing(RestaurantOrder::getOpenedAt)
                        .thenComparing(RestaurantOrder::getId))
                .toList();
        found.stream().map(RestaurantOrder::getBranchId).distinct()
                .forEach(b -> scope.assertCanActOn(scope.companyId(), b));
        return toDtos(found);
    }

    // -------------------------------------------------------------------------
    // Order header
    // -------------------------------------------------------------------------

    @Override
    public RestaurantOrderDto open(CreateRestaurantOrderRequest req) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(null);
        RestaurantOrderType type = req.orderType() != null ? req.orderType() : RestaurantOrderType.DINE_IN;
        Long tableId = null;
        if (type == RestaurantOrderType.DINE_IN) {
            if (req.tableUid() == null || req.tableUid().isBlank()) {
                throw new IllegalArgumentException("Choose a table for a dine-in order.");
            }
            tableId = requireTable(companyId, branchId, req.tableUid(), true).getId();
        }
        if (type == RestaurantOrderType.DELIVERY) {
            RestaurantDeliveryStore.assertComplete(req.customerName(), req.delivery());
        } else if (req.delivery() != null) {
            throw new IllegalArgumentException("Only a delivery order takes delivery details.");
        }
        var order = new RestaurantOrder(companyId, branchId, numberGen.nextRestaurantOrder(companyId),
                type, tableId, servedBy(companyId, req.waiterUid()));
        order.setGuestCount(req.guestCount());
        order.setNotes(blankToNull(req.notes()));
        order.setCustomerName(blankToNull(req.customerName()));
        order = orders.save(order);
        if (type == RestaurantOrderType.DELIVERY) {
            deliveries.attach(order, req.delivery(), scope.actorId());
        }
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_OPEN, "restaurant_orders",
                order.getId(), order.getUid())
                .detail(Map.of("orderNumber", order.getOrderNumber(), "type", type.name())));
        return toDto(order);
    }

    @Override
    public RestaurantOrderDto update(String uid, UpdateRestaurantOrderRequest req) {
        var order = lockLive(uid);
        Map<String, Object> detail = new LinkedHashMap<>();
        if (req.tableUid() != null && !req.tableUid().isBlank()) {
            var table = requireTable(order.getCompanyId(), order.getBranchId(), req.tableUid(), true);
            if (!table.getId().equals(order.getRestaurantTableId())) {
                order.moveToTable(table.getId());
                detail.put("movedToTable", table.getName());
            }
        }
        if (req.guestCount() != null) {
            order.setGuestCount(req.guestCount());
        }
        if (req.notes() != null) {
            order.setNotes(blankToNull(req.notes()));
        }
        if (req.customerName() != null) {
            if (order.getOrderType() == RestaurantOrderType.DELIVERY && req.customerName().isBlank()) {
                throw new IllegalArgumentException("Enter the customer's name for a delivery.");
            }
            order.setCustomerName(blankToNull(req.customerName()));
            detail.put("customerName", req.customerName().strip());
        }
        touch(order);
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_UPDATE, "restaurant_orders",
                order.getId(), order.getUid()).detail(detail));
        return toDto(order);
    }

    // -------------------------------------------------------------------------
    // Items
    // -------------------------------------------------------------------------

    /** The choices made on an item (ADR-0066 D-4): priced add-ons, and instructions for the note. */
    private record Choice(List<ModifierOption> priced, List<String> instructions) {
        boolean isEmpty() {
            return priced.isEmpty() && instructions.isEmpty();
        }
    }

    /** A ULID. */
    private static final Pattern TILL_UID =
            Pattern.compile("(?i)[0-7][0-9A-HJKMNP-TV-Z]{25}");

    @Override
    public RestaurantOrderDto addLine(String uid, AddRestaurantOrderLineRequest req) {
        String lineUid = tillLineUid(req.uid());
        if (lineUid != null) {
            // Asked again after a lost answer: nothing to do, whatever has happened to the line
            // or the order since.
            var known = lock(uid);
            if (isOnOrder(known, lineUid)) {
                return toDto(known);
            }
        }
        var order = lockLive(uid);
        refuseWhilePaymentHeld(order);
        Product product = requireSellable(order.getCompanyId(), req.productId());
        // ADR-0073 D-3: only what this branch sells. Add-ons below are not checked — they come with
        // the item's choices.
        branchMenu.assertSoldAt(product.getId(), order.getBranchId(), product.getName());
        charges.refuseOrderingByHand(order, product);
        UnitOfMeasure unit = units.findByCompanyIdAndId(order.getCompanyId(), req.unitId())
                .orElseThrow(() -> new NotFoundException("This unit was not found."));
        boolean baseUnit = product.getBaseUnit() != null
                && unit.getId().equals(product.getBaseUnit().getId());
        if (!baseUnit && bulkPacks.findByProductIdAndUnitId(product.getId(), unit.getId()).isEmpty()) {
            throw new IllegalArgumentException(
                    product.getName() + " is not sold in " + unit.getName() + ".");
        }
        BigDecimal qty = req.quantity() != null ? req.quantity() : BigDecimal.ONE;
        short course = req.course() != null ? req.course() : 1;
        boolean held = Boolean.TRUE.equals(req.held());
        Choice choice = resolveChoice(order.getCompanyId(), product, req.modifierOptionUids());
        List<NewAddOn> addOns = newAddOns(order, lineUid, choice.priced(), req.addOnUids());
        // An add-on the kitchen has run out of is refused too, unlike the branch menu above.
        List<SoldOutService.Wanted> wanted = new ArrayList<>();
        wanted.add(new SoldOutService.Wanted(product.getId(), unit.getId(), qty));
        addOns.forEach(a -> wanted.add(
                new SoldOutService.Wanted(a.option().getProductId(), null, qty)));
        String note = composeNote(choice.instructions(), blankToNull(req.note()));
        Long actor = scope.actorId();
        Instant now = Instant.now();
        var all = lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId());

        // Tapping the same plain item again adds to its unsent line. Anything that makes it
        // different — a note, a choice, another course, a hold — makes a line of its own ("one tea,
        // no sugar" is not "one tea").
        Set<Long> parents = all.stream().map(RestaurantOrderLine::getParentLineId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        var existing = lineUid != null || note != null || !choice.isEmpty() ? null : all.stream()
                .filter(l -> l.isPending() && l.getNote() == null && !l.isChild()
                        && !parents.contains(l.getId())
                        && l.getCourse() == course && l.isHeld() == held
                        && l.getProductId().equals(product.getId())
                        && l.getUnitId().equals(unit.getId()))
                .findFirst()
                .orElse(null);
        if (existing != null) {
            soldOut.assertRaise(order.getCompanyId(), order.getBranchId(), wanted,
                    existing.getCreatedAt());
            existing.changePending(existing.getQuantity().add(qty), null, actor, now);
        } else {
            soldOut.assertAvailable(order.getCompanyId(), order.getBranchId(), wanted);
            int lineNo = lines.findMaxLineNo(order.getId());
            var line = new RestaurantOrderLine(order, ++lineNo, product.getId(), unit.getId(), qty,
                    note, actor);
            line.useTillUid(lineUid);
            line.plan(course, held, actor, now);
            line = lines.save(line);
            // Priced add-ons become child lines: priced, taxed and stock-deducted like any line.
            for (var a : addOns) {
                Product addOn = requireSellable(order.getCompanyId(), a.option().getProductId());
                var child = new RestaurantOrderLine(order, ++lineNo, addOn.getId(),
                        addOn.getBaseUnit().getId(), qty, null, actor);
                child.useTillUid(a.uid());
                child.attachTo(line.getId());
                child.plan(course, held, actor, now);
                lines.save(child);
            }
        }
        order.reopenAfterChange();
        touch(order);
        return toDto(order);
    }

    /** An add-on line to make, with the till's uid for it when it named one. */
    private record NewAddOn(ModifierOption option, String uid) {}

    /**
     * The add-on lines to make for the priced choices. One whose uid is already on this order is
     * not made again.
     */
    private List<NewAddOn> newAddOns(RestaurantOrder order, String lineUid,
                                     List<ModifierOption> priced, Map<String, String> tillUids) {
        List<NewAddOn> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (lineUid != null) {
            seen.add(lineUid);
        }
        for (var option : priced) {
            String addOnUid = tillLineUid(tillUids == null ? null : tillUids.get(option.getUid()));
            if (addOnUid != null) {
                if (!seen.add(addOnUid)) {
                    throw new IllegalArgumentException("The same item reference was sent twice.");
                }
                if (isOnOrder(order, addOnUid)) {
                    continue;
                }
            }
            out.add(new NewAddOn(option, addOnUid));
        }
        return out;
    }

    private static String tillLineUid(String uid) {
        if (uid == null || uid.isBlank()) {
            return null;
        }
        if (!TILL_UID.matcher(uid).matches()) {
            throw new IllegalArgumentException("The item reference sent by the till is not valid.");
        }
        return uid;
    }

    private boolean isOnOrder(RestaurantOrder order, String lineUid) {
        var known = lines.findByCompanyIdAndUidIn(order.getCompanyId(), List.of(lineUid));
        if (known.isEmpty()) {
            return false;
        }
        if (!known.get(0).getRestaurantOrderId().equals(order.getId())) {
            throw new IllegalArgumentException("This item is already on another order.");
        }
        return true;
    }

    /**
     * The choices made on [product], checked against the groups it offers: each option must be
     * active and belong to one of them, and each group's minimum and maximum must hold.
     */
    private Choice resolveChoice(Long companyId, Product product, List<String> optionUids) {
        Map<Long, ModifierGroup> offered = new LinkedHashMap<>();
        var groupIds = productModifierGroups.findByCompanyIdAndProductId(companyId, product.getId())
                .stream().map(ProductModifierGroup::getModifierGroupId).toList();
        if (!groupIds.isEmpty()) {
            modifierGroups.findByCompanyIdAndIdIn(companyId, groupIds).stream()
                    .filter(g -> g.getStatus() == MasterStatus.ACTIVE)
                    .sorted(Comparator.comparing(ModifierGroup::getSortOrder)
                            .thenComparing(ModifierGroup::getName))
                    .forEach(g -> offered.put(g.getId(), g));
        }
        Set<String> wanted = optionUids == null ? Set.of() : new LinkedHashSet<>(optionUids);
        List<ModifierOption> chosen = wanted.isEmpty() ? List.of()
                : modifierOptions.findByCompanyIdAndUidIn(companyId, wanted);
        if (chosen.size() != wanted.size()) {
            throw new NotFoundException("One of the choices was not found. Refresh and try again.");
        }
        Map<Long, Integer> perGroup = new HashMap<>();
        for (var o : chosen) {
            if (o.getStatus() != MasterStatus.ACTIVE) {
                throw new IllegalArgumentException(o.getLabel() + " is no longer offered.");
            }
            if (!offered.containsKey(o.getModifierGroupId())) {
                throw new IllegalArgumentException(
                        o.getLabel() + " is not offered on " + product.getName() + ".");
            }
            perGroup.merge(o.getModifierGroupId(), 1, Integer::sum);
        }
        for (var g : offered.values()) {
            int n = perGroup.getOrDefault(g.getId(), 0);
            if (n < g.getMinSelect()) {
                throw new IllegalArgumentException("Choose " + (g.getMinSelect() == 1 ? "the" : g.getMinSelect())
                        + " " + g.getName() + " for " + product.getName() + ".");
            }
            if (g.getMaxSelect() != null && n > g.getMaxSelect()) {
                throw new IllegalArgumentException("Choose at most " + g.getMaxSelect() + " "
                        + g.getName() + " for " + product.getName() + ".");
            }
        }
        List<Long> groupOrder = new ArrayList<>(offered.keySet());
        var ordered = chosen.stream()
                .sorted(Comparator.comparing((ModifierOption o) -> groupOrder.indexOf(o.getModifierGroupId()))
                        .thenComparing(ModifierOption::getSortOrder)
                        .thenComparing(ModifierOption::getLabel))
                .toList();
        return new Choice(
                ordered.stream().filter(o -> o.getProductId() != null).toList(),
                ordered.stream().filter(o -> o.getProductId() == null).map(ModifierOption::getLabel).toList());
    }

    /** Instructions first ("Oat milk, No onions"), then what the waiter typed. */
    private static String composeNote(List<String> instructions, String typed) {
        List<String> parts = new ArrayList<>();
        if (!instructions.isEmpty()) {
            parts.add(String.join(", ", instructions));
        }
        if (typed != null) {
            parts.add(typed);
        }
        if (parts.isEmpty()) {
            return null;
        }
        String note = String.join(" — ", parts);
        if (note.length() > 200) {
            throw new IllegalArgumentException("The note is too long. Keep it under 200 characters.");
        }
        return note;
    }

    private Product requireSellable(Long companyId, Long productId) {
        Product product = products.findByCompanyIdAndId(companyId, productId)
                .orElseThrow(() -> new NotFoundException("This menu item was not found."));
        if (!product.isSellable() || product.getStatus() != MasterStatus.ACTIVE) {
            throw new IllegalArgumentException(product.getName() + " is not for sale.");
        }
        // ADR-0078: an order has no place for the IMEI, so refuse now rather than at the bill.
        if (SoldSerialService.isTracked(product)) {
            throw new IllegalArgumentException(product.getName() + " is tracked by IMEI / serial number."
                    + " Sell it at the shop till, not on a restaurant order.");
        }
        return product;
    }

    /** The add-ons of [line] among [all] — they follow it everywhere. */
    private static List<RestaurantOrderLine> childrenOf(RestaurantOrderLine line,
                                                        List<RestaurantOrderLine> all) {
        return all.stream().filter(l -> line.getId().equals(l.getParentLineId())).toList();
    }

    @Override
    public RestaurantOrderDto updateLine(String uid, String lineUid, UpdateRestaurantOrderLineRequest req) {
        var order = lockLive(uid);
        var line = requireLine(order, lineUid);
        if (req.quantity() != null && req.quantity().compareTo(line.getQuantity()) != 0) {
            refuseWhilePaymentHeld(order);
        }
        if (line.isChild()) {
            throw new IllegalStateException("Change the item this add-on belongs to.");
        }
        if (!line.isPending()) {
            throw new IllegalStateException(
                    "This item has already been sent. Void it instead, then add the right one.");
        }
        Long actor = scope.actorId();
        Instant now = Instant.now();
        short course = req.course() != null ? req.course() : line.getCourse();
        boolean held = req.held() != null ? req.held() : line.isHeld();
        BigDecimal before = line.getQuantity();
        boolean wasBilled = order.getStatus() == RestaurantOrderStatus.BILLED;
        var addOns = childrenOf(line, lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId()));
        if (req.quantity() != null && req.quantity().compareTo(before) > 0) {
            BigDecimal more = req.quantity().subtract(before);
            List<SoldOutService.Wanted> raise = new ArrayList<>();
            raise.add(new SoldOutService.Wanted(line.getProductId(), line.getUnitId(), more));
            addOns.forEach(a -> raise.add(new SoldOutService.Wanted(a.getProductId(), null, more)));
            soldOut.assertRaise(order.getCompanyId(), order.getBranchId(), raise,
                    line.getCreatedAt());
        }
        line.changePending(req.quantity(), blankToNull(req.note()), actor, now);
        line.plan(course, held, actor, now);
        for (var child : addOns) {
            child.changePending(req.quantity(), null, actor, now);
            child.plan(course, held, actor, now);
        }
        if (req.quantity() != null && req.quantity().compareTo(before) < 0) {
            // RST-G19: a reduction before sending needs no approval, but it must leave a trace —
            // especially once a bill has been printed with the higher quantity on it.
            Map<String, Object> detail = unsentLineDetail("QUANTITY_REDUCED", order, line, wasBilled);
            detail.put("quantityBefore", before.toPlainString());
            detail.put("quantityAfter", req.quantity().toPlainString());
            audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_LINE_REDUCE, "restaurant_orders",
                    order.getId(), order.getUid()).detail(detail));
        }
        order.reopenAfterChange();
        touch(order);
        return toDto(order);
    }

    @Override
    public RestaurantOrderDto deleteLine(String uid, String lineUid) {
        var order = lockLive(uid);
        refuseWhilePaymentHeld(order);
        var line = requireLine(order, lineUid);
        if (line.isChild()) {
            throw new IllegalStateException("Remove the item this add-on belongs to.");
        }
        if (!line.isPending()) {
            throw new IllegalStateException(
                    "This item has already been sent to the kitchen or bar. Void it instead.");
        }
        // RST-G19: captured before the row goes — removing an unsent item needs no approval, but
        // it must leave a trace, especially once a bill has been printed with it on.
        Map<String, Object> detail = unsentLineDetail("REMOVED", order, line,
                order.getStatus() == RestaurantOrderStatus.BILLED);
        detail.put("quantity", line.getQuantity().toPlainString());
        var children = childrenOf(line, lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId()));
        detail.put("addOnsRemoved", String.valueOf(children.size()));
        // Children first: they reference the parent.
        lines.deleteAll(children);
        lines.flush();
        lines.delete(line);
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_LINE_REMOVE, "restaurant_orders",
                order.getId(), order.getUid()).detail(detail));
        order.reopenAfterChange();
        touch(order);
        return toDto(order);
    }

    // -------------------------------------------------------------------------
    // Send (D-6) and fire (ADR-0066 D-5)
    // -------------------------------------------------------------------------

    @Override
    public RestaurantSendResultDto send(String uid) {
        return send(uid, null);
    }

    @Override
    public RestaurantSendResultDto send(String uid, String waiterUid) {
        var order = lockLive(uid);
        return sendPending(order, servedBy(order.getCompanyId(), waiterUid));
    }

    @Override
    public RestaurantSendResultDto fire(String uid, FireRestaurantOrderRequest req) {
        var order = lockLive(uid);
        Short course = req == null ? null : req.course();
        Long actor = scope.actorId();
        Instant now = Instant.now();
        int released = 0;
        for (var l : lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId())) {
            if (l.isPending() && l.isHeld() && (course == null || l.getCourse().equals(course))) {
                l.plan(l.getCourse(), false, actor, now);
                released++;
            }
        }
        if (released > 0) {
            audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_FIRE, "restaurant_orders",
                    order.getId(), order.getUid())
                    .detail(Map.of("course", course == null ? "all" : String.valueOf(course),
                            "items", String.valueOf(released))));
        }
        return sendPending(order, servedBy(order.getCompanyId(), req == null ? null : req.waiterUid()));
    }

    /**
     * Who is serving: the signed-in user, or the waiter who signed in on this shared till
     * (ADR-0066 D-8). A waiter uid is never trusted as sent — it must name a real, active user of
     * this company who holds RESTAURANT.ORDER.MANAGE, re-verified here.
     */
    private Long servedBy(Long companyId, String waiterUid) {
        Long actor = scope.actorId();
        if (waiterUid == null || waiterUid.isBlank()) {
            return actor;
        }
        var user = users.findByUid(waiterUid.trim()).orElse(null);
        if (user != null && user.getId().equals(actor)) {
            return actor;  // the signed-in user named themselves
        }
        var verdict = stepUpAuth.verifyAuthoriserUid(waiterUid.trim(), "RESTAURANT.ORDER.MANAGE",
                companyId);
        if (user == null || !verdict.authorised()) {
            throw new ForbiddenException(
                    "That waiter could not be confirmed. Ask them to sign in again on this till.");
        }
        return user.getId();
    }

    /** Fires every unsent, unheld item of a locked order; one slip per station. */
    private RestaurantSendResultDto sendPending(RestaurantOrder order, Long sender) {
        var all = lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId());
        var pending = all.stream()
                .filter(l -> l.isPending() && !l.isHeld())
                .toList();
        if (pending.isEmpty()) {
            return new RestaurantSendResultDto(toDto(order), List.of());
        }

        short round = (short) (lines.findMaxFireRound(order.getId()) + 1);
        var router = RestaurantStationRouter.load(stations, routes,
                order.getCompanyId(), order.getBranchId());
        Map<Long, Product> productCache = new HashMap<>();
        Map<Long, RestaurantOrderLine> byId = all.stream()
                .collect(Collectors.toMap(RestaurantOrderLine::getId, Function.identity()));
        Long actor = sender;
        Instant now = Instant.now();
        // Items first, so an add-on can follow its item to the same station.
        for (var line : pending) {
            if (!line.isChild()) {
                Product p = product(order.getCompanyId(), line.getProductId(), productCache);
                line.markSent(round, router.stationFor(p == null ? null : p.getCategory()), actor, now);
            }
        }
        for (var line : pending) {
            if (line.isChild()) {
                var parent = byId.get(line.getParentLineId());
                Long station = parent != null && parent.getPrepStationId() != null
                        ? parent.getPrepStationId()
                        : router.stationFor(null);
                line.markSent(round, station, actor, now);
            }
        }
        touch(order);

        List<PrepSlipDto> slips = slipsFor(PrepSlipKind.FIRE, order, pending, round, false,
                nameOf(actor), now, productCache);
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_SEND, "restaurant_orders",
                order.getId(), order.getUid())
                .detail(Map.of("round", String.valueOf(round),
                        "items", String.valueOf(pending.size()),
                        "slips", String.valueOf(slips.size()))));
        return new RestaurantSendResultDto(toDto(order), slips);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PrepSlipDto> slips(String uid, Integer round, String stationUid) {
        var order = orders.findByCompanyIdAndUid(scope.companyId(), uid)
                .orElseThrow(() -> NotFoundException.of("RestaurantOrder", uid));
        scope.assertCanActOn(order.getCompanyId(), order.getBranchId());
        int wanted = round != null ? round : lines.findMaxFireRound(order.getId());
        if (wanted <= 0) {
            return List.of();
        }
        Long stationId = null;
        if (stationUid != null && !stationUid.isBlank()) {
            stationId = stations.findByCompanyIdAndUid(order.getCompanyId(), stationUid)
                    .orElseThrow(() -> NotFoundException.of("PrepStation", stationUid))
                    .getId();
        }
        Long onlyStation = stationId;
        var sent = lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId()).stream()
                .filter(l -> l.isSent() && l.getFireRound() != null && l.getFireRound() == wanted)
                .filter(l -> onlyStation == null || onlyStation.equals(l.getPrepStationId()))
                .toList();
        if (sent.isEmpty()) {
            return List.of();
        }
        Long sender = sent.get(0).getSentBy();
        return slipsFor(PrepSlipKind.FIRE, order, sent, wanted, true, nameOf(sender),
                sent.get(0).getSentAt(), new HashMap<>());
    }

    // -------------------------------------------------------------------------
    // Station slip feed — a device that prints a station itself (ADR-0066 D-6)
    // -------------------------------------------------------------------------

    /** How far back the feed looks, however old the device's cursor is. */
    private static final java.time.Duration FEED_WINDOW = java.time.Duration.ofHours(24);

    @Override
    @Transactional(readOnly = true)
    public StationSlipsDto stationSlips(String stationUid, Instant since) {
        Long companyId = scope.companyId();
        var station = stations.findByCompanyIdAndUid(companyId, stationUid)
                .orElseThrow(() -> NotFoundException.of("PrepStation", stationUid));
        scope.assertCanActOn(station.getCompanyId(), station.getBranchId());
        Instant until = Instant.now();
        if (since == null) {
            // First call: the cursor starts now — a device switched on does not print history.
            return new StationSlipsDto(until, List.of());
        }
        Instant from = since.isBefore(until.minus(FEED_WINDOW)) ? until.minus(FEED_WINDOW) : since;
        var window = lines.findForStationWindow(companyId, station.getId(), from, until);
        if (window.isEmpty()) {
            return new StationSlipsDto(until, List.of());
        }
        Map<Long, RestaurantOrder> orderById = orders.findByCompanyIdAndIdIn(companyId,
                        window.stream().map(RestaurantOrderLine::getRestaurantOrderId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(RestaurantOrder::getId, Function.identity()));
        Map<Long, Product> productCache = new HashMap<>();
        List<PrepSlipDto> slips = new ArrayList<>();
        Map<Long, List<RestaurantOrderLine>> byOrder = window.stream()
                .collect(Collectors.groupingBy(RestaurantOrderLine::getRestaurantOrderId,
                        LinkedHashMap::new, Collectors.toList()));
        for (var e : byOrder.entrySet()) {
            var order = orderById.get(e.getKey());
            if (order == null) {
                continue;
            }
            // Sent in the window: a FIRE slip per round (even if voided since — the void follows).
            Map<Integer, List<RestaurantOrderLine>> fired = e.getValue().stream()
                    .filter(l -> l.getSentAt() != null && l.getSentAt().isAfter(from)
                            && !l.wasSentOffline()
                            && !l.getSentAt().isAfter(until))
                    .collect(Collectors.groupingBy(l -> (int) l.getFireRound(), LinkedHashMap::new,
                            Collectors.toList()));
            for (var r : fired.entrySet()) {
                var first = r.getValue().get(0);
                slips.addAll(slipsFor(PrepSlipKind.FIRE, order, r.getValue(), r.getKey(), false,
                        nameOf(first.getSentBy()), first.getSentAt(), productCache));
            }
            // Voided in the window: a VOID slip per round.
            Map<Integer, List<RestaurantOrderLine>> voided = e.getValue().stream()
                    .filter(l -> l.isVoided() && l.getVoidedAt() != null
                            && l.getVoidedAt().isAfter(from) && !l.getVoidedAt().isAfter(until))
                    .collect(Collectors.groupingBy(l -> (int) l.getFireRound(), LinkedHashMap::new,
                            Collectors.toList()));
            for (var r : voided.entrySet()) {
                var first = r.getValue().get(0);
                slips.addAll(slipsFor(PrepSlipKind.VOID, order, r.getValue(), r.getKey(), false,
                        nameOf(first.getVoidedBy()), first.getVoidedAt(), productCache));
            }
        }
        slips.sort(Comparator.comparing(PrepSlipDto::at));
        return new StationSlipsDto(until, slips);
    }

    // -------------------------------------------------------------------------
    // Void / cancel (D-9)
    // -------------------------------------------------------------------------

    @Override
    public RestaurantVoidResultDto voidLine(String uid, String lineUid, VoidRestaurantOrderLineRequest req) {
        var order = lockLive(uid);
        refuseWhilePaymentHeld(order);
        var line = requireLine(order, lineUid);
        if (line.isChild()) {
            throw new IllegalStateException("Void the item this add-on belongs to.");
        }
        if (line.isPending()) {
            throw new IllegalStateException(
                    "This item has not been sent yet. Remove it from the order instead.");
        }
        if (line.isVoided()) {
            throw new IllegalStateException("This item has already been voided.");
        }
        BigDecimal qty = req.quantity() != null ? req.quantity() : line.getQuantity();
        if (qty.compareTo(line.getQuantity()) > 0) {
            throw new IllegalArgumentException("You cannot void more than was ordered.");
        }
        Long authorisedBy = requireVoidAuthority(order, req.authorisedByUid(), lineUid);
        Long actor = scope.actorId();
        Instant now = Instant.now();
        String reason = req.reason().trim();
        var children = childrenOf(line, lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId()))
                .stream().filter(c -> !c.isVoided()).toList();

        List<RestaurantOrderLine> voided = new ArrayList<>();
        if (qty.compareTo(line.getQuantity()) == 0) {
            line.voidWhole(reason, actor, authorisedBy, now);
            voided.add(line);
            for (var c : children) {
                c.voidWhole(reason, actor, authorisedBy, now);
                voided.add(c);
            }
        } else {
            BigDecimal share = qty.divide(line.getQuantity(), 10, java.math.RoundingMode.HALF_UP);
            int lineNo = lines.findMaxLineNo(order.getId());
            var parentPart = lines.save(line.splitVoided(++lineNo, qty, reason, actor, authorisedBy, now));
            voided.add(parentPart);
            for (var c : children) {
                BigDecimal childQty = c.getQuantity().multiply(share)
                        .setScale(4, java.math.RoundingMode.HALF_UP);
                var childPart = c.splitVoided(++lineNo, childQty, reason, actor, authorisedBy, now);
                childPart.attachTo(parentPart.getId());
                voided.add(lines.save(childPart));
            }
        }
        foodWaste.record(order, voided, req.outcome(), reason, actor, now);
        order.reopenAfterChange();
        touch(order);

        List<PrepSlipDto> slips = slipsFor(PrepSlipKind.VOID, order, voided,
                voided.get(0).getFireRound(), false, nameOf(actor), now, new HashMap<>());
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_VOID, "restaurant_orders",
                order.getId(), order.getUid())
                .detail(withOutcome(voidDetail("VOIDED", voided.get(0).getUid(), qty, reason,
                        authorisedBy), req.outcome())));
        return new RestaurantVoidResultDto(toDto(order), slips);
    }

    @Override
    public RestaurantVoidResultDto cancel(String uid, CancelRestaurantOrderRequest req) {
        var order = lockLive(uid);
        refuseWhilePaymentHeld(order);
        var sent = lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId()).stream()
                .filter(RestaurantOrderLine::isSent)
                .toList();
        String reason = req == null ? null : blankToNull(req.reason());
        Long authorisedBy = null;
        Long actor = scope.actorId();
        Instant now = Instant.now();
        if (!sent.isEmpty()) {
            if (reason == null) {
                throw new IllegalArgumentException(
                        "Some items were already sent. Give a reason for cancelling the order.");
            }
            authorisedBy = requireVoidAuthority(order, req.authorisedByUid(), null);
            for (var line : sent) {
                line.voidWhole(reason, actor, authorisedBy, now);
            }
            foodWaste.record(order, sent, req.outcome(), reason, actor, now);
        }
        order.cancel(reason, actor, now);
        touch(order);

        List<PrepSlipDto> slips = new ArrayList<>();
        Map<Integer, List<RestaurantOrderLine>> byRound = sent.stream()
                .collect(Collectors.groupingBy(l -> (int) l.getFireRound(), LinkedHashMap::new,
                        Collectors.toList()));
        Map<Long, Product> productCache = new HashMap<>();
        for (var e : byRound.entrySet()) {
            slips.addAll(slipsFor(PrepSlipKind.VOID, order, e.getValue(), e.getKey(), false,
                    nameOf(actor), now, productCache));
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reason", reason == null ? "" : reason);
        detail.put("voidedItems", String.valueOf(sent.size()));
        detail.put("authorisedBy", authorisedBy == null ? "" : String.valueOf(authorisedBy));
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_CANCEL, "restaurant_orders",
                order.getId(), order.getUid())
                .detail(withOutcome(detail, req == null ? null : req.outcome())));
        return new RestaurantVoidResultDto(toDto(order), slips);
    }

    /** ADR-0085 B-2. Setter-injected so hand-built services keep compiling. */
    private RestaurantFoodWaste foodWaste;

    @org.springframework.beans.factory.annotation.Autowired
    void setFoodWaste(RestaurantFoodWaste foodWaste) {
        this.foodWaste = foodWaste;
    }

    private static Map<String, Object> withOutcome(Map<String, ?> detail,
            com.erp.modules.sales.domain.enums.RestaurantVoidOutcome outcome) {
        Map<String, Object> all = new LinkedHashMap<>(detail);
        if (outcome != null) {
            all.put("outcome", outcome.name());
        }
        return all;
    }

    // -------------------------------------------------------------------------
    // Split / merge (ADR-0066 D-2, D-3)
    // -------------------------------------------------------------------------

    @Override
    public RestaurantSplitResultDto split(String uid, SplitRestaurantOrderRequest req) {
        var source = lockLive(uid);
        refuseWhilePaymentHeld(source);
        if (source.getOrderType() == RestaurantOrderType.DELIVERY) {
            throw new IllegalArgumentException("A delivery goes out as one order. It cannot be split.");
        }
        var all = lines.findByRestaurantOrderIdOrderByLineNoAsc(source.getId());
        Map<String, RestaurantOrderLine> byUid = all.stream()
                .collect(Collectors.toMap(RestaurantOrderLine::getUid, Function.identity()));

        // Validate the whole request before touching anything.
        Map<String, BigDecimal> wanted = new LinkedHashMap<>();
        for (var item : req.items()) {
            var line = byUid.get(item.lineUid());
            if (line == null) {
                throw NotFoundException.of("RestaurantOrderLine", item.lineUid());
            }
            if (line.isChild()) {
                throw new IllegalArgumentException("Move the item this add-on belongs to.");
            }
            if (line.isVoided()) {
                throw new IllegalArgumentException("A voided item cannot be moved to another check.");
            }
            BigDecimal qty = item.quantity() != null ? item.quantity() : line.getQuantity();
            BigDecimal already = wanted.getOrDefault(line.getUid(), BigDecimal.ZERO);
            if (already.add(qty).compareTo(line.getQuantity()) > 0) {
                throw new IllegalArgumentException(
                        "You cannot move more " + productName(source, line) + " than was ordered.");
            }
            wanted.put(line.getUid(), already.add(qty));
        }
        BigDecimal left = all.stream().filter(l -> !l.isVoided() && !l.isChild())
                .map(l -> l.getQuantity().subtract(wanted.getOrDefault(l.getUid(), BigDecimal.ZERO)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (left.signum() <= 0) {
            throw new IllegalArgumentException(
                    "Nothing would be left on this check. Move the whole order to a table instead.");
        }

        Long actor = scope.actorId();
        Instant now = Instant.now();
        var created = new RestaurantOrder(source.getCompanyId(), source.getBranchId(),
                numberGen.nextRestaurantOrder(source.getCompanyId()), source.getOrderType(),
                source.getRestaurantTableId(), actor);
        created.setCustomerId(source.getCustomerId());
        created.setCustomerName(source.getCustomerName());
        created = orders.save(created);

        int lineNo = 0;
        for (var e : wanted.entrySet()) {
            var line = byUid.get(e.getKey());
            // Its add-ons go with it, in the same proportion.
            var children = childrenOf(line, all).stream().filter(c -> !c.isVoided()).toList();
            if (e.getValue().compareTo(line.getQuantity()) == 0) {
                line.moveTo(created, ++lineNo, actor, now);
                for (var c : children) {
                    c.moveTo(created, ++lineNo, actor, now);
                }
            } else {
                BigDecimal share = e.getValue().divide(line.getQuantity(), 10, java.math.RoundingMode.HALF_UP);
                var moved = lines.save(line.splitOff(created, ++lineNo, e.getValue(), actor, now));
                for (var c : children) {
                    BigDecimal childQty = c.getQuantity().multiply(share)
                            .setScale(4, java.math.RoundingMode.HALF_UP);
                    var childCopy = c.splitOff(created, ++lineNo, childQty, actor, now);
                    childCopy.attachTo(moved.getId());
                    lines.save(childCopy);
                }
            }
        }
        source.reopenAfterChange();
        touch(source);

        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_SPLIT, "restaurant_orders",
                source.getId(), source.getUid())
                .detail(Map.of("newOrder", created.getOrderNumber(),
                        "items", String.valueOf(wanted.size()))));
        return new RestaurantSplitResultDto(toDto(source), toDto(created));
    }

    @Override
    public RestaurantOrderDto merge(String uid, MergeRestaurantOrderRequest req) {
        if (uid.equals(req.fromOrderUid())) {
            throw new IllegalArgumentException("Choose a different order to merge.");
        }
        // Lock both in a fixed order, so two cashiers merging the same pair the opposite way round
        // wait for each other instead of deadlocking.
        boolean targetFirst = uid.compareTo(req.fromOrderUid()) < 0;
        RestaurantOrder target;
        RestaurantOrder source;
        if (targetFirst) {
            target = lockLive(uid);
            source = lockLive(req.fromOrderUid());
        } else {
            source = lockLive(req.fromOrderUid());
            target = lockLive(uid);
        }
        if (!source.getBranchId().equals(target.getBranchId())) {
            throw new IllegalArgumentException("Orders of different branches cannot be merged.");
        }
        if (source.getOrderType() == RestaurantOrderType.DELIVERY
                || target.getOrderType() == RestaurantOrderType.DELIVERY) {
            throw new IllegalArgumentException("A delivery cannot be merged with another order.");
        }
        refuseWhilePaymentHeld(source);
        refuseWhilePaymentHeld(target);

        Long actor = scope.actorId();
        Instant now = Instant.now();
        int lineNo = lines.findMaxLineNo(target.getId());
        var moving = lines.findByRestaurantOrderIdOrderByLineNoAsc(source.getId());
        for (var line : moving) {
            line.moveTo(target, ++lineNo, actor, now);
        }
        source.cancel("Merged into " + target.getOrderNumber(), actor, now);
        // A booking seated on the closed order, and its deposit, follow the guests.
        reservations.findByCompanyIdAndOrderIdForUpdate(source.getCompanyId(), source.getId())
                .forEach(r -> r.followOrder(target.getId(), actor, now));
        touch(source);
        target.reopenAfterChange();
        touch(target);

        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_MERGE, "restaurant_orders",
                target.getId(), target.getUid())
                .detail(Map.of("mergedFrom", source.getOrderNumber(),
                        "items", String.valueOf(moving.size()))));
        return toDto(target);
    }

    // -------------------------------------------------------------------------
    // Transfer to another waiter (ADR-0067 D-2)
    // -------------------------------------------------------------------------

    private static final String CASHIER_PERMISSION = "POS.SESSION.OPEN";

    @Override
    public RestaurantOrderDto transfer(String uid, TransferRestaurantOrderRequest req) {
        var order = lockLive(uid);
        Long to = requireWaiterFor(order, req.toWaiterUid());
        Long approvedBy = requireTransferAuthority(order, req);
        Long from = order.currentWaiter();
        order.transferTo(to, Instant.now());
        touch(order);

        Map<String, Object> detail = new HashMap<>();
        detail.put("from", nameOf(from));
        detail.put("to", nameOf(to));
        if (approvedBy != null) {
            detail.put("approvedBy", nameOf(approvedBy));
        }
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_TRANSFER, "restaurant_orders",
                order.getId(), order.getUid()).detail(detail));
        return toDto(order);
    }

    /**
     * The waiter taking the table: an active user of the order's company who may take restaurant
     * orders and works in its branch — re-verified here, never trusted from the request.
     */
    private Long requireWaiterFor(RestaurantOrder order, String waiterUid) {
        var user = users.findByUid(waiterUid.trim()).orElse(null);
        // A waiter taking the table over for themselves is the signed-in caller, who already holds
        // RESTAURANT.ORDER.MANAGE (the endpoint's gate). The step-up check refuses anyone vouching
        // for themselves, so it is only for someone else — the same shortcut as servedBy().
        boolean self = user != null && user.getId().equals(scope.actorId());
        boolean mayTakeOrders = self || stepUpAuth.verifyAuthoriserUid(waiterUid.trim(),
                "RESTAURANT.ORDER.MANAGE", order.getCompanyId()).authorised();
        if (user == null || !mayTakeOrders
                || !userLookup.isAssignedToBranch(user.getId(), order.getBranchId())) {
            throw new IllegalArgumentException(
                    "That person cannot take this table: they are not a waiter of this branch.");
        }
        return user.getId();
    }

    /**
     * A cashier or manager acting on their own moves a table alone. A waiter — signed in on their
     * own, or named as the one acting on a shared till — needs a manager's approval (step-up for
     * {@link #VOID_PERMISSION}, re-verified). Returns the approving manager's id, or null.
     */
    private Long requireTransferAuthority(RestaurantOrder order, TransferRestaurantOrderRequest req) {
        RequestContext.Principal caller = RequestContext.get();
        long now = System.currentTimeMillis();
        boolean waiterActing = req.actingWaiterUid() != null && !req.actingWaiterUid().isBlank();
        if (!waiterActing && (permissionResolver.hasPermission(caller, CASHIER_PERMISSION, now)
                || permissionResolver.hasPermission(caller, VOID_PERMISSION, now))) {
            return null;
        }
        var verdict = stepUpAuth.verifyAuthoriserUid(req.authorisedByUid(), VOID_PERMISSION,
                order.getCompanyId());
        if (!verdict.authorised()) {
            audit.recordIndependent(AuditEvent.of(AuditActions.RESTAURANT_ORDER_TRANSFER,
                    "restaurant_orders", order.getId(), order.getUid())
                    .detail(Map.of("outcome", "NOT_AUTHORISED",
                            "toWaiterUid", req.toWaiterUid(),
                            "authorisedByUid", req.authorisedByUid() == null ? "" : req.authorisedByUid())));
            throw new ForbiddenException(
                    "Moving a table to another waiter needs a manager's approval. Ask a manager to "
                            + "approve it at the till, then try again.");
        }
        return users.findByUid(verdict.authoriserUid()).map(AppUser::getId).orElse(null);
    }

    private String productName(RestaurantOrder order, RestaurantOrderLine line) {
        Product p = product(order.getCompanyId(), line.getProductId(), new HashMap<>());
        return p == null ? "of this item" : p.getName();
    }

    /**
     * The caller holds {@link #VOID_PERMISSION}, or a second person who holds it approved at the
     * till (step-up, re-verified here — never trusted from the request). Returns the approving
     * manager's id, or null when the caller acted on their own authority.
     */
    private Long requireVoidAuthority(RestaurantOrder order, String authorisedByUid, String lineUid) {
        return requireVoidAuthority(order, authorisedByUid, AuditActions.RESTAURANT_ORDER_VOID,
                Map.of("lineUid", lineUid == null ? "" : lineUid),
                "Cancelling an item already sent to the kitchen or bar needs a manager's "
                        + "approval. Ask a manager to approve it at the till, then try again.");
    }

    /** @param action the action a refusal is audited under; {@code message} is what the till shows */
    private Long requireVoidAuthority(RestaurantOrder order, String authorisedByUid, String action,
                                      Map<String, Object> about, String message) {
        RequestContext.Principal caller = RequestContext.get();
        if (permissionResolver.hasPermission(caller, VOID_PERMISSION, System.currentTimeMillis())) {
            return null;
        }
        var verdict = stepUpAuth.verifyAuthoriserUid(authorisedByUid, VOID_PERMISSION,
                order.getCompanyId());
        if (!verdict.authorised()) {
            // Independent: the refusal below rolls this transaction back, and "someone tried to
            // void a sent item without approval" is exactly what a shrinkage review looks for.
            Map<String, Object> detail = new LinkedHashMap<>(about);
            detail.put("outcome", "NOT_AUTHORISED");
            detail.put("authorisedByUid", authorisedByUid == null ? "" : authorisedByUid);
            audit.recordIndependent(AuditEvent.of(action, "restaurant_orders",
                    order.getId(), order.getUid()).detail(detail));
            throw new ForbiddenException(message);
        }
        return users.findByUid(verdict.authoriserUid()).map(AppUser::getId).orElse(null);
    }

    // -------------------------------------------------------------------------
    // Service charge on this order (ADR-0085 A-3)
    // -------------------------------------------------------------------------

    @Override
    public RestaurantOrderDto removeServiceCharge(String uid, ServiceChargeChangeRequest req) {
        var order = lockLive(uid);
        refuseWhilePaymentHeld(order);
        String reason = blankToNull(req.reason());
        if (reason == null) {
            throw new IllegalArgumentException("Say why the service charge is being taken off.");
        }
        if (order.isServiceChargeRemoved()) {
            return toDto(order);
        }
        if (RestaurantCharges.percentFor(order,
                charges.settingsOf(order.getCompanyId(), order.getBranchId())).signum() == 0) {
            throw new IllegalStateException("This order has no service charge.");
        }
        Long authorisedBy = requireServiceChargeAuthority(order, req,
                AuditActions.RESTAURANT_SERVICE_CHARGE_REMOVE);
        order.removeServiceCharge(reason, scope.actorId(), authorisedBy, Instant.now());
        return serviceChargeChanged(order, AuditActions.RESTAURANT_SERVICE_CHARGE_REMOVE, reason,
                authorisedBy);
    }

    @Override
    public RestaurantOrderDto restoreServiceCharge(String uid, ServiceChargeChangeRequest req) {
        var order = lockLive(uid);
        refuseWhilePaymentHeld(order);
        if (!order.isServiceChargeRemoved()) {
            return toDto(order);
        }
        Long authorisedBy = requireServiceChargeAuthority(order, req,
                AuditActions.RESTAURANT_SERVICE_CHARGE_RESTORE);
        order.restoreServiceCharge();
        return serviceChargeChanged(order, AuditActions.RESTAURANT_SERVICE_CHARGE_RESTORE,
                blankToNull(req.reason()), authorisedBy);
    }

    private Long requireServiceChargeAuthority(RestaurantOrder order, ServiceChargeChangeRequest req,
                                               String action) {
        return requireVoidAuthority(order, req.authorisedByUid(), action, Map.of(),
                "Changing the service charge needs a manager's approval. Ask a manager to approve "
                        + "it at the till, then try again.");
    }

    /** The bill's total moved, so a printed one must be printed again. */
    private RestaurantOrderDto serviceChargeChanged(RestaurantOrder order, String action,
                                                    String reason, Long authorisedBy) {
        order.reopenAfterChange();
        touch(order);
        audit.record(AuditEvent.of(action, "restaurant_orders", order.getId(), order.getUid())
                .detail(Map.of("reason", reason == null ? "" : reason,
                        "authorisedBy", authorisedBy == null ? "" : String.valueOf(authorisedBy))));
        return toDto(order);
    }

    /** ADR-0086; a setter so hand-built services keep compiling. */
    private SaleOfferApplier offers;

    @org.springframework.beans.factory.annotation.Autowired
    void setOffers(SaleOfferApplier offers) {
        this.offers = offers;
    }

    // -------------------------------------------------------------------------
    // Bill (D-7)
    // -------------------------------------------------------------------------

    @Override
    public RestaurantBillDto bill(String uid, BillRestaurantOrderRequest req) {
        var order = lockLive(uid);
        var active = activeLines(order);
        if (active.isEmpty()) {
            throw new IllegalArgumentException("Add at least one item before printing the bill.");
        }
        Long customerId = req.customerId() != null ? req.customerId() : order.getCustomerId();
        if (req.customerId() != null) {
            requireCustomer(order.getCompanyId(), req.customerId());
            order.setCustomerId(req.customerId());
        }
        var billed = priceWithDiscount(order, active, customerId, req.currency(), null, null);
        var priced = billed.priced();
        Instant now = Instant.now();
        order.markBilled(priced.gross(), now);
        touch(order);
        int unsent = (int) active.stream().filter(RestaurantOrderLine::isPending).count();
        BigDecimal deposit = depositHeld(order);

        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_BILL, "restaurant_orders",
                order.getId(), order.getUid())
                .detail(Map.of("grossTotal", priced.gross().toPlainString(),
                        "printCount", String.valueOf(order.getBillPrintCount()))));

        var billLines = priced.lines().stream()
                .map(l -> new RestaurantBillDto.Line(l.productName(), l.unitName(), l.quantity(),
                        l.unitGross(), l.gross(), l.offerName(), l.offerSaving()))
                .toList();
        return new RestaurantBillDto(order.getUid(), order.getOrderNumber(), order.getOrderType(),
                tableName(order), order.getGuestCount(), nameOf(order.currentWaiter()), now,
                order.getBillPrintCount(), req.currency(), billLines,
                priced.net(), priced.vat(), priced.gross(), unsent, order.getCustomerName(),
                servicePercent(order), billed.amountOf(PriceSource.SERVICE_CHARGE),
                order.isServiceChargeRemoved(), billed.amountOf(PriceSource.DELIVERY_FEE),
                deposit, leftToPay(priced.gross(), deposit), offerSavingOf(priced));
    }

    private static BigDecimal offerSavingOf(RestaurantBillCalculator.Priced priced) {
        return priced.lines().stream().map(RestaurantBillCalculator.PricedLine::offerSaving)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal depositHeld(RestaurantOrder order) {
        return deposits.heldByOrder(order.getCompanyId(), List.of(order.getId()))
                .getOrDefault(order.getId(), BigDecimal.ZERO);
    }

    private static BigDecimal leftToPay(BigDecimal total, BigDecimal deposit) {
        return total.subtract(deposit).max(BigDecimal.ZERO);
    }

    // -------------------------------------------------------------------------
    // Pay (D-8)
    // -------------------------------------------------------------------------

    @Override
    public RestaurantPaymentDto pay(String uid, String idempotencyKey, PayRestaurantOrderRequest req) {
        var order = lock(uid);
        boolean idem = idempotencyKey != null && !idempotencyKey.isBlank();

        if (order.getStatus() == RestaurantOrderStatus.PAID) {
            // A retry of the payment that already settled this order is a success, not an error.
            if (idem) {
                var lookup = posSales.lookupByIdempotencyKey(idempotencyKey);
                if (lookup.verdict() == PosSaleLookupVerdict.POSTED
                        && Objects.equals(lookup.invoiceUid(), order.getSalesInvoiceUid())) {
                    return new RestaurantPaymentDto(toDto(order),
                            invoices.getByUid(order.getSalesInvoiceUid()));
                }
            }
            throw PosSaleFlowException.rejected("This order has already been paid.", "ALREADY_PAID");
        }
        if (order.getStatus() == RestaurantOrderStatus.CANCELLED) {
            throw PosSaleFlowException.rejected("This order was cancelled.", "ORDER_CANCELLED");
        }
        refuseWhilePaymentHeld(order);

        var session = sessions.findByUid(req.sessionUid())
                .orElseThrow(() -> NotFoundException.of("PosSession", req.sessionUid()));
        if (!session.getCompanyId().equals(order.getCompanyId())
                || !session.getBranchId().equals(order.getBranchId())) {
            throw PosSaleFlowException.rejected(
                    "This order belongs to another branch. Take payment on a till in that branch.",
                    "WRONG_BRANCH");
        }

        var active = activeLines(order);
        if (active.isEmpty()) {
            throw PosSaleFlowException.rejected("Add at least one item before taking payment.",
                    "ORDER_EMPTY");
        }
        Long customerId = req.customerId() != null ? req.customerId() : order.getCustomerId();
        if (customerId == null) {
            throw PosSaleFlowException.rejected("Choose a customer for this sale.", "CUSTOMER_REQUIRED");
        }
        requireCustomer(order.getCompanyId(), customerId);

        var discounted = priceWithDiscount(order, active, customerId, req.currency(),
                req.discountPercent(), req.discountAmount());
        var items = discounted.items();
        var priced = discounted.priced();
        boolean hasDiscount = discounted.discount().signum() > 0;
        // With a discount, only the quoted total compares (the printed bill is undiscounted).
        BigDecimal expected = req.expectedTotal() != null
                ? req.expectedTotal()
                : !hasDiscount && order.getStatus() == RestaurantOrderStatus.BILLED
                        ? order.getBilledTotalAmount() : null;
        if (expected != null && priced.gross().compareTo(expected) != 0) {
            throw priceChanged();
        }

        var shares = depositShares(order, req, priced.gross());
        BigDecimal deposit = shares.stream().map(RestaurantDepositLedger.Share::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        var sale = new PosSaleRequest(req.sessionUid(), customerId, null, req.currency(),
                items.stream()
                        .map(i -> {
                            boolean off = i.discount() != null && i.discount().signum() > 0;
                            return new PosSaleRequest.LineItem(i.productId(), i.unitId(),
                                    i.quantity(), null, off ? i.discount() : null,
                                    off ? req.discountAuthorisedByUid() : null, null, null,
                                    null, req.expiredAuthorisedByUid());
                        })
                        .toList(),
                req.tenders(), req.tenderedAmount(), saleNote(order), req.ageVerified(),
                req.belowCostApproved(), null, req.onAccount(), req.creditAuthorisedByUid(),
                discounted.extras().isEmpty() ? null : discounted.extras(),
                deposit.signum() > 0 ? deposit : null);
        if (offers.switchedOn(order.getCompanyId())) {
            // Offers go by when each item was ordered, not by when the bill is paid.
            sale = sale.withOrderTimes(items.stream()
                    .map(RestaurantBillCalculator.Item::orderedAt).toList());
        }
        SalesInvoiceDto invoice = posSales.processSale(idempotencyKey, sale);

        // Belt and braces: the posted sale must be the figure the customer was shown. Throwing here
        // rolls the whole sale back — invoice, stock, ledger and the idempotency claim.
        if (invoice.grossTotalAmount().compareTo(priced.gross()) != 0) {
            throw priceChanged();
        }
        // A reused idempotency key would hand back ANOTHER order's sale.
        if (orders.existsBySalesInvoiceIdAndIdNot(invoice.id(), order.getId())
                || depositOn(invoice, deposit).compareTo(deposit) != 0) {
            throw PosSaleFlowException.rejected(
                    "This payment was already used for another order. Please try again.",
                    "DUPLICATE_PAYMENT");
        }

        if (!shares.isEmpty()) {
            deposits.use(shares, session.getId(), invoice.id(), req.currency(), scope.actorId());
        }

        order.setCustomerId(customerId);
        order.markPaid(invoice.id(), invoice.uid(), Instant.now());
        order.recordServiceCharge(discounted.amountOf(PriceSource.SERVICE_CHARGE));
        touch(order);
        // Last, so the sale and its change never see them; a tip that cannot be booked undoes both.
        if (req.tips() != null && !req.tips().isEmpty()) {
            tips.recordWithPayment(order, session, req.tips());
        }
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_ORDER_PAY, "restaurant_orders",
                order.getId(), order.getUid())
                .detail(Map.of("invoiceUid", invoice.uid(),
                        "grossTotal", invoice.grossTotalAmount().toPlainString(),
                        "deposit", deposit.toPlainString(),
                        "discount", discounted.discount().toPlainString())));
        return new RestaurantPaymentDto(toDto(order), invoice);
    }

    /** What the bookings on this order pay of the bill, when the payment asks for it. */
    private List<RestaurantDepositLedger.Share> depositShares(RestaurantOrder order,
                                                              PayRestaurantOrderRequest req,
                                                              BigDecimal gross) {
        if (!Boolean.TRUE.equals(req.useDeposit()) || gross.signum() <= 0) {
            return List.of();
        }
        var shares = deposits.shares(order.getCompanyId(), order.getId(), gross);
        if (shares.isEmpty()) {
            throw PosSaleFlowException.rejected("No deposit is held for this order any more. Take the"
                    + " full payment instead.", "NO_DEPOSIT");
        }
        if (!deposits.heldIn(shares, req.currency())) {
            throw PosSaleFlowException.rejected("The deposit is in another currency, so it cannot be"
                    + " used on this bill. Give it back and take the full payment.", "NO_DEPOSIT");
        }
        return shares;
    }

    /** The deposit on the sale; a new sale without one is not read again. */
    private BigDecimal depositOn(SalesInvoiceDto invoice, BigDecimal expected) {
        return expected.signum() == 0 ? expected : invoices.listPayments(invoice.uid()).stream()
                .filter(p -> p.tenderType() == TenderType.DEPOSIT)
                .map(SalesInvoicePaymentDto::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * The order priced as it would be paid, and the per-line discounts that achieve it.
     * {@code undiscounted} and {@code discount} are about the food; {@code priced} also has the
     * {@code extras} the server adds (ADR-0085 A-3).
     */
    private record Discounted(RestaurantBillCalculator.Priced priced,
                              List<RestaurantBillCalculator.Item> items,
                              BigDecimal undiscounted, BigDecimal discount,
                              List<BillExtra> extras) {
        BigDecimal amountOf(PriceSource kind) {
            return RestaurantCharges.amountOf(extras, kind);
        }
    }

    /** Adds the service charge and delivery fee to the priced food; none leaves it untouched. */
    private Discounted withExtras(RestaurantOrder order, Long customerId, String currency,
                                  RestaurantBillCalculator.Priced food,
                                  List<RestaurantBillCalculator.Item> items,
                                  BigDecimal undiscounted) {
        var extras = charges.forOrder(order, currency, food.gross());
        var priced = extras.isEmpty() ? food
                : calculator.price(order.getCompanyId(), order.getBranchId(), customerId, currency,
                        items, extras);
        return new Discounted(priced, items, undiscounted, undiscounted.subtract(food.gross()),
                extras);
    }

    private BigDecimal servicePercent(RestaurantOrder order) {
        return RestaurantCharges.percentFor(order,
                charges.settingsOf(order.getCompanyId(), order.getBranchId()));
    }

    private Discounted priceWithDiscount(RestaurantOrder order, List<RestaurantOrderLine> active,
                                         Long customerId, String currency,
                                         BigDecimal percent, BigDecimal amount) {
        var items = combine(active, offers.runningOffers(order.getCompanyId(), order.getBranchId(),
                customerId, currency,
                active.stream().map(RestaurantOrderLine::getProductId)
                        .collect(java.util.stream.Collectors.toSet()),
                active.stream().map(RestaurantOrderLine::getCreatedAt)
                        .min(Instant::compareTo).orElseGet(Instant::now)));
        var base = calculator.price(order.getCompanyId(), order.getBranchId(), customerId,
                currency, items);
        BigDecimal target = RestaurantDiscount.target(base.gross(), percent, amount);
        if (target.signum() == 0) {
            return withExtras(order, customerId, currency, base, items, base.gross());
        }
        List<BigDecimal> perLine = new ArrayList<>(
                RestaurantDiscount.spread(base.lines(), base.gross(), target));
        BigDecimal wanted = base.gross().subtract(target);
        List<RestaurantBillCalculator.Item> withDiscount = null;
        RestaurantBillCalculator.Priced priced = null;
        // VAT is rounded after an exclusive-price discount, so the total can land a unit off:
        // move the last line's discount by the leftover until the total is exact.
        for (int pass = 0; pass < 3; pass++) {
            withDiscount = new ArrayList<>(items.size());
            for (int i = 0; i < items.size(); i++) {
                withDiscount.add(items.get(i).withDiscount(perLine.get(i)));
            }
            priced = calculator.price(order.getCompanyId(), order.getBranchId(), customerId,
                    currency, withDiscount);
            BigDecimal leftover = priced.gross().subtract(wanted);
            int last = RestaurantDiscount.lastWithValue(base.lines());
            if (leftover.signum() == 0 || last < 0) {
                break;
            }
            var line = base.lines().get(last);
            BigDecimal nudge = leftover.multiply(line.raw())
                    .divide(line.gross(), 2, RoundingMode.HALF_UP);
            perLine.set(last, perLine.get(last).add(nudge).max(BigDecimal.ZERO).min(line.raw()));
        }
        return withExtras(order, customerId, currency, priced, withDiscount, base.gross());
    }

    @Override
    @Transactional(readOnly = true)
    public RestaurantQuoteDto quote(
            String uid, QuoteRestaurantOrderRequest req) {
        var order = orders.findByCompanyIdAndUid(scope.companyId(), uid)
                .orElseThrow(() -> NotFoundException.of("RestaurantOrder", uid));
        scope.assertCanActOn(order.getCompanyId(), order.getBranchId());
        if (!order.getStatus().isLive()) {
            throw new IllegalArgumentException("This order is closed.");
        }
        var active = activeLines(order);
        if (active.isEmpty()) {
            throw new IllegalArgumentException("Add at least one item first.");
        }
        Long customerId = req.customerId() != null ? req.customerId() : order.getCustomerId();
        if (req.customerId() != null) {
            requireCustomer(order.getCompanyId(), req.customerId());
        }
        var d = priceWithDiscount(order, active, customerId, req.currency(),
                req.discountPercent(), req.discountAmount());
        BigDecimal deposit = depositHeld(order);
        return new RestaurantQuoteDto(order.getUid(),
                req.currency(), d.undiscounted(), d.discount(), d.priced().net(),
                d.priced().vat(), d.priced().gross(),
                servicePercent(order), d.amountOf(PriceSource.SERVICE_CHARGE),
                order.isServiceChargeRemoved(), d.amountOf(PriceSource.DELIVERY_FEE),
                deposit, leftToPay(d.priced().gross(), deposit), offerSavingOf(d.priced()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<RestaurantPaidOrderDto> listPaid(String branchUid, LocalDate paidOn) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(branchUid);
        var day = paidOn != null ? paidOn : calendar.today(companyId);
        return toDtos(orders
                .findByCompanyIdAndBranchIdAndStatusAndPaidAtGreaterThanEqualAndPaidAtLessThanOrderByPaidAtDesc(
                        companyId, branchId, RestaurantOrderStatus.PAID,
                        calendar.startOfDay(companyId, day),
                        calendar.endOfDayExclusive(companyId, day)))
                .stream()
                .map(o -> {
                    var invoice = o.salesInvoiceUid() == null ? null
                            : invoices.getByUid(o.salesInvoiceUid());
                    return new RestaurantPaidOrderDto(o,
                            invoice == null ? null : invoice.invoiceNumber(),
                            invoice == null ? null : invoice.grossTotalAmount());
                })
                .toList();
    }

    private static PosSaleFlowException priceChanged() {
        return PosSaleFlowException.rejected(
                "Prices have changed since the bill was printed. Print the bill again and show the "
                        + "customer the new total.",
                "PRICE_CHANGED");
    }

    private static String saleNote(RestaurantOrder order) {
        String kind = switch (order.getOrderType()) {
            case TAKEAWAY -> "Takeaway";
            case DELIVERY -> "Delivery";
            case DINE_IN -> "Restaurant";
        };
        return kind + " · " + order.getOrderNumber();
    }

    // -------------------------------------------------------------------------
    // Routing and slips
    // -------------------------------------------------------------------------

    /**
     * Slip order: by course, items in line order, each followed by its own add-ons. An add-on whose
     * item is not on this slip (it went to another station) closes the list.
     */
    private static List<RestaurantOrderLine> slipOrder(List<RestaurantOrderLine> group) {
        Map<Long, List<RestaurantOrderLine>> childrenByParent = new HashMap<>();
        Set<Long> ids = new HashSet<>();
        group.forEach(l -> ids.add(l.getId()));
        List<RestaurantOrderLine> items = new ArrayList<>();
        List<RestaurantOrderLine> orphans = new ArrayList<>();
        for (var l : group) {
            if (!l.isChild()) {
                items.add(l);
            } else if (ids.contains(l.getParentLineId())) {
                childrenByParent.computeIfAbsent(l.getParentLineId(), k -> new ArrayList<>()).add(l);
            } else {
                orphans.add(l);
            }
        }
        items.sort(Comparator.comparing((RestaurantOrderLine l) -> l.getCourse() == null ? 1 : l.getCourse())
                .thenComparing(RestaurantOrderLine::getLineNo));
        List<RestaurantOrderLine> out = new ArrayList<>();
        for (var item : items) {
            out.add(item);
            out.addAll(childrenByParent.getOrDefault(item.getId(), List.of()));
        }
        out.addAll(orphans);
        return out;
    }

    /** One slip per station that has items in {@code group}; items without a station get none. */
    private List<PrepSlipDto> slipsFor(PrepSlipKind kind, RestaurantOrder order,
                                       List<RestaurantOrderLine> group, int round, boolean reprint,
                                       String byName, Instant at, Map<Long, Product> productCache) {
        Map<Long, List<RestaurantOrderLine>> byStation = new LinkedHashMap<>();
        for (var l : group) {
            if (l.getPrepStationId() != null) {
                byStation.computeIfAbsent(l.getPrepStationId(), k -> new ArrayList<>()).add(l);
            }
        }
        if (byStation.isEmpty()) {
            return List.of();
        }
        Map<Long, PrepStation> stationById = stations
                .findByCompanyIdAndIdIn(order.getCompanyId(), byStation.keySet()).stream()
                .collect(Collectors.toMap(PrepStation::getId, Function.identity()));
        Map<Long, UnitOfMeasure> unitCache = new HashMap<>();
        String tableName = tableName(order);
        RestaurantDeliveryDto delivery = order.getOrderType() == RestaurantOrderType.DELIVERY
                ? deliveries.byOrder(order.getCompanyId(), List.of(order.getId())).get(order.getId())
                : null;
        List<PrepSlipDto> slips = new ArrayList<>();
        for (var e : byStation.entrySet()) {
            PrepStation s = stationById.get(e.getKey());
            if (s == null) {
                continue;
            }
            var ordered = slipOrder(e.getValue());
            var slipLines = ordered.stream().map(l -> {
                Product p = product(order.getCompanyId(), l.getProductId(), productCache);
                UnitOfMeasure u = unit(order.getCompanyId(), l.getUnitId(), unitCache);
                return new PrepSlipDto.Line(p == null ? "Item" : p.getName(),
                        u == null ? null : u.getName(), l.getQuantity(), l.getNote(),
                        kind == PrepSlipKind.VOID ? l.getVoidReason() : null,
                        l.isChild(), l.getCourse() == null ? 1 : l.getCourse());
            }).toList();
            slips.add(new PrepSlipDto(kind, s.getUid(), s.getName(), s.getPrinterHost(),
                    s.getPrinterPort(), order.getOrderNumber(), order.getOrderType(), tableName,
                    order.getGuestCount(), round, reprint, byName, at, slipLines,
                    ordered.stream().map(RestaurantOrderLine::getUid).toList(),
                    delivery == null ? null : order.getCustomerName(),
                    delivery == null ? null
                            : new PrepSlipDto.Delivery(delivery.phone(), delivery.address())));
        }
        return slips;
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /** Loads and locks the order (company-scoped), then proves the caller may act on its branch. */
    private RestaurantOrder lock(String uid) {
        var order = orders.findByCompanyIdAndUidForUpdate(scope.companyId(), uid)
                .orElseThrow(() -> NotFoundException.of("RestaurantOrder", uid));
        scope.assertCanActOn(order.getCompanyId(), order.getBranchId());
        return order;
    }

    /** {@link #lock} for a change: the order must still be on the floor. */
    private RestaurantOrder lockLive(String uid) {
        var order = lock(uid);
        if (order.getStatus() == RestaurantOrderStatus.PAID) {
            throw new IllegalStateException("This order has already been paid.");
        }
        if (order.getStatus() == RestaurantOrderStatus.CANCELLED) {
            throw new IllegalStateException("This order was cancelled.");
        }
        return order;
    }

    private RestaurantOrderLine requireLine(RestaurantOrder order, String lineUid) {
        return lines.findByRestaurantOrderIdAndUid(order.getId(), lineUid)
                .orElseThrow(() -> NotFoundException.of("RestaurantOrderLine", lineUid));
    }

    private RestaurantTable requireTable(Long companyId, Long branchId, String tableUid,
                                         boolean mustBeActive) {
        var table = tables.findByCompanyIdAndUid(companyId, tableUid)
                .orElseThrow(() -> NotFoundException.of("RestaurantTable", tableUid));
        if (!table.getBranchId().equals(branchId)) {
            throw new IllegalArgumentException("That table belongs to another branch.");
        }
        if (mustBeActive && table.getStatus() != MasterStatus.ACTIVE) {
            throw new IllegalArgumentException("Table " + table.getName() + " is not in use.");
        }
        return table;
    }

    private void requireCustomer(Long companyId, Long customerId) {
        customers.findByCompanyIdAndId(companyId, customerId)
                .orElseThrow(() -> new NotFoundException("This customer was not found."));
    }

    private List<RestaurantOrderLine> activeLines(RestaurantOrder order) {
        return lines.findByRestaurantOrderIdOrderByLineNoAsc(order.getId()).stream()
                .filter(l -> !l.isVoided())
                .toList();
    }

    /**
     * Combines identical items (same product, same unit) across rounds into one line, in first-seen
     * order. The bill and the sale use exactly this list, so they price the same lines.
     */
    /**
     * One line per item and unit, except that items ordered while different offers were running
     * stay apart, so a bill does not change when a happy hour ends (ADR-0086).
     */
    private static List<RestaurantBillCalculator.Item> combine(
            List<RestaurantOrderLine> active, java.util.function.Function<Instant, String> offers) {
        Map<String, RestaurantBillCalculator.Item> byKey = new LinkedHashMap<>();
        for (var l : active) {
            String key = l.getProductId() + "|" + l.getUnitId() + "|" + offers.apply(l.getCreatedAt());
            var prev = byKey.get(key);
            byKey.put(key, new RestaurantBillCalculator.Item(l.getProductId(), l.getUnitId(),
                    prev == null ? l.getQuantity() : prev.quantity().add(l.getQuantity()), null,
                    prev == null ? l.getCreatedAt() : prev.orderedAt()));
        }
        return new ArrayList<>(byKey.values());
    }

    /** The printed bill less the deposit held; null while none stands, 0 once the order is closed. */
    private static BigDecimal amountDue(RestaurantOrder order, BigDecimal deposit) {
        return switch (order.getStatus()) {
            case OPEN -> null;
            case BILLED -> leftToPay(order.getBilledTotalAmount(), deposit);
            case PAID, CANCELLED -> BigDecimal.ZERO;
        };
    }

    private void touch(RestaurantOrder order) {
        order.setUpdatedAt(Instant.now());
        order.setUpdatedBy(scope.actorId());
    }

    private Product product(Long companyId, Long id, Map<Long, Product> cache) {
        return cache.computeIfAbsent(id, k -> products.findByCompanyIdAndId(companyId, k).orElse(null));
    }

    private UnitOfMeasure unit(Long companyId, Long id, Map<Long, UnitOfMeasure> cache) {
        return cache.computeIfAbsent(id, k -> units.findByCompanyIdAndId(companyId, k).orElse(null));
    }

    private String tableName(RestaurantOrder order) {
        if (order.getRestaurantTableId() == null) {
            return null;
        }
        return tables.findByCompanyIdAndIdIn(order.getCompanyId(), List.of(order.getRestaurantTableId()))
                .stream().findFirst().map(RestaurantTable::getName).orElse(null);
    }

    private String nameOf(Long userId) {
        if (userId == null) {
            return UNNAMED;
        }
        return userLookup.displayNamesByIds(Set.of(userId)).getOrDefault(userId, UNNAMED);
    }

    /**
     * What an auditor needs about an unsent item taken off (or cut down on) an order: which item,
     * at what list price, on which order, and whether a bill had already been printed with it.
     */
    private Map<String, Object> unsentLineDetail(String outcome, RestaurantOrder order,
                                                 RestaurantOrderLine line, boolean wasBilled) {
        Long companyId = order.getCompanyId();
        Product p = products.findByCompanyIdAndId(companyId, line.getProductId()).orElse(null);
        BigDecimal price = calculator.listUnitPriceOrNull(companyId, order.getBranchId(),
                line.getProductId(), line.getUnitId());
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("outcome", outcome);
        d.put("orderNumber", order.getOrderNumber() == null ? "" : order.getOrderNumber());
        d.put("lineUid", line.getUid());
        d.put("productId", String.valueOf(line.getProductId()));
        d.put("productCode", p == null || p.getCode() == null ? "" : p.getCode());
        d.put("productName", p == null ? "" : p.getName());
        d.put("unitPrice", price == null ? "" : price.toPlainString());
        d.put("wasBilled", String.valueOf(wasBilled));
        int prints = order.getBillPrintCount() == null ? 0 : order.getBillPrintCount();
        d.put("billPrintCount", String.valueOf(prints));
        return d;
    }

    private static Map<String, Object> voidDetail(String outcome, String lineUid, BigDecimal qty,
                                                  String reason, Long authorisedBy) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("outcome", outcome);
        d.put("lineUid", lineUid);
        d.put("quantity", qty.toPlainString());
        d.put("reason", reason);
        d.put("authorisedBy", authorisedBy == null ? "" : String.valueOf(authorisedBy));
        return d;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    // -------------------------------------------------------------------------
    // Mapping
    // -------------------------------------------------------------------------

    private RestaurantOrderDto toDto(RestaurantOrder order) {
        return toDtos(List.of(order)).get(0);
    }

    /** Maps a page of orders with one read each for lines, tables, stations and names. */
    private List<RestaurantOrderDto> toDtos(List<RestaurantOrder> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Long companyId = list.get(0).getCompanyId();
        Set<Long> held = paymentHeld(list);
        var orderIds = list.stream().map(RestaurantOrder::getId).toList();
        Map<Long, List<RestaurantOrderLine>> linesByOrder = lines
                .findByRestaurantOrderIdInOrderByLineNoAsc(orderIds).stream()
                .collect(Collectors.groupingBy(RestaurantOrderLine::getRestaurantOrderId));

        Set<Long> tableIds = list.stream().map(RestaurantOrder::getRestaurantTableId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, RestaurantTable> tableById = tableIds.isEmpty() ? Map.of()
                : tables.findByCompanyIdAndIdIn(companyId, tableIds).stream()
                        .collect(Collectors.toMap(RestaurantTable::getId, Function.identity()));

        Set<Long> stationIds = linesByOrder.values().stream().flatMap(List::stream)
                .map(RestaurantOrderLine::getPrepStationId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, PrepStation> stationById = stationIds.isEmpty() ? Map.of()
                : stations.findByCompanyIdAndIdIn(companyId, stationIds).stream()
                        .collect(Collectors.toMap(PrepStation::getId, Function.identity()));

        Set<Long> userIds = new HashSet<>();
        list.forEach(o -> {
            userIds.add(o.getOpenedBy());
            userIds.add(o.currentWaiter());
        });
        Map<Long, String> names = userLookup.displayNamesByIds(userIds);
        Map<Long, String> userUids = userLookup.uidsByIds(userIds);
        Map<Long, RestaurantDeliveryDto> deliveryByOrder = deliveries.byOrder(companyId, list.stream()
                .filter(o -> o.getOrderType() == RestaurantOrderType.DELIVERY)
                .map(RestaurantOrder::getId).toList());

        Map<Long, BigDecimal> depositByOrder = deposits.heldByOrder(companyId, list.stream()
                .filter(o -> o.getStatus().isLive()).map(RestaurantOrder::getId).toList());

        // One read per branch on the page; an empty Optional means that branch has no settings.
        Map<Long, Optional<RestaurantSettings>> settingsByBranch = new HashMap<>();

        Map<Long, Product> productCache = new HashMap<>();
        Map<Long, UnitOfMeasure> unitCache = new HashMap<>();
        List<RestaurantOrderDto> out = new ArrayList<>(list.size());
        for (var o : list) {
            var orderLines = linesByOrder.getOrDefault(o.getId(), List.of());
            Map<Long, String> uidById = orderLines.stream()
                    .collect(Collectors.toMap(RestaurantOrderLine::getId, RestaurantOrderLine::getUid));
            var lineDtos = orderLines.stream().map(l -> {
                Product p = product(companyId, l.getProductId(), productCache);
                UnitOfMeasure u = unit(companyId, l.getUnitId(), unitCache);
                PrepStation s = l.getPrepStationId() == null ? null : stationById.get(l.getPrepStationId());
                return new RestaurantOrderLineDto(l.getId(), l.getUid(), l.getLineNo(),
                        l.getProductId(), p == null ? null : p.getUid(),
                        p == null ? null : p.getCode(), p == null ? "Item" : p.getName(),
                        l.getUnitId(), u == null ? null : u.getName(),
                        l.getQuantity(), l.getNote(), l.getStatus(), l.getFireRound(),
                        s == null ? null : s.getUid(), s == null ? null : s.getName(),
                        l.getSentAt(), l.getVoidedAt(), l.getVoidReason(),
                        l.getParentLineId() == null ? null : uidById.get(l.getParentLineId()),
                        l.getCourse(), l.isHeld(), l.getReadyAt());
            }).toList();
            int pending = (int) orderLines.stream()
                    .filter(l -> l.isPending() && !l.isHeld() && !l.isChild()).count();
            RestaurantTable t = o.getRestaurantTableId() == null ? null : tableById.get(o.getRestaurantTableId());
            RestaurantDeliveryDto delivery = deliveryByOrder.get(o.getId());
            out.add(new RestaurantOrderDto(o.getId(), o.getUid(), o.getBranchId(), o.getOrderNumber(),
                    o.getOrderType(), o.getStatus(),
                    t == null ? null : t.getUid(), t == null ? null : t.getName(),
                    o.getGuestCount(), o.getCustomerId(), o.getOpenedBy(),
                    names.getOrDefault(o.getOpenedBy(), UNNAMED), o.getOpenedAt(),
                    o.getBilledAt(), o.getBilledTotalAmount(), o.getBillPrintCount(),
                    o.getPaidAt(), o.getSalesInvoiceUid(), o.getCancelledAt(), o.getCancelReason(),
                    o.getNotes(), pending, lineDtos,
                    userUids.get(o.currentWaiter()),
                    names.getOrDefault(o.currentWaiter(), UNNAMED), o.getServedSince(),
                    o.getCustomerName(),
                    o.getStatus().isLive()
                            ? RestaurantCharges.percentFor(o, settingsByBranch.computeIfAbsent(
                                    o.getBranchId(), b -> Optional.ofNullable(
                                            charges.settingsOf(companyId, b))).orElse(null))
                            : BigDecimal.ZERO,
                    o.getStatus() == RestaurantOrderStatus.PAID && o.getServiceChargeAmount() == null
                            ? BigDecimal.ZERO : o.getServiceChargeAmount(),
                    o.isServiceChargeRemoved(),
                    delivery == null ? BigDecimal.ZERO : delivery.feeAmount(),
                    depositByOrder.getOrDefault(o.getId(), BigDecimal.ZERO),
                    amountDue(o, depositByOrder.getOrDefault(o.getId(), BigDecimal.ZERO)), delivery,
                    o.isOpenedOffline(), o.isOpenedOffline() ? o.offlineNumber() : null,
                    held.contains(o.getId())));
        }
        return out;
    }
}
