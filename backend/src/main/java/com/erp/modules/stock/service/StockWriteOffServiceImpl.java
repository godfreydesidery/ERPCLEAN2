package com.erp.modules.stock.service;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.stock.domain.dto.BatchChoice;
import com.erp.modules.stock.domain.dto.StockWriteOffDto;
import com.erp.modules.stock.domain.dto.StockWriteOffRequest;
import com.erp.modules.stock.domain.dto.WriteOffClaimRequest;
import com.erp.modules.stock.domain.entity.StockBatch;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.entity.StockWriteOff;
import com.erp.modules.stock.domain.entity.StockWriteOffLine;
import com.erp.modules.stock.repository.StockBatchRepository;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.modules.stock.repository.StockWriteOffRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class StockWriteOffServiceImpl implements StockWriteOffService {

    private static final String PERM_CREATE = "STOCK.WRITEOFF.CREATE";
    private static final String PERM_APPROVE = "STOCK.WRITEOFF.APPROVE";
    private static final String DOCUMENT_TYPE = "STOCK_WRITE_OFF";

    private final StockWriteOffRepository writeOffs;
    private final StockLocationRepository locations;
    private final StockBatchRepository batches;
    private final StockOnHandRepository onHands;
    private final ProductService products;
    private final WarehouseNumberGenerator numbers;
    private final AdjustmentPoster adjustments;
    private final StockWriteOffReadQuery read;
    private final ScopeGuard scopeGuard;
    private final BranchReadGuard branchGuard;
    private final PermissionResolver permissions;
    private final AuditService audit;

    public StockWriteOffServiceImpl(StockWriteOffRepository writeOffs,
                                    StockLocationRepository locations,
                                    StockBatchRepository batches,
                                    StockOnHandRepository onHands,
                                    ProductService products,
                                    WarehouseNumberGenerator numbers,
                                    AdjustmentPoster adjustments,
                                    StockWriteOffReadQuery read,
                                    ScopeGuard scopeGuard,
                                    BranchReadGuard branchGuard,
                                    PermissionResolver permissions,
                                    AuditService audit) {
        this.writeOffs = writeOffs;
        this.locations = locations;
        this.batches = batches;
        this.onHands = onHands;
        this.products = products;
        this.numbers = numbers;
        this.adjustments = adjustments;
        this.read = read;
        this.scopeGuard = scopeGuard;
        this.branchGuard = branchGuard;
        this.permissions = permissions;
        this.audit = audit;
    }

    @Override
    public StockWriteOffDto create(StockWriteOffRequest request) {
        RequestContext.Principal principal = principal();
        StockLocation location = location(principal, request.locationUid(), principal.branchId(),
                null);
        StockWriteOff doc = new StockWriteOff(principal.companyId(), location.getBranchId(),
                location.getId(), numbers.nextWriteOff(principal.companyId()), request.reason(),
                clean(request.note()), principal.userId());
        addLines(doc, request.lines());
        writeOffs.saveAndFlush(doc);
        return done(doc, AuditActions.STOCK_WRITEOFF_CREATE, Map.of());
    }

    @Override
    public StockWriteOffDto update(String uid, StockWriteOffRequest request) {
        RequestContext.Principal principal = principal();
        StockWriteOff doc = lock(principal, uid, PERM_CREATE);
        StockLocation location = location(principal, request.locationUid(), doc.getBranchId(),
                doc.getLocationId());
        doc.redraft(location.getBranchId(), location.getId(), request.reason(),
                clean(request.note()), principal.userId());
        writeOffs.flush();   // the old lines go first: line numbers are unique per document
        addLines(doc, request.lines());
        return done(doc, AuditActions.STOCK_WRITEOFF_UPDATE, Map.of());
    }

    @Override
    public StockWriteOffDto submit(String uid) {
        RequestContext.Principal principal = principal();
        StockWriteOff doc = lock(principal, uid, PERM_CREATE);
        doc.submit(principal.userId());
        return done(doc, AuditActions.STOCK_WRITEOFF_SUBMIT, Map.of());
    }

    @Override
    public StockWriteOffDto cancel(String uid) {
        RequestContext.Principal principal = principal();
        StockWriteOff doc = lock(principal, uid, PERM_CREATE);
        doc.cancel(principal.userId());
        return done(doc, AuditActions.STOCK_WRITEOFF_CANCEL, Map.of());
    }

    @Override
    public StockWriteOffDto reject(String uid, String note) {
        RequestContext.Principal principal = principal();
        StockWriteOff doc = lock(principal, uid, PERM_APPROVE);
        doc.reject(principal.userId(), clean(note));
        return done(doc, AuditActions.STOCK_WRITEOFF_REJECT, Map.of());
    }

    @Override
    public StockWriteOffDto approve(String uid, String note) {
        RequestContext.Principal principal = principal();
        StockWriteOff doc = lock(principal, uid, PERM_APPROVE);
        doc.assertMayDecide(principal.userId());
        Map<Long, ProductDto> byId = new LinkedHashMap<>();
        for (StockWriteOffLine line : doc.getLines()) {
            byId.computeIfAbsent(line.getProductId(), id -> {
                ProductDto product = products.getById(id);
                assertCanBeWrittenOff(product);
                return product;
            });
        }
        assertAccountReady(doc);
        Map<Long, String> lots = assertStillInStock(doc);

        // Kitchen lines name no batch: the oldest is used first, after the lines that name theirs.
        boolean kitchen = doc.getReason().isKitchen();
        List<StockWriteOffLine> inOrder = !kitchen ? doc.getLines() : doc.getLines().stream()
                .sorted(java.util.Comparator.comparing(l -> l.getStockBatchId() == null)).toList();
        for (StockWriteOffLine line : inOrder) {
            StockOnHand before = onHand(doc, line.getProductId());
            AdjustmentPoster.Posted posted = adjustments.post(new AdjustmentPoster.Adjustment(
                    doc.getCompanyId(), doc.getBranchId(), doc.getLocationId(), line.getProductId(),
                    byId.get(line.getProductId()).code(), line.getQuantity().negate(),
                    doc.getReason().adjustmentReason(), "Write-off " + doc.getNumber(),
                    principal.userId(), DOCUMENT_TYPE, doc.getUid(), null, null,
                    line.getStockBatchId() == null ? (kitchen ? null : BatchChoice.NO_BATCH)
                            : BatchChoice.of(lots.get(line.getStockBatchId()))), before);
            line.posted(posted.movementUid(), posted.unitCost(), posted.value());
        }
        doc.markPosted(principal.userId(), clean(note));
        return done(doc, AuditActions.STOCK_WRITEOFF_APPROVE,
                Map.of("lines", String.valueOf(doc.getLines().size())));
    }

    @Override
    public StockWriteOffDto claim(String uid, WriteOffClaimRequest request) {
        RequestContext.Principal principal = principal();
        StockWriteOff doc = lock(principal, uid, PERM_CREATE);
        Long supplierId = null;
        if (request.supplierUid() != null && !request.supplierUid().isBlank()) {
            supplierId = read.supplierId(doc.getCompanyId(), request.supplierUid());
            if (supplierId == null) {
                throw new IllegalArgumentException("That supplier was not found.");
            }
        }
        doc.claim(supplierId, request.status(), clean(request.reference()), principal.userId());
        return done(doc, AuditActions.STOCK_WRITEOFF_CLAIM,
                Map.of("claimStatus", request.status().name()));
    }

    private RequestContext.Principal principal() {
        RequestContext.Principal principal = RequestContext.get();
        if (principal == null || principal.companyId() == null) {
            throw new ForbiddenException("Select a company first.");
        }
        scopeGuard.assertCanActIn(principal, principal.companyId());
        return principal;
    }

    private StockWriteOff lock(RequestContext.Principal principal, String uid, String permission) {
        StockWriteOff doc = writeOffs.findByCompanyIdAndUid(principal.companyId(), uid)
                .orElseThrow(() -> new NotFoundException("That write-off was not found."));
        assertAllowedAt(principal, doc.getBranchId(), permission);
        return doc;
    }

    /** The permission is checked at the document's branch, not only the one the caller is in. */
    private void assertAllowedAt(RequestContext.Principal p, Long branchId, String permission) {
        branchGuard.readScope(p, p.companyId(), branchId);
        RequestContext.Principal there = new RequestContext.Principal(p.userId(), p.username(),
                p.root(), p.companyId(), branchId, p.ip(), p.organisationId());
        if (!permissions.hasPermission(there, permission, System.currentTimeMillis())) {
            throw ForbiddenException.notPermitted();
        }
    }

    /** When none is named: the draft's own location, or the branch's default for a new document. */
    private StockLocation location(RequestContext.Principal principal, String uid, Long branchId,
                                   Long currentId) {
        StockLocation location;
        if (uid == null || uid.isBlank()) {
            if (branchId == null) {
                throw new IllegalArgumentException("Choose a branch.");
            }
            assertAllowedAt(principal, branchId, PERM_CREATE);
            Long id = currentId != null ? currentId
                    : locationResolver.defaultLocationId(principal.companyId(), branchId);
            location = locations.findByCompanyIdAndId(principal.companyId(), id)
                    .orElseThrow(() -> new NotFoundException("That location was not found."));
        } else {
            location = locations.findByUid(uid)
                    .filter(l -> l.getCompanyId().equals(principal.companyId()))
                    .orElseThrow(() -> new NotFoundException("That location was not found."));
        }
        if (location.getStatus() != MasterStatus.ACTIVE) {
            throw new IllegalArgumentException("That location is no longer in use.");
        }
        assertAllowedAt(principal, location.getBranchId(), PERM_CREATE);
        return location;
    }

    /** Setter-injected so hand-built services keep compiling. */
    private RecipeExplosionResolver recipes;
    private LocationResolver locationResolver;
    private com.erp.modules.gl.service.RestaurantGlAccounts restaurantAccounts;

    @org.springframework.beans.factory.annotation.Autowired
    void setKitchen(RecipeExplosionResolver recipes, LocationResolver locationResolver,
                    com.erp.modules.gl.service.RestaurantGlAccounts restaurantAccounts) {
        this.recipes = recipes;
        this.locationResolver = locationResolver;
        this.restaurantAccounts = restaurantAccounts;
    }

    /** The account the journal needs; made the first time a company wastes food (ADR-0085). */
    private void assertAccountReady(StockWriteOff doc) {
        if (!doc.getReason().isKitchen()) {
            return;
        }
        boolean waste = doc.getReason() == com.erp.modules.stock.domain.enums.WriteOffReason.WASTE;
        if (!restaurantAccounts.ensure(doc.getCompanyId(), waste
                ? com.erp.modules.gl.domain.enums.GlConfigKey.FOOD_WASTE
                : com.erp.modules.gl.domain.enums.GlConfigKey.STAFF_MEALS)) {
            throw new ConflictException("The " + (waste ? "food waste" : "staff meals")
                    + " account is not set up. Ask finance to choose it in the ledger settings, "
                    + "then approve again.");
        }
    }

    /** Is this line a dish to be written off as its ingredients (ADR-0085 B-1)? */
    private boolean isDish(StockWriteOff doc, ProductDto product) {
        return doc.getReason().isKitchen()
                && recipes.shouldExplodeAtIssue(product.uid(), product.stockable());
    }

    private void addLines(StockWriteOff doc, List<StockWriteOffRequest.Line> lines) {
        short lineNo = 1;
        // Ingredients of all the dishes, added up: one line each.
        Map<Long, BigDecimal> ingredients = new LinkedHashMap<>();
        List<String> dishes = new java.util.ArrayList<>();
        for (StockWriteOffRequest.Line line : lines) {
            ProductDto product = products.getByUid(line.productUid());
            if (!doc.getCompanyId().equals(product.companyId())) {
                throw new NotFoundException("That product was not found.");
            }
            if (isDish(doc, product)) {
                List<RecipeExplosionResolver.ExplosionLine> parts =
                        recipes.explode(product.uid(), line.quantity());
                if (parts.isEmpty()) {
                    throw new IllegalArgumentException("The recipe of " + product.name()
                            + " has no ingredient that is kept in stock.");
                }
                if (line.batchUid() != null && !line.batchUid().isBlank()) {
                    throw new IllegalArgumentException(product.name()
                            + " is written off as its ingredients, so it has no batch.");
                }
                parts.forEach(p -> ingredients.merge(p.productId(), p.quantity().abs(),
                        BigDecimal::add));
                dishes.add(line.quantity().stripTrailingZeros().toPlainString() + " x "
                        + product.name());
                continue;
            }
            assertCanBeWrittenOff(product);
            Long batchId = null;
            if (line.batchUid() != null && !line.batchUid().isBlank()) {
                batchId = batches.findByUid(line.batchUid())
                        .filter(b -> b.getCompanyId().equals(doc.getCompanyId())
                                && b.getLocationId().equals(doc.getLocationId())
                                && b.getProductId().equals(product.id()))
                        .map(StockBatch::getId)
                        .orElseThrow(() -> new IllegalArgumentException(
                                "That batch of " + product.name() + " is not at this location."));
            }
            doc.addLine(new StockWriteOffLine(lineNo++, product.id(), product.code(),
                    product.name(), batchId, line.quantity()));
        }
        for (Map.Entry<Long, BigDecimal> used : ingredients.entrySet()) {
            BigDecimal quantity = used.getValue().setScale(6, java.math.RoundingMode.HALF_UP);
            if (quantity.signum() == 0) {
                continue;
            }
            ProductDto product = products.getById(used.getKey());
            assertCanBeWrittenOff(product);
            doc.addLine(new StockWriteOffLine(lineNo++, product.id(), product.code(),
                    product.name(), null, quantity));
        }
        if (!dishes.isEmpty()) {
            doc.nameDishes(String.join(", ", dishes));
        }
    }

    private static void assertCanBeWrittenOff(ProductDto product) {
        if (!product.stockable()) {
            throw new IllegalArgumentException(product.name() + " is not a stock item.");
        }
        if (product.serialTracked()) {
            throw new IllegalArgumentException(product.name() + " is tracked by IMEI / serial "
                    + "number. Use a stock adjustment that names the units.");
        }
    }

    /**
     * Stock may have moved since the draft was written: the location, each batch and the stock with
     * no batch must still hold what the lines take.
     *
     * @return batch number by batch id, for the batches on the lines
     */
    private Map<Long, String> assertStillInStock(StockWriteOff doc) {
        Map<Long, String> lots = new LinkedHashMap<>();
        Map<Long, List<StockWriteOffLine>> byProduct = doc.getLines().stream().collect(
                Collectors.groupingBy(StockWriteOffLine::getProductId, LinkedHashMap::new,
                        Collectors.toList()));
        byProduct.forEach((productId, lines) -> {
            String name = lines.get(0).getProductName();
            StockOnHand row = onHand(doc, productId);
            BigDecimal held = row == null ? BigDecimal.ZERO : row.getQuantity();
            BigDecimal wanted = lines.stream().map(StockWriteOffLine::getQuantity)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertEnough(held, wanted, "of " + name + " at this location");

            Map<Long, StockBatch> here = batches
                    .lockAllAt(doc.getCompanyId(), doc.getLocationId(), productId).stream()
                    .collect(Collectors.toMap(StockBatch::getId, b -> b));
            Map<Long, BigDecimal> perBatch = new LinkedHashMap<>();
            BigDecimal loose = BigDecimal.ZERO;
            for (StockWriteOffLine line : lines) {
                if (line.getStockBatchId() == null) {
                    loose = loose.add(line.getQuantity());
                } else {
                    perBatch.merge(line.getStockBatchId(), line.getQuantity(), BigDecimal::add);
                }
            }
            perBatch.forEach((batchId, qty) -> {
                StockBatch batch = here.get(batchId);
                if (batch == null) {
                    throw new ConflictException("A batch of " + name + " is no longer here.");
                }
                assertEnough(batch.getQtyOnHand(), qty,
                        "of batch " + batch.getLotNumber() + " of " + name);
                lots.put(batchId, batch.getLotNumber());
            });
            if (loose.signum() > 0 && !doc.getReason().isKitchen()) {
                BigDecimal batched = here.values().stream().map(StockBatch::getQtyOnHand)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                assertEnough(held.subtract(batched), loose,
                        "of " + name + " without a batch; choose a batch");
            }
        });
        return lots;
    }

    private static void assertEnough(BigDecimal held, BigDecimal wanted, String what) {
        if (held.compareTo(wanted) < 0) {
            throw new ConflictException("Not enough stock: only "
                    + held.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString() + " " + what
                    + ".");
        }
    }

    private StockOnHand onHand(StockWriteOff doc, Long productId) {
        return onHands.findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                doc.getCompanyId(), doc.getBranchId(), doc.getLocationId(), productId).orElse(null);
    }

    private StockWriteOffDto done(StockWriteOff doc, String action, Map<String, String> detail) {
        Map<String, Object> all = new LinkedHashMap<>(detail);
        all.put("number", doc.getNumber());
        all.put("branchId", String.valueOf(doc.getBranchId()));
        audit.record(AuditEvent.of(action, "stock_write_offs", doc.getId(), doc.getUid())
                .detail(all));
        writeOffs.flush();   // the answer is read with SQL
        return read.get(doc.getCompanyId(), doc.getId());
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
