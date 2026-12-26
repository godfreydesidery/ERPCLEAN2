package com.erp.modules.stock.service;

import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.stock.domain.dto.BatchChoice;
import com.erp.modules.stock.domain.dto.KitchenBatchDto;
import com.erp.modules.stock.domain.dto.KitchenBatchPreviewDto;
import com.erp.modules.stock.domain.dto.KitchenBatchRequest;
import com.erp.modules.stock.domain.entity.KitchenBatch;
import com.erp.modules.stock.domain.entity.KitchenBatchLine;
import com.erp.modules.stock.domain.entity.StockBatch;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.repository.KitchenBatchRepository;
import com.erp.modules.stock.repository.StockBatchRepository;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class KitchenBatchServiceImpl implements KitchenBatchService {

    static final String PERM_CREATE = "STOCK.WRITEOFF.CREATE";
    static final String PERM_REVERSE = "STOCK.WRITEOFF.APPROVE";
    static final String DOCUMENT_TYPE = "KITCHEN_BATCH";
    private static final int QTY_SCALE = 6;

    private final KitchenBatchRepository kitchenBatches;
    private final StockLocationRepository locations;
    private final StockOnHandRepository onHands;
    private final StockBatchRepository lots;
    private final BranchRepository branches;
    private final ProductService products;
    private final RecipeExplosionResolver recipes;
    private final LocationResolver locationResolver;
    private final WarehouseNumberGenerator numbers;
    private final StockPostingService posting;
    private final KitchenBatchValuation costs;
    private final InventoryValuationService valuation;
    private final KitchenBatchReadQuery read;
    private final ScopeGuard scopeGuard;
    private final BranchReadGuard branchGuard;
    private final PermissionResolver permissions;
    private final AuditService audit;
    private final CompanyCalendar calendar;

    public KitchenBatchServiceImpl(KitchenBatchRepository kitchenBatches,
                                   StockLocationRepository locations,
                                   StockOnHandRepository onHands, StockBatchRepository lots,
                                   BranchRepository branches, ProductService products,
                                   RecipeExplosionResolver recipes,
                                   LocationResolver locationResolver,
                                   WarehouseNumberGenerator numbers, StockPostingService posting,
                                   KitchenBatchValuation costs, InventoryValuationService valuation,
                                   KitchenBatchReadQuery read, ScopeGuard scopeGuard,
                                   BranchReadGuard branchGuard, PermissionResolver permissions,
                                   AuditService audit, CompanyCalendar calendar) {
        this.kitchenBatches = kitchenBatches;
        this.locations = locations;
        this.onHands = onHands;
        this.lots = lots;
        this.branches = branches;
        this.products = products;
        this.recipes = recipes;
        this.locationResolver = locationResolver;
        this.numbers = numbers;
        this.posting = posting;
        this.costs = costs;
        this.valuation = valuation;
        this.read = read;
        this.scopeGuard = scopeGuard;
        this.branchGuard = branchGuard;
        this.permissions = permissions;
        this.audit = audit;
        this.calendar = calendar;
    }

    /** Where the batch is made. */
    private record Place(Long branchId, StockLocation location) {
    }

    /** One ingredient: what the recipe says and what was used. */
    private record Ingredient(ProductDto product, BigDecimal planned, BigDecimal used) {
    }

    @Override
    public KitchenBatchDto create(KitchenBatchRequest request) {
        RequestContext.Principal principal = principal();
        Long companyId = principal.companyId();
        Place place = place(principal, request.branchUid(), request.locationUid(), PERM_CREATE);
        ProductDto product = madeInBatches(companyId, request.productUid());
        BigDecimal quantity = scaled(request.quantity());
        String key = clean(request.idempotencyKey());

        Optional<KitchenBatch> earlier = alreadyMade(companyId, key, product, quantity, place);
        if (earlier.isPresent()) {
            return read.get(companyId, earlier.get().getId());
        }
        // Waits for a twin of this request; what it made is then visible.
        read.lockBatches(companyId);
        earlier = alreadyMade(companyId, key, product, quantity, place);
        if (earlier.isPresent()) {
            return read.get(companyId, earlier.get().getId());
        }

        List<Ingredient> ingredients = ingredients(companyId, product, quantity, request.lines());
        String number = numbers.nextKitchenBatch(companyId);
        LocalDate expiry = request.expiryDate();
        String lot = lotNumber(companyId, product, request, number, expiry);
        Map<Long, StockOnHand> rows = lockRows(companyId, place, ingredients, product.id());
        assertEnough(ingredients, rows, place);
        assertLotMatches(companyId, place, product, lot, expiry);

        KitchenBatch batch = new KitchenBatch(companyId, place.branchId(), place.location().getId(),
                number, product.id(), quantity, lot, expiry, clean(request.note()), key,
                principal.userId());
        short lineNo = 1;
        for (Ingredient i : ingredients) {
            batch.addLine(new KitchenBatchLine(lineNo++, i.product().id(), i.planned(), i.used()));
        }
        kitchenBatches.saveAndFlush(batch);

        Instant now = Instant.now();
        BigDecimal total = BigDecimal.ZERO;
        for (KitchenBatchLine line : batch.getLines()) {
            KitchenBatchValuation.Cost cost = costs.take(rows.get(line.getProductId()),
                    line.getQuantity());
            String movement = posting.post(companyId, batch.getBranchId(), batch.getLocationId(),
                    line.getProductId(), line.getQuantity().negate(), MovementType.PRODUCTION_ISSUE,
                    null, DOCUMENT_TYPE, batch.getUid(), null, "Batch " + number, now,
                    principal.userId(), cost.unitCost(),
                    cost.value() == null ? null : cost.value().negate());
            line.posted(movement, cost.unitCost(), cost.value());
            if (cost.value() != null) {
                total = total.add(cost.value());
            }
        }
        costs.receive(rows.get(product.id()), quantity, total);
        String movement = posting.post(companyId, batch.getBranchId(), batch.getLocationId(),
                product.id(), quantity, MovementType.PRODUCTION_RECEIPT, null, DOCUMENT_TYPE,
                batch.getUid(), null, "Batch " + number, now, principal.userId(),
                total.divide(quantity, 4, RoundingMode.HALF_UP), total, null, null, null, null,
                lot == null ? BatchChoice.NO_BATCH : new BatchChoice(lot, null, expiry));
        batch.received(movement, total);
        return done(batch, AuditActions.KITCHEN_BATCH_CREATE, Map.of(
                "product", product.code() == null ? product.name() : product.code(),
                "quantity", quantity.stripTrailingZeros().toPlainString()));
    }

    @Override
    public KitchenBatchDto reverse(String uid, String reason) {
        RequestContext.Principal principal = principal();
        KitchenBatch batch = kitchenBatches.findByCompanyIdAndUid(principal.companyId(), uid)
                .orElseThrow(() -> new NotFoundException("That batch was not found."));
        assertAllowedAt(principal, batch.getBranchId(), PERM_REVERSE);
        batch.reverse(principal.userId(), reason.trim());

        Map<Long, StockOnHand> rows = new TreeMap<>();
        batch.getLines().forEach(l -> rows.put(l.getProductId(), null));
        rows.put(batch.getProductId(), null);
        rows.replaceAll((productId, none) -> lockRow(batch.getCompanyId(), batch.getBranchId(),
                batch.getLocationId(), productId));
        assertNoneUsed(batch, rows.get(batch.getProductId()));

        Instant now = Instant.now();
        String note = "Batch " + batch.getNumber() + " reversed";
        valuation.reverseReceipt(batch.getCompanyId(), batch.getBranchId(), batch.getLocationId(),
                batch.getProductId(), batch.getQuantity(), batch.getTotalCost());
        // A receipt of less than nothing: the movement type of a reversed production receipt is longer
        // than its column, so it cannot be stored.
        posting.post(batch.getCompanyId(), batch.getBranchId(), batch.getLocationId(),
                batch.getProductId(), batch.getQuantity().negate(),
                MovementType.PRODUCTION_RECEIPT, null, DOCUMENT_TYPE, batch.getUid(), null,
                note, now, principal.userId(), batch.getUnitCost(), batch.getTotalCost().negate(),
                null, null, null, null, batch.getLotNumber() == null ? BatchChoice.NO_BATCH
                        : BatchChoice.of(batch.getLotNumber()));
        for (KitchenBatchLine line : batch.getLines()) {
            costs.putBack(rows.get(line.getProductId()), line.getValue());
            // No batch named: the ledger puts the units back where this document took them from.
            posting.post(batch.getCompanyId(), batch.getBranchId(), batch.getLocationId(),
                    line.getProductId(), line.getQuantity(),
                    MovementType.PRODUCTION_ISSUE_REVERSAL, null, DOCUMENT_TYPE, batch.getUid(),
                    null, note, now, principal.userId(), line.getUnitCost(), line.getValue());
        }
        return done(batch, AuditActions.KITCHEN_BATCH_REVERSE, Map.of("reason", reason.trim()));
    }

    @Override
    @Transactional(readOnly = true)
    public KitchenBatchPreviewDto preview(String productUid, BigDecimal quantity, String branchUid,
                                          String locationUid) {
        RequestContext.Principal principal = principal();
        if (quantity == null || scaled(quantity).signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero.");
        }
        Place place = place(principal, branchUid, locationUid, PERM_CREATE);
        ProductDto product = madeInBatches(principal.companyId(), productUid);
        List<KitchenBatchPreviewDto.Line> lines = new ArrayList<>();
        for (Ingredient i : ingredients(principal.companyId(), product, scaled(quantity), null)) {
            BigDecimal held = onHands.findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                            principal.companyId(), place.branchId(), place.location().getId(),
                            i.product().id())
                    .map(StockOnHand::getQuantity).orElse(BigDecimal.ZERO);
            lines.add(new KitchenBatchPreviewDto.Line(i.product().uid(), i.product().name(),
                    i.product().baseUnitName(), i.used(), held,
                    i.used().subtract(held.max(BigDecimal.ZERO)).max(BigDecimal.ZERO)));
        }
        return new KitchenBatchPreviewDto(product.uid(), product.name(), product.baseUnitName(),
                scaled(quantity), place.location().getUid(), place.location().getName(), lines);
    }

    // ---- what goes in -----------------------------------------------------------------------

    private ProductDto madeInBatches(Long companyId, String productUid) {
        ProductDto product = product(companyId, productUid);
        if (!product.madeInBatches() || !product.stockable()) {
            throw new IllegalArgumentException(product.name()
                    + " is not made in batches. Turn that on for the item first.");
        }
        assertNoSerials(product);
        return product;
    }

    private ProductDto product(Long companyId, String uid) {
        ProductDto product = products.getByUid(uid);
        if (!companyId.equals(product.companyId())) {
            throw new NotFoundException("That product was not found.");
        }
        return product;
    }

    private static void assertNoSerials(ProductDto product) {
        if (product.serialTracked()) {
            throw new IllegalArgumentException(product.name() + " is tracked by serial number, so it "
                    + "cannot be made or used in a batch.");
        }
    }

    private List<Ingredient> ingredients(Long companyId, ProductDto product, BigDecimal quantity,
                                         List<KitchenBatchRequest.Line> asked) {
        Map<Long, BigDecimal> planned = new LinkedHashMap<>();
        recipes.explode(product.uid(), quantity).forEach(l ->
                planned.merge(l.productId(), l.quantity().abs(), BigDecimal::add));
        planned.replaceAll((id, q) -> scaled(q));

        List<Ingredient> out = new ArrayList<>();
        if (asked == null || asked.isEmpty()) {
            planned.forEach((id, q) -> {
                if (q.signum() > 0) {
                    ProductDto part = products.getById(id);
                    assertNoSerials(part);
                    out.add(new Ingredient(part, q, q));
                }
            });
        } else {
            java.util.Set<Long> seen = new java.util.HashSet<>();
            for (KitchenBatchRequest.Line line : asked) {
                ProductDto part = product(companyId, line.productUid());
                if (!seen.add(part.id())) {
                    throw new IllegalArgumentException(part.name() + " is listed twice.");
                }
                if (part.id().equals(product.id())) {
                    throw new IllegalArgumentException(
                            product.name() + " cannot be an ingredient of itself.");
                }
                if (!part.stockable()) {
                    throw new IllegalArgumentException(part.name() + " is not a stock item.");
                }
                assertNoSerials(part);
                BigDecimal used = scaled(line.quantity());
                if (used.signum() > 0) {
                    out.add(new Ingredient(part, planned.getOrDefault(part.id(), BigDecimal.ZERO),
                            used));
                }
            }
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException(
                    "A batch needs at least one ingredient that is kept in stock.");
        }
        return out;
    }

    private static void assertEnough(List<Ingredient> ingredients, Map<Long, StockOnHand> rows,
                                     Place place) {
        List<String> missing = new ArrayList<>();
        for (Ingredient i : ingredients) {
            BigDecimal held = rows.get(i.product().id()).getQuantity();
            if (held.compareTo(i.used()) < 0) {
                missing.add(i.product().name() + " (needs " + plain(i.used()) + ", has "
                        + plain(held.max(BigDecimal.ZERO)) + ")");
            }
        }
        if (!missing.isEmpty()) {
            throw new ConflictException("Not enough stock at " + place.location().getName() + ": "
                    + String.join(", ", missing) + ".");
        }
    }

    // ---- the batch's lot --------------------------------------------------------------------

    private String lotNumber(Long companyId, ProductDto product, KitchenBatchRequest request,
                             String number, LocalDate expiry) {
        if (product.expiryTracked() && expiry == null) {
            throw new IllegalArgumentException("Give the expiry date of this batch.");
        }
        if (expiry != null && expiry.isBefore(calendar.today(companyId))) {
            throw new IllegalArgumentException("The expiry date has already passed.");
        }
        String given = clean(request.lotNumber());
        if (given != null) {
            return given;
        }
        return product.lotTracked() || product.expiryTracked() || expiry != null ? number : null;
    }

    /** One lot has one expiry date: adding to a lot with another date would hide this one. */
    private void assertLotMatches(Long companyId, Place place, ProductDto product, String lot,
                                  LocalDate expiry) {
        if (lot == null) {
            return;
        }
        lots.findByCompanyIdAndBranchIdAndLocationIdAndProductIdAndLotNumber(companyId,
                        place.branchId(), place.location().getId(), product.id(), lot)
                .filter(b -> !java.util.Objects.equals(b.getExpiryDate(), expiry))
                .ifPresent(b -> {
                    throw new ConflictException("Batch " + lot + " of " + product.name()
                            + " is already here with another expiry date. Use another batch number.");
                });
    }

    /**
     * First in, first out: what came in after the batch does not count as the batch. Sale returns do
     * count, because they bring back what was sold from it.
     */
    private void assertNoneUsed(KitchenBatch batch, StockOnHand row) {
        BigDecimal left = row.getQuantity().subtract(read.receivedSince(batch));
        BigDecimal lotLeft = batch.getLotNumber() == null ? left
                : lots.findByCompanyIdAndBranchIdAndLocationIdAndProductIdAndLotNumber(
                                batch.getCompanyId(), batch.getBranchId(), batch.getLocationId(),
                                batch.getProductId(), batch.getLotNumber())
                        .map(StockBatch::getQtyOnHand).orElse(BigDecimal.ZERO);
        if (left.min(lotLeft).compareTo(batch.getQuantity()) < 0) {
            throw new ConflictException(
                    "Some of this batch has already been used, so it cannot be reversed.");
        }
    }

    // ---- rows, places and people ------------------------------------------------------------

    /** Locked in product order, so two batches sharing ingredients cannot deadlock. */
    private Map<Long, StockOnHand> lockRows(Long companyId, Place place,
                                            List<Ingredient> ingredients, Long productId) {
        Map<Long, StockOnHand> rows = new TreeMap<>();
        ingredients.forEach(i -> rows.put(i.product().id(), null));
        rows.put(productId, null);
        rows.replaceAll((id, none) ->
                lockRow(companyId, place.branchId(), place.location().getId(), id));
        return rows;
    }

    private StockOnHand lockRow(Long companyId, Long branchId, Long locationId, Long productId) {
        return onHands.lockByCompanyBranchLocationProduct(companyId, branchId, locationId, productId)
                .orElseGet(() -> onHands.saveAndFlush(
                        new StockOnHand(companyId, branchId, locationId, productId)));
    }

    private Optional<KitchenBatch> alreadyMade(Long companyId, String key, ProductDto product,
                                               BigDecimal quantity, Place place) {
        if (key == null) {
            return Optional.empty();
        }
        Optional<KitchenBatch> found =
                kitchenBatches.findByCompanyIdAndIdempotencyKey(companyId, key);
        found.filter(b -> !b.getProductId().equals(product.id())
                        || b.getQuantity().compareTo(quantity) != 0
                        || !b.getLocationId().equals(place.location().getId()))
                .ifPresent(b -> {
                    throw new ConflictException("This request was already used for batch "
                            + b.getNumber() + ". Start a new batch.");
                });
        return found;
    }

    private Place place(RequestContext.Principal principal, String branchUid, String locationUid,
                        String permission) {
        Long companyId = principal.companyId();
        Long branchId = principal.branchId();
        if (clean(branchUid) != null) {
            branchId = branches.findByUid(branchUid.trim())
                    .filter(b -> b.getCompany().getId().equals(companyId))
                    .orElseThrow(() -> new NotFoundException("That branch was not found.")).getId();
        }
        StockLocation location;
        if (clean(locationUid) != null) {
            location = locations.findByUid(locationUid.trim())
                    .filter(l -> l.getCompanyId().equals(companyId))
                    .orElseThrow(() -> new NotFoundException("That location was not found."));
            if (clean(branchUid) != null && !location.getBranchId().equals(branchId)) {
                throw new IllegalArgumentException("That location is not in this branch.");
            }
            branchId = location.getBranchId();
        } else {
            if (branchId == null) {
                throw new IllegalArgumentException("Choose a branch.");
            }
            assertAllowedAt(principal, branchId, permission);
            location = locations.findByCompanyIdAndId(companyId,
                            locationResolver.defaultLocationId(companyId, branchId))
                    .orElseThrow(() -> new NotFoundException("That location was not found."));
        }
        assertAllowedAt(principal, branchId, permission);
        if (location.getStatus() != MasterStatus.ACTIVE) {
            throw new IllegalArgumentException("That location is no longer in use.");
        }
        return new Place(branchId, location);
    }

    private RequestContext.Principal principal() {
        RequestContext.Principal principal = RequestContext.get();
        if (principal == null || principal.companyId() == null) {
            throw new ForbiddenException("Select a company first.");
        }
        scopeGuard.assertCanActIn(principal, principal.companyId());
        return principal;
    }

    /** The permission is checked at the batch's branch, not only the one the caller is in. */
    private void assertAllowedAt(RequestContext.Principal p, Long branchId, String permission) {
        branchGuard.readScope(p, p.companyId(), branchId);
        RequestContext.Principal there = new RequestContext.Principal(p.userId(), p.username(),
                p.root(), p.companyId(), branchId, p.ip(), p.organisationId());
        if (!permissions.hasPermission(there, permission, System.currentTimeMillis())) {
            throw ForbiddenException.notPermitted();
        }
    }

    private KitchenBatchDto done(KitchenBatch batch, String action, Map<String, String> detail) {
        Map<String, Object> all = new LinkedHashMap<>(detail);
        all.put("number", batch.getNumber());
        all.put("branchId", String.valueOf(batch.getBranchId()));
        audit.record(AuditEvent.of(action, "kitchen_batches", batch.getId(), batch.getUid())
                .detail(all));
        kitchenBatches.flush();   // the answer is read with SQL
        return read.get(batch.getCompanyId(), batch.getId());
    }

    private static BigDecimal scaled(BigDecimal quantity) {
        return quantity.setScale(QTY_SCALE, RoundingMode.HALF_UP);
    }

    private static String plain(BigDecimal quantity) {
        return quantity.stripTrailingZeros().toPlainString();
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
