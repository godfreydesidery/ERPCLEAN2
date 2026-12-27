package com.erp.modules.products.service;

import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.repository.SupplierRepository;
import com.erp.modules.products.domain.dto.AddBarcodeRequest;
import com.erp.modules.products.domain.dto.AddComponentRequest;
import com.erp.modules.products.domain.dto.AssignProductBranchRequest;
import com.erp.modules.products.domain.dto.CreateBulkPackRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.EmbeddedBarcodeDecode;
import com.erp.modules.products.domain.dto.ProductBarcodeDto;
import com.erp.modules.products.domain.dto.ProductBranchDto;
import com.erp.modules.products.domain.dto.SetBranchMenuRequest;
import com.erp.modules.products.domain.dto.ProductBulkPackDto;
import com.erp.modules.products.domain.dto.ProductComponentDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.UnitOfMeasureDto;
import com.erp.modules.products.domain.dto.ProductPriceDto;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.dto.SetProductWeighingRequest;
import com.erp.modules.products.domain.dto.UpdateBulkPackRequest;
import com.erp.modules.products.domain.dto.UpdateProductRequest;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.ProductBarcode;
import com.erp.modules.products.domain.entity.ProductBranch;
import com.erp.modules.products.domain.entity.ProductBulkPack;
import com.erp.modules.products.domain.entity.ProductComponent;
import com.erp.modules.products.domain.entity.ProductPrice;
import com.erp.modules.products.domain.entity.UnitOfMeasure;
import com.erp.modules.products.domain.enums.DimensionType;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.RestrictedKind;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.repository.PriceListRepository;
import com.erp.modules.products.domain.enums.BarcodeType;
import com.erp.modules.products.repository.BarcodeSymbologyRuleRepository;
import com.erp.modules.products.repository.ProductBarcodeRepository;
import com.erp.modules.products.repository.ProductBranchRepository;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.modules.products.repository.ProductComponentRepository;
import com.erp.modules.products.repository.ProductPriceRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.money.Money;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.common.repository.Lookups;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import com.erp.modules.stock.service.StockReservationService;
import org.springframework.transaction.annotation.Transactional;

/**
 * Product master administration (FR-PROD-01, ADR-0007).
 * Security: assertCanActIn on every read path (brief §3.1 — three patched findings).
 * Guards: ProductBranchGuard (BR-PROD-09), ProductCompositionGuard (BR-PROD-05/06).
 * Denormalisation invariant: barcode/price company_id always set from product.companyId.
 * UoM cutover: baseUnit resolved via units.findByCompanyIdAndUid (cross-tenant safe, brief §F15).
 */
@Service
@Transactional
public class ProductServiceImpl implements ProductService {

    private final ProductRepository products;
    private final ProductBranchRepository productBranches;
    private final ProductBulkPackRepository bulkPacks;
    private final ProductBarcodeRepository barcodes;
    private final BarcodeSymbologyRuleRepository scaleRules;
    private final ProductPriceRepository prices;
    private final ProductComponentRepository components;
    private final PriceListRepository priceLists;
    private final UnitOfMeasureRepository units;
    private final CompanyRepository companies;
    private final SupplierRepository suppliers;
    private final ProductCodeGenerator codeGen;
    private final ProductBranchGuard branchGuard;
    private final ProductCompositionGuard compositionGuard;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;
    private final BarcodeSymbologyRuleService symbologyRules;
    private final StockReservationService stock;
    private final CompanyCalendar calendar;
    private final com.erp.modules.subscription.service.SubscriptionGate subscriptionGate;

    public ProductServiceImpl(ProductRepository products,
                              ProductBranchRepository productBranches,
                              ProductBulkPackRepository bulkPacks,
                              ProductBarcodeRepository barcodes,
                              ProductPriceRepository prices,
                              ProductComponentRepository components,
                              PriceListRepository priceLists,
                              UnitOfMeasureRepository units,
                              CompanyRepository companies,
                              SupplierRepository suppliers,
                              ProductCodeGenerator codeGen,
                              ProductBranchGuard branchGuard,
                              ProductCompositionGuard compositionGuard,
                              ScopeGuard scopeGuard,
                              AuditService audit,
                              BarcodeSymbologyRuleService symbologyRules,
                              StockReservationService stock,
                              CompanyCalendar calendar,
                              com.erp.modules.subscription.service.SubscriptionGate subscriptionGate,
                              BarcodeSymbologyRuleRepository scaleRules) {
        this.scaleRules = scaleRules;
        this.products = products;
        this.productBranches = productBranches;
        this.bulkPacks = bulkPacks;
        this.barcodes = barcodes;
        this.prices = prices;
        this.components = components;
        this.priceLists = priceLists;
        this.units = units;
        this.companies = companies;
        this.suppliers = suppliers;
        this.codeGen = codeGen;
        this.branchGuard = branchGuard;
        this.compositionGuard = compositionGuard;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
        this.symbologyRules = symbologyRules;
        this.stock = stock;
        this.calendar = calendar;
        this.subscriptionGate = subscriptionGate;
    }

    /** Set by Spring; absent in hand-built unit tests. */
    private ProductMedicineSource medicines;

    @org.springframework.beans.factory.annotation.Autowired
    void setMedicines(ProductMedicineSource medicines) {
        this.medicines = medicines;
    }

    private ProductDto toDto(Product p) {
        ProductDto dto = ProductDto.from(p);
        return medicines == null ? dto : medicines.attach(dto);
    }

    private Page<ProductDto> toPage(Long companyId, Page<Product> page) {
        Page<ProductDto> dtos = page.map(ProductDto::from);
        return medicines == null ? dtos : new org.springframework.data.domain.PageImpl<>(
                medicines.attach(companyId, dtos.getContent()), dtos.getPageable(),
                dtos.getTotalElements());
    }

    // -------------------------------------------------------------------------
    // Core CRUD
    // -------------------------------------------------------------------------

    @Override
    public ProductDto create(CreateProductRequest req) {
        // Resolve companyUid → id then assert scope (ADR-0007 D-12, brief §3 finding 1)
        Long companyId = resolveCompanyId(req.companyUid());
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        // Defect 6b: SERVICE products cannot be stockable — clear message before DB CHECK fires.
        assertServiceNotStockable(req.type(), req.stockable());

        // Resolve baseUnitUid scoped to this company (cross-tenant safe — brief §F15 pattern)
        UnitOfMeasure baseUnit = resolveUnit(companyId, req.baseUnitUid());

        // Product name is unique per company (case-insensitive, trimmed, all statuses); the DB
        // index uq_product_company_name_ci is the backstop — fail fast with a friendly message.
        String nm = req.name() == null ? "" : req.name().trim();
        if (!nm.isEmpty() && products.existsByCompanyIdAndNormalizedName(companyId, nm)) {
            throw new ConflictException(
                    "A product with this name already exists in this company: " + nm);
        }

        // Code: optional user override (hybrid). Blank → auto-assign PROD-#### (FR-PROD-23);
        // a supplied value is trimmed/uppercased and must be unique per company (BR-PROD-08).
        // uq_product_company_code is the DB backstop against a concurrent duplicate.
        String code = resolveCode(companyId, req.code());
        Product p = new Product(companyId, code, req.name(), req.type(),
                req.sellable(), req.stockable(), baseUnit, actorId());
        p.setDescription(req.description());
        p.setCost(MoneyDto.toMoney(req.cost()));
        p.setVatStatus(req.vatStatus() != null ? req.vatStatus() : VatStatus.STANDARD);
        p.setRestrictedKind(req.restrictedKind() != null ? req.restrictedKind() : RestrictedKind.NONE);
        applyPlanningFields(p, companyId, req.reorderLevel(), req.reorderQty(), req.safetyStock(),
                req.minStock(), req.maxStock(), req.leadTimeDays(), req.purchasable(),
                req.preferredSupplierId());
        // PRD-03: descriptive attributes the Product Master collects (columns pre-existed).
        p.setCategory(blankToNull(req.category()));
        p.setBrand(blankToNull(req.brand()));
        p.setManufacturer(blankToNull(req.manufacturer()));
        p.setHsCode(blankToNull(req.hsCode()));
        p.setImageUrl(blankToNull(req.imageUrl()));
        p.setNotes(blankToNull(req.notes()));
        applyTracking(p, req.lotTracked(), req.serialTracked(), req.expiryTracked());
        p.setWarrantyMonths(warrantyMonths(req.warrantyMonths()));
        p.setNearExpiryDays(nearExpiryDays(req.nearExpiryDays()));

        // ADR-0073: optionally sold at ONE branch only (the till / OrbixHQ "only here" tick). Resolved
        // against the product's company before anything is written; absent = no rows = sold
        // everywhere, exactly as before.
        Long onlyAtBranchId = req.soldOnlyAtBranchUid() == null || req.soldOnlyAtBranchUid().isBlank()
                ? null
                : branchGuard.resolveAndAssertSameCompany(companyId, req.soldOnlyAtBranchUid().trim());

        // Owner ruling 2026-12-10 (ADR-0075): the plan caps products. Every product - web, import,
        // OrbixHQ "New item", the till's "add product" - is created here, so one check covers all.
        subscriptionGate.assertCanAddInCompany(companyId,
                com.erp.modules.subscription.domain.enums.CapResource.PRODUCTS);
        Product saved = products.save(p);
        audit.record(AuditEvent.of(AuditActions.PRODUCT_CREATE, "products",
                        saved.getId(), saved.getUid())
                .detail(Map.of("code", saved.getCode(),
                        "type", saved.getType().name(),
                        "sellable", String.valueOf(saved.isSellable()),
                        "stockable", String.valueOf(saved.isStockable()))));
        if (onlyAtBranchId != null) {
            // One active row and no others: under D-1 that means sold at this branch only. No
            // materialisation of the other branches — that is the point.
            productBranches.save(new ProductBranch(saved, onlyAtBranchId, actorId()));
            audit.record(AuditEvent.of(AuditActions.PRODUCT_BRANCH_ADD, "products",
                            saved.getId(), saved.getUid())
                    .detail(Map.of("branchUid", req.soldOnlyAtBranchUid().trim(),
                            "active", "true",
                            "soldOnlyHere", "true")));
        }
        return toDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductDto getByUid(String uid) {
        // Security fix (finding 2): scope-check loaded entity's company
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        return toDto(p);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductDto getById(Long id) {
        return products.findById(id)
                .map(this::toDto)
                .orElseThrow(() -> new NotFoundException("Product not found."));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductDto> list(Long companyId, String q, Pageable pageable) {
        // Security fix (finding 1): guard before querying
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        if (q != null && !q.isBlank()) {
            return toPage(companyId, products.search(companyId, q, pageable));
        }
        return toPage(companyId, products.findByCompanyId(companyId, pageable));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductDto> list(Long companyId, String q, String category, Pageable pageable) {
        if (category == null || category.isBlank()) {
            return list(companyId, q, pageable);
        }
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        String term = q == null || q.isBlank() ? null : q;
        return toPage(companyId,
                products.searchInCategory(companyId, term, category.trim(), pageable));
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> listCategories(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return distinctCategories(products.findCategories(companyId));
    }

    /**
     * One entry per category however it was typed ("Drinks", "drinks"), sorted by name. The
     * spelling shown is the same every time (the lowest in natural order, so "Drinks" over
     * "drinks"): SELECT DISTINCT returns the variants in no fixed order.
     */
    private static List<String> distinctCategories(List<String> raw) {
        Map<String, String> byKey = new java.util.TreeMap<>();
        for (String c : raw) {
            byKey.merge(c.toLowerCase(java.util.Locale.ROOT), c,
                    (kept, other) -> kept.compareTo(other) <= 0 ? kept : other);
        }
        return List.copyOf(byKey.values());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductDto> listSoldHere(Long companyId, String q, String category,
                                         Pageable pageable) {
        Long branchId = activeBranchId();
        if (branchId == null) {
            return list(companyId, q, category, pageable);
        }
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        String term = q == null || q.isBlank() ? null : q;
        String cat = category == null || category.isBlank() ? null : category.trim();
        return toPage(companyId,
                products.searchSoldAt(companyId, term, cat, branchId, pageable));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductDto> listAlso(Long companyId, String q, String category, boolean soldHere,
                                     java.util.Collection<Long> alsoIds, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        String cat = category == null || category.isBlank() ? null : category.trim();
        return toPage(companyId, products.searchAlso(companyId, q, cat,
                soldHere ? activeBranchId() : null, alsoIds, pageable));
    }

    @Override
    public void requireBatchTracking(Long companyId, Long productId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Product p = products.findByCompanyIdAndId(companyId, productId)
                .orElseThrow(() -> new NotFoundException("Product not found."));
        if (!p.isLotTracked()) {
            applyTracking(p, true, null, null);
            products.save(p);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> listCategoriesSoldHere(Long companyId) {
        Long branchId = activeBranchId();
        if (branchId == null) {
            return listCategories(companyId);
        }
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return distinctCategories(products.findCategoriesSoldAt(companyId, branchId));
    }

    /** The caller's active branch (JWT default or {@code X-Branch-Uid}); null when there is none. */
    private static Long activeBranchId() {
        RequestContext.Principal principal = RequestContext.get();
        return principal == null ? null : principal.branchId();
    }

    @Override
    public ProductDto updateByUid(String uid, UpdateProductRequest req) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());

        // Defect 6b: SERVICE products cannot be stockable — clear message before DB CHECK fires.
        assertServiceNotStockable(req.type(), req.stockable());

        // Owner ruling 2026-11-21: an item cannot become non-stock while it still holds stock
        // anywhere in its company. Once non-stock, sales stop moving it, so that quantity (and its
        // value) would sit on the books untouched forever. Covers the bulk-import update path too,
        // which goes through this method.
        if (p.isStockable() && !req.stockable()
                && stock.hasStockOnHand(p.getCompanyId(), p.getId())) {
            throw new ConflictException(
                    "This item still has stock on hand. Adjust its stock to zero before marking it "
                            + "non-stock.");
        }

        // Resolve baseUnitUid scoped to the product's company (cross-tenant safe)
        UnitOfMeasure previousBaseUnit = p.getBaseUnit();
        UnitOfMeasure baseUnit = resolveUnit(p.getCompanyId(), req.baseUnitUid());

        // ADR-0044 D-1b: a weighed product must keep a WEIGHT base unit. The /weighing endpoint
        // enforces this, but a plain product edit must not be able to drop a weighed product onto a
        // non-weight unit through the back door (leaving e.g. weighed=true on a PCS base).
        if (p.isWeighed() && baseUnit.getDimensionType() != DimensionType.WEIGHT) {
            throw new IllegalArgumentException(
                    "This product is sold by weight, so its base unit must be a weight unit such as "
                            + "kilograms. Unmark it as weighed before changing it to " + baseUnit.getName() + ".");
        }

        // Changing the base unit under existing prices silently breaks them, so refuse it while any
        // price row exists.
        //
        // Two things go wrong at once, and neither announces itself. A price amount is PER UNIT: a
        // row saying 20,000 was 20,000 per CARTON, and after the base unit becomes PIECE the same
        // number means 20,000 per piece. Re-keying it would therefore be worse than leaving it —
        // a wrong price prints on a receipt, where a missing one at least fails visibly. And the row
        // does not even survive as a usable base price: it stays keyed on the OLD unit, which the
        // resolver then cannot see (PriceResolutionServiceImpl step 1 skips the explicit lookup for
        // the base unit; step 2 wants unit_id IS NULL). That is how a shop rang 0.00 lines against a
        // priced product on 2026-08-16 with the price plainly visible in the back office.
        //
        // So the operator is asked to remove the prices first, which forces the one decision the
        // system cannot make for them: what the amount should be in the NEW unit. The resolver also
        // tolerates already-drifted rows on read, but that is repair, not licence to create more.
        //
        // Deliberately narrow: only when the base unit actually changes AND priced rows exist.
        // Every other product edit, including changing the base unit of an unpriced product, is
        // untouched — a shopkeeper fixing a data-entry slip on a new product must not be blocked.
        if (!previousBaseUnit.getId().equals(baseUnit.getId())
                && prices.existsByProductId(p.getId())) {
            throw new ConflictException(
                    "This product has prices, so its unit cannot be changed to "
                            + baseUnit.getName() + " — the existing prices are per "
                            + previousBaseUnit.getName() + " and would be wrong. Remove the prices, "
                            + "change the unit, then enter the prices again.");
        }

        String nm = req.name() == null ? "" : req.name().trim();
        if (!nm.isEmpty()
                && products.existsByCompanyIdAndNormalizedNameExcludingId(p.getCompanyId(), nm, p.getId())) {
            throw new ConflictException(
                    "A product with this name already exists in this company: " + nm);
        }

        p.setName(req.name());
        p.setDescription(req.description());
        p.setType(req.type());
        p.setSellable(req.sellable());
        p.setStockable(req.stockable());
        p.setBaseUnit(baseUnit);
        // G-29: the cost before the edit, for the leakage feed's cost-change line. products keeps no
        // cost history, so the audit row is the only record of what the cost was.
        BigDecimal previousCost = amountOf(p.getCost());
        p.setCost(MoneyDto.toMoney(req.cost()));
        BigDecimal newCost = amountOf(p.getCost());
        p.setVatStatus(req.vatStatus() != null ? req.vatStatus() : VatStatus.STANDARD);
        // PRD-05: null = unchanged. A screen that does not show the 18+ flag must not clear it.
        if (req.restrictedKind() != null) {
            p.setRestrictedKind(req.restrictedKind());
        }
        applyPlanningUpdate(p, req);
        // PRD-03: null = unchanged, blank = clear.
        if (req.category() != null) {
            p.setCategory(blankToNull(req.category()));
        }
        if (req.brand() != null) {
            p.setBrand(blankToNull(req.brand()));
        }
        if (req.manufacturer() != null) {
            p.setManufacturer(blankToNull(req.manufacturer()));
        }
        if (req.hsCode() != null) {
            p.setHsCode(blankToNull(req.hsCode()));
        }
        if (req.imageUrl() != null) {
            p.setImageUrl(blankToNull(req.imageUrl()));
        }
        if (req.notes() != null) {
            p.setNotes(blankToNull(req.notes()));
        }
        // PRD-04: tracking flags (null = unchanged).
        applyTracking(p, req.lotTracked(), req.serialTracked(), req.expiryTracked());
        // #488: warranty (null = unchanged; cleared by name). Units already sold keep theirs.
        if (req.warrantyMonths() != null) {
            p.setWarrantyMonths(warrantyMonths(req.warrantyMonths()));
        } else if (req.clears("warrantyMonths")) {
            p.setWarrantyMonths(null);
        }
        if (req.nearExpiryDays() != null) {
            p.setNearExpiryDays(nearExpiryDays(req.nearExpiryDays()));
        } else if (req.clears("nearExpiryDays")) {
            p.setNearExpiryDays(null);
        }
        // ADR-0085 B-3: null = unchanged. Checked after the edits above, so a product that stops
        // being a stock item cannot stay marked as made in batches.
        boolean wasMadeInBatches = p.isMadeInBatches();
        if (req.madeInBatches() != null) {
            p.setMadeInBatches(req.madeInBatches());
        }
        if (p.isMadeInBatches()) {
            assertCanBeMadeInBatches(p, hasRecipe(p.getId()));
        }
        p.setUpdatedAt(Instant.now());
        p.setUpdatedBy(actorId());

        List<String> warnings = baseUnitChangeWarnings(p, previousBaseUnit, baseUnit);
        AuditEvent event = AuditEvent.of(AuditActions.PRODUCT_UPDATE, "products", p.getId(), p.getUid());
        Map<String, Object> detail = new LinkedHashMap<>();
        if (!warnings.isEmpty()) {
            // The advisory goes on the append-only audit trail too, so a base-unit change that a
            // client dropped on the floor is still answerable months later ("who re-based this
            // product, and when?"). Warnings are user-safe text — no internal detail.
            detail.put("action", "BASE_UNIT_CHANGE");
            detail.put("previousBaseUnitCode",
                    previousBaseUnit != null ? previousBaseUnit.getCode() : "");
            detail.put("newBaseUnitCode", baseUnit.getCode());
            detail.put("warnings", warnings);
        }
        if (!sameAmount(previousCost, newCost)) {
            // G-29: a cost change is a leakage signal (a lowered cost hides a below-cost sale), so
            // the trail records both values. "" = no cost set.
            detail.putIfAbsent("action", "COST_CHANGE");
            detail.put("previousCost", previousCost != null ? previousCost.toPlainString() : "");
            detail.put("cost", newCost != null ? newCost.toPlainString() : "");
        }
        if (wasMadeInBatches != p.isMadeInBatches()) {
            detail.put("madeInBatches", String.valueOf(p.isMadeInBatches()));
        }
        if (!detail.isEmpty()) {
            event = event.detail(detail);
        }
        audit.record(event);
        return toDto(p).withWarnings(warnings);
    }

    /**
     * Soft signal for a base-unit swap on an existing product (Kilimanjaro finding #1, second half).
     *
     * <p>Changing the base unit does NOT convert anything: {@code stock_on_hand.qty_on_hand},
     * {@code avg_cost}, {@code on_hand_value} and every {@code product_prices} amount stay as the
     * same numbers and are simply re-read against the new unit — 20 "boxes" silently become 20
     * "pieces". The API used to accept that in silence; now it says so.
     *
     * <p>Advisory, never a refusal: re-basing a product is a legitimate correction, and blocking it
     * would strand anyone who picked the wrong unit at creation.
     *
     * <p>The warning fires on ANY base-unit change rather than only when stock exists, because
     * quantity-on-hand lives in the stock module and this module may not read it (module-boundary
     * rule — products talks to stock only through DTOs/events). A conditional version needs a
     * sanctioned cross-module read; unconditional is the honest thing this side of the boundary,
     * and a base-unit change is rare and always consequential.
     */
    private static List<String> baseUnitChangeWarnings(Product p, UnitOfMeasure previousBaseUnit,
                                                       UnitOfMeasure newBaseUnit) {
        if (previousBaseUnit == null || newBaseUnit == null
                || previousBaseUnit.getId() == null
                || previousBaseUnit.getId().equals(newBaseUnit.getId())) {
            return List.of();
        }
        return List.of("The base unit of " + p.getName() + " changed from "
                + previousBaseUnit.getName() + " to " + newBaseUnit.getName()
                + ". Existing stock quantities, average cost and prices are NOT converted — every"
                + " figure already recorded will now be read as " + newBaseUnit.getName()
                + ". Check this product's stock on hand and prices before selling or buying it.");
    }

    @Override
    public void archiveByUid(String uid) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        MasterStatus prev = p.getStatus();
        p.setStatus(MasterStatus.ARCHIVED);
        p.setUpdatedAt(Instant.now());
        p.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.PRODUCT_ARCHIVE, "products", p.getId(), p.getUid())
                .detail(Map.of("previousStatus", prev.name(), "newStatus", MasterStatus.ARCHIVED.name())));
    }

    @Override
    public void restoreByUid(String uid) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        MasterStatus prev = p.getStatus();
        if (prev == MasterStatus.ARCHIVED) {
            // An archived product is outside the products cap; bringing it back takes a place.
            subscriptionGate.assertCanAddInCompany(p.getCompanyId(),
                    com.erp.modules.subscription.domain.enums.CapResource.PRODUCTS);
        }
        p.setStatus(MasterStatus.ACTIVE);
        p.setUpdatedAt(Instant.now());
        p.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.PRODUCT_RESTORE, "products", p.getId(), p.getUid())
                .detail(Map.of("previousStatus", prev.name(), "newStatus", MasterStatus.ACTIVE.name())));
    }

    // -------------------------------------------------------------------------
    // Branches
    // -------------------------------------------------------------------------

    @Override
    public ProductBranchDto assignBranch(String uid, AssignProductBranchRequest req) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        Long branchId = branchGuard.resolveAndAssertSameCompany(p.getCompanyId(), req.branchUid());

        // PRD-09: re-saving the Product Master re-sends every assigned branch, so an existing
        // association is updated in place (only the overrides the request carries) rather than
        // refused - the old 409 stopped the save at the first already-assigned branch.
        java.util.Optional<ProductBranch> existing =
                productBranches.findByProductIdAndBranchId(p.getId(), branchId);
        if (existing.isPresent()) {
            ProductBranch assoc = existing.get();
            // Captured before the change so the trail answers "what was it before?" — product_branch
            // keeps no history of its own, so the audit row is the only record of a past price.
            boolean previousActive = assoc.isActive();
            BigDecimal previousPrice = assoc.getBranchPrice();
            if (req.active() != null) {
                assoc.setActive(req.active());
            }
            if (req.reorderLevel() != null) {
                assoc.setReorderLevel(req.reorderLevel());
            }
            if (Boolean.TRUE.equals(req.clearBranchPrice())) {
                assoc.setBranchPrice(null);
            } else if (req.branchPrice() != null) {
                assoc.setBranchPrice(req.branchPrice());
            }
            audit.record(AuditEvent.of(AuditActions.PRODUCT_UPDATE, "products", p.getId(), p.getUid())
                    .detail(Map.of("action", "BRANCH_OVERRIDES",
                            "branchUid", req.branchUid(),
                            "active", String.valueOf(assoc.isActive()),
                            "reorderLevel", String.valueOf(assoc.getReorderLevel()),
                            "branchPrice", String.valueOf(assoc.getBranchPrice()),
                            "previousActive", String.valueOf(previousActive),
                            "previousBranchPrice", String.valueOf(previousPrice))));
            return ProductBranchDto.from(assoc);
        }
        // ADR-0073 D-1: the first row on an item with none would make this its only branch.
        int materialised = materialiseOtherBranches(p, branchId);
        ProductBranch assoc = new ProductBranch(p, branchId, actorId());
        assoc.setActive(req.active() == null || req.active());
        assoc.setReorderLevel(req.reorderLevel());
        assoc.setBranchPrice(Boolean.TRUE.equals(req.clearBranchPrice()) ? null : req.branchPrice());
        assoc = productBranches.save(assoc);
        audit.record(AuditEvent.of(AuditActions.PRODUCT_BRANCH_ADD, "products", p.getId(), p.getUid())
                .detail(Map.of("branchUid", req.branchUid(),
                        "active", String.valueOf(assoc.isActive()),
                        "branchPrice", String.valueOf(assoc.getBranchPrice()),
                        "otherBranchesRecorded", String.valueOf(materialised))));
        return ProductBranchDto.from(assoc);
    }

    @Override
    public List<ProductBranchDto> setBranchMenu(String uid, SetBranchMenuRequest req) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        Long branchId = branchGuard.resolveAndAssertSameCompany(p.getCompanyId(), req.branchUid());

        List<ProductBranch> rows = productBranches.findByProductId(p.getId());
        ProductBranch here = rows.stream().filter(r -> r.getBranchId().equals(branchId))
                .findFirst().orElse(null);
        // With no rows the item is already sold here at the company price, so only "not sold here"
        // or a price changes anything. With rows, a missing row for this branch means NOT sold
        // here, so "sold here" must write one.
        boolean changesSomething = rows.isEmpty()
                ? Boolean.FALSE.equals(req.soldHere()) || req.price() != null
                : req.soldHere() != null || req.price() != null
                        || (here != null && Boolean.TRUE.equals(req.clearPrice()));
        if (!changesSomething) {
            return listBranches(uid);
        }
        // What the branch had before this call, for the trail (no rows = sold everywhere, D-1).
        boolean previousSoldHere = here != null ? here.isActive() : rows.isEmpty();
        BigDecimal previousPrice = here != null ? here.getBranchPrice() : null;
        int materialised = 0;
        if (here == null) {
            boolean soldHereBefore = rows.isEmpty();   // no rows = sold everywhere (D-1)
            // The first row on an item with none would otherwise make this its only branch.
            materialised = materialiseOtherBranches(p, branchId);
            here = new ProductBranch(p, branchId, actorId());
            // A price alone must not start selling an item this branch did not sell.
            here.setActive(soldHereBefore);
        }
        if (req.soldHere() != null) {
            here.setActive(req.soldHere());
        }
        if (Boolean.TRUE.equals(req.clearPrice())) {
            here.setBranchPrice(null);
        } else if (req.price() != null) {
            here.setBranchPrice(req.price());
        }
        here = productBranches.save(here);
        audit.record(AuditEvent.of(AuditActions.PRODUCT_UPDATE, "products", p.getId(), p.getUid())
                .detail(Map.of("action", "BRANCH_MENU",
                        "branchUid", req.branchUid(),
                        "soldHere", String.valueOf(here.isActive()),
                        "branchPrice", String.valueOf(here.getBranchPrice()),
                        "previousSoldHere", String.valueOf(previousSoldHere),
                        "previousBranchPrice", String.valueOf(previousPrice),
                        "otherBranchesRecorded", String.valueOf(materialised))));
        return productBranches.findByProductId(p.getId()).stream()
                .map(ProductBranchDto::from)
                .toList();
    }

    /**
     * ADR-0073 D-1: an item with no branch rows is sold everywhere. Before its first row is written,
     * record every other branch of the company as sold-there, so that row does not make
     * {@code exceptBranchId} the only branch that sells it. No-op once the item has rows.
     */
    private int materialiseOtherBranches(Product p, Long exceptBranchId) {
        if (!productBranches.findByProductId(p.getId()).isEmpty()) {
            return 0;
        }
        int written = 0;
        for (Long other : branchGuard.branchIdsOf(p.getCompanyId())) {
            if (!other.equals(exceptBranchId)) {
                productBranches.save(new ProductBranch(p, other, actorId()));
                written++;
            }
        }
        return written;
    }

    @Override
    public void removeBranch(String uid, String branchUid) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        Long branchId = branchGuard.resolveAndAssertSameCompany(p.getCompanyId(), branchUid);
        // ADR-0073: switched off, not deleted. Deleting the last row would make the item sold at
        // EVERY branch again (no rows = sold everywhere); deleting any row loses its reorder level.
        var row = productBranches.findByProductIdAndBranchId(p.getId(), branchId);
        String previousActive = row.map(r -> String.valueOf(r.isActive())).orElse("none");
        row.ifPresent(r -> {
            r.setActive(false);
            productBranches.save(r);
        });
        audit.record(AuditEvent.of(AuditActions.PRODUCT_BRANCH_REMOVE, "products", p.getId(), p.getUid())
                .detail(Map.of("branchUid", branchUid, "previousActive", previousActive)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductBranchDto> listBranches(String uid) {
        // Security fix (finding 3): scope-check before listing children
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        return productBranches.findByProductId(p.getId()).stream()
                .map(ProductBranchDto::from)
                .toList();
    }

    @Override
    public com.erp.modules.products.domain.dto.CopyBranchMenuResultDto copyBranchMenu(
            com.erp.modules.products.domain.dto.CopyBranchMenuRequest req) {
        // Scope from the LOADED target branch, never from the caller (ADR-0069 D-5); the source
        // must be a branch of that same company.
        Long companyId = branchGuard.companyIdOf(req.targetBranchUid());
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Long targetId = branchGuard.resolveAndAssertSameCompany(companyId, req.targetBranchUid());
        Long sourceId = branchGuard.resolveAndAssertSameCompany(companyId, req.sourceBranchUid());
        if (sourceId.equals(targetId)) {
            throw new IllegalArgumentException("Choose a different branch to copy from.");
        }

        // Only items that HAVE branch rows matter: an item with none is already sold everywhere
        // (ADR-0073 D-1), the new branch included, at the company price.
        Map<Long, List<ProductBranch>> rowsByProduct = new java.util.HashMap<>();
        for (ProductBranch pb : productBranches.findByProductCompanyId(companyId)) {
            rowsByProduct.computeIfAbsent(pb.getProduct().getId(), k -> new ArrayList<>()).add(pb);
        }

        int nowSold = 0;
        int pricesCopied = 0;
        int alreadySet = 0;
        for (List<ProductBranch> rows : rowsByProduct.values()) {
            if (rows.stream().anyMatch(r -> r.getBranchId().equals(targetId))) {
                alreadySet++;   // the target's own choice stands — never overwritten
                continue;
            }
            var source = rows.stream()
                    .filter(r -> r.getBranchId().equals(sourceId) && r.isActive())
                    .findFirst();
            if (source.isEmpty()) {
                continue;       // not sold at the source: the target stays without it, as now
            }
            Product p = source.get().getProduct();
            ProductBranch copy = new ProductBranch(p, targetId, actorId());
            copy.setActive(true);
            copy.setBranchPrice(source.get().getBranchPrice());
            productBranches.save(copy);
            nowSold++;
            if (copy.getBranchPrice() != null) {
                pricesCopied++;
            }
            audit.record(AuditEvent.of(AuditActions.PRODUCT_BRANCH_ADD, "products",
                            p.getId(), p.getUid())
                    .detail(Map.of("branchUid", req.targetBranchUid(),
                            "active", "true",
                            "branchPrice", String.valueOf(copy.getBranchPrice()),
                            "copiedFromBranchUid", req.sourceBranchUid())));
        }
        return new com.erp.modules.products.domain.dto.CopyBranchMenuResultDto(
                nowSold, pricesCopied, alreadySet);
    }

    // -------------------------------------------------------------------------
    // Bulk packs
    // -------------------------------------------------------------------------

    @Override
    public ProductBulkPackDto addBulkPack(String uid, CreateBulkPackRequest req) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());

        // Resolve unitUid scoped to the product's company (cross-tenant safe — brief addBulkPack_crossCompanyUnit)
        UnitOfMeasure unit = resolveUnit(p.getCompanyId(), req.unitUid());

        // The base unit is never a pack of itself. Such a row was accepted before, then ignored by
        // computeQtyInBase, listProductUnits and the till — it looked configured and did nothing.
        if (p.getBaseUnit() != null && unit.getId().equals(p.getBaseUnit().getId())) {
            throw new ConflictException(
                    unit.getName() + " is already the base unit of " + p.getName()
                            + ", so it can't also be a pack of it. Add a larger unit such as Box or"
                            + " Carton, and enter how many " + unit.getName() + " it holds.");
        }

        // A pack unit must be dimensionally sensible for the product: a discrete COUNT package
        // (Box/Bag/Carton) or the SAME physical dimension as the base unit (e.g. a KG pack of a
        // GRAM-based product). Reject a cross-dimension unit (e.g. a Litre pack of a weight product).
        DimensionType packDim = unit.getDimensionType();
        DimensionType baseDim = p.getBaseUnit().getDimensionType();
        if (packDim != DimensionType.COUNT && packDim != baseDim) {
            throw new IllegalArgumentException(
                    unit.getName() + " can't be a pack size for " + p.getName()
                            + ", which is measured by " + baseDim.name().toLowerCase()
                            + ". Use a count unit such as Box or Bag, or a "
                            + baseDim.name().toLowerCase() + " unit.");
        }

        // (product_id, unit_id) is UNIQUE. Probe it here so the operator is told WHICH unit clashes
        // and what it currently holds — the DB constraint alone surfaces as an opaque 409, which is
        // what made a wrong factor feel unfixable (re-adding to correct it looked like a dead end).
        bulkPacks.findByProductIdAndUnitId(p.getId(), unit.getId()).ifPresent(existing -> {
            throw new ConflictException(
                    unit.getName() + " is already a pack unit for this product (currently "
                            + plain(existing.getFactorToBase()) + ' ' + baseUnitName(p)
                            + "). Change its size instead of adding it again.");
        });

        List<String> warnings =
                packFactorWarnings(p, unit, req.factorToBase(), bulkPacks.findByProductId(p.getId()));

        ProductBulkPack bp = bulkPacks.save(new ProductBulkPack(p, unit, req.factorToBase(), actorId()));
        // factorToBase is recorded unconditionally: it used to appear only when a warning fired,
        // which left a silently-wrong factor untraceable after the fact.
        Map<String, Object> detail = new java.util.LinkedHashMap<>();
        detail.put("action", "BULK_PACK_ADD");
        detail.put("unitUid", req.unitUid());
        detail.put("factorToBase", req.factorToBase().toPlainString());
        if (!warnings.isEmpty()) {
            detail.put("warnings", warnings);
        }
        audit.record(AuditEvent.of(AuditActions.PRODUCT_UPDATE, "products", p.getId(), p.getUid())
                .detail(detail));
        return ProductBulkPackDto.from(bp, warnings);
    }

    @Override
    public ProductDto setCategory(String uid, String category) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        String value = category == null ? null : category.trim().replaceAll("\\s+", " ");
        if (value != null && value.isEmpty()) {
            value = null;
        }
        if (value != null && value.length() > 60) {
            throw new IllegalArgumentException("A category can be at most 60 characters.");
        }
        String before = p.getCategory();
        p.setCategory(value);
        Map<String, Object> detail = new java.util.LinkedHashMap<>();
        detail.put("action", "CATEGORY_SET");
        detail.put("from", before == null ? "" : before);
        detail.put("to", value == null ? "" : value);
        audit.record(AuditEvent.of(AuditActions.PRODUCT_UPDATE, "products", p.getId(), p.getUid())
                .detail(detail));
        return toDto(p);
    }

    @Override
    public ProductBulkPackDto updateBulkPack(String productUid, String bulkPackUid,
                                             UpdateBulkPackRequest req) {
        Product p = require(productUid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        // Resolve the child scoped to its parent product (same rule as remove — SR finding F16).
        ProductBulkPack bp = bulkPacks.findByUidAndProductId(bulkPackUid, p.getId())
                .orElseThrow(() -> new NotFoundException("BulkPack not found."));

        BigDecimal previous = bp.getFactorToBase();
        // Warn against the OTHER packs only — comparing a pack with itself is not a clash.
        List<ProductBulkPack> siblings = bulkPacks.findByProductId(p.getId()).stream()
                .filter(other -> !bulkPackUid.equals(other.getUid()))
                .toList();
        List<String> warnings = packFactorWarnings(p, bp.getUnit(), req.factorToBase(), siblings);

        bp.setFactorToBase(req.factorToBase());
        bp.setUpdatedAt(Instant.now());
        bp.setUpdatedBy(actorId());

        // Old AND new: a wrong factor is only diagnosable later if the trail shows what it replaced.
        Map<String, Object> detail = new java.util.LinkedHashMap<>();
        detail.put("action", "BULK_PACK_UPDATE");
        detail.put("packUid", bulkPackUid);
        if (bp.getUnit() != null) {
            detail.put("unitUid", bp.getUnit().getUid());
        }
        detail.put("previousFactorToBase", plain(previous));
        detail.put("factorToBase", req.factorToBase().toPlainString());
        if (!warnings.isEmpty()) {
            detail.put("warnings", warnings);
        }
        audit.record(AuditEvent.of(AuditActions.PRODUCT_UPDATE, "products", p.getId(), p.getUid())
                .detail(detail));
        return ProductBulkPackDto.from(bp, warnings);
    }

    /**
     * Soft signal for a pack that holds LESS than one base unit (Kilimanjaro finding #1).
     *
     * <p>K4 added this check in the Angular product-detail screen, which protects exactly one
     * screen: the API still accepted {@code factorToBase = 0.0208333} on a Box of a piece-counted
     * product with a clean 201, and bulk import and any direct API call bypassed the warning
     * entirely. That factor is the classic inversion — the operator typed "1 piece is 1/48 of a
     * box" where the field means "1 box contains N pieces" — and it silently divides every
     * purchase, sale and stock figure booked in that pack by ~48.
     *
     * <p>Deliberately a WARNING, not a rejection. A sub-1 factor is legitimate whenever the pack is
     * a smaller measure of the same dimension (a 0.5 kg pack of a kg-based product), so a hard
     * {@code >= 1} rule would contradict ratified ADR-0007. The response and the audit trail carry
     * the signal; the pack is saved either way.
     *
     * <p>Also compares the factor against the product's OTHER packs ({@code siblings}, the pack
     * itself excluded on update). The client defect that prompted this — one OUTER deducting a
     * CARTON's 48 pieces — is invisible to a single-row check: 48 is a perfectly ordinary factor
     * until you notice the CARTON next to it already holds 48.
     */
    private static List<String> packFactorWarnings(Product p, UnitOfMeasure packUnit,
                                                   BigDecimal factorToBase,
                                                   List<ProductBulkPack> siblings) {
        if (factorToBase == null || factorToBase.signum() <= 0) {
            return List.of();
        }
        String baseUnitName = baseUnitName(p);
        List<String> warnings = new java.util.ArrayList<>();

        if (factorToBase.compareTo(BigDecimal.ONE) < 0) {
            StringBuilder message = new StringBuilder()
                    .append("A ").append(packUnit.getName()).append(" is being set to ")
                    .append(plain(factorToBase)).append(' ')
                    .append(baseUnitName).append(" — LESS than one ").append(baseUnitName)
                    .append(". This field means \"how many ").append(baseUnitName)
                    .append(" are in one ").append(packUnit.getName()).append("\".");
            // The inverse is what the operator almost certainly meant when the factor looks like 1/N.
            BigDecimal inverse = BigDecimal.ONE.divide(factorToBase, 6, RoundingMode.HALF_UP);
            message.append(" If one ").append(packUnit.getName()).append(" holds ")
                    .append(inverse.setScale(0, RoundingMode.HALF_UP).toPlainString()).append(' ')
                    .append(baseUnitName).append(", enter that instead.");
            if (packUnit.getDimensionType() == DimensionType.COUNT
                    && p.getBaseUnit() != null
                    && p.getBaseUnit().getDimensionType() == DimensionType.COUNT) {
                message.append(" A counted pack smaller than one counted item is almost always a"
                        + " typo — stock, costs and prices booked in this pack will be out by this"
                        + " factor.");
            } else {
                message.append(" Ignore this if the pack really is a fraction of the base unit.");
            }
            warnings.add(message.toString());
        }

        for (ProductBulkPack sibling : siblings) {
            BigDecimal siblingFactor = sibling.getFactorToBase();
            if (siblingFactor == null || siblingFactor.signum() <= 0) {
                continue;
            }
            String siblingName = sibling.getUnit() != null
                    ? sibling.getUnit().getName()
                    : "another pack";
            if (siblingFactor.compareTo(factorToBase) == 0) {
                warnings.add("A " + siblingName + " already holds " + plain(siblingFactor) + ' '
                        + baseUnitName + " on this product — is a " + packUnit.getName()
                        + " really " + plain(factorToBase) + ' ' + baseUnitName + " too? Two packs"
                        + " of the same size usually means one of the two factors is wrong.");
            } else if (!nests(siblingFactor, factorToBase)) {
                boolean newIsLarger = factorToBase.compareTo(siblingFactor) > 0;
                BigDecimal larger = newIsLarger ? factorToBase : siblingFactor;
                BigDecimal smaller = newIsLarger ? siblingFactor : factorToBase;
                String largerName = newIsLarger ? packUnit.getName() : siblingName;
                String smallerName = newIsLarger ? siblingName : packUnit.getName();
                warnings.add("A " + largerName + " holds " + plain(larger) + ' ' + baseUnitName
                        + " and a " + smallerName + " holds " + plain(smaller) + ' ' + baseUnitName
                        + " — so a " + largerName + " is not a whole number of " + smallerName
                        + " packs. Pack sizes normally nest; check both.");
            }
        }
        return List.copyOf(warnings);
    }

    /**
     * True when the two whole-number pack sizes nest (one is an exact multiple of the other).
     * Restricted to integers >= 1 on purpose: fractional same-dimension packs (0.5 kg / 0.75 kg of
     * a kg product) are legitimate and would otherwise warn on every combination.
     */
    private static boolean nests(BigDecimal a, BigDecimal b) {
        BigDecimal larger = a.max(b).stripTrailingZeros();
        BigDecimal smaller = a.min(b).stripTrailingZeros();
        if (larger.scale() > 0 || smaller.scale() > 0 || smaller.compareTo(BigDecimal.ONE) < 0) {
            return true;
        }
        return larger.remainder(smaller).signum() == 0;
    }

    private static String baseUnitName(Product p) {
        return p.getBaseUnit() != null ? p.getBaseUnit().getName() : "base unit";
    }

    /** Human-facing rendering of a factor: 48.000000 → "48", 0.0208333 → "0.0208333". */
    private static String plain(BigDecimal value) {
        return value == null ? "?" : value.stripTrailingZeros().toPlainString();
    }

    @Override
    public void removeBulkPack(String productUid, String bulkPackUid) {
        Product p = require(productUid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        // Security: resolve the child scoped to its parent product (SR finding F16).
        ProductBulkPack bp = bulkPacks.findByUidAndProductId(bulkPackUid, p.getId())
                .orElseThrow(() -> new NotFoundException("BulkPack not found."));
        bulkPacks.delete(bp);
        audit.record(AuditEvent.of(AuditActions.PRODUCT_UPDATE, "products", p.getId(), p.getUid())
                .detail(Map.of("action", "BULK_PACK_REMOVE", "packUid", bulkPackUid)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductBulkPackDto> listBulkPacks(String uid) {
        // Security fix (finding 3)
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        return bulkPacks.findByProductId(p.getId()).stream()
                .map(ProductBulkPackDto::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UnitOfMeasureDto> listProductUnits(String productUid) {
        Product p = require(productUid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());

        // Base unit is always first and always valid.
        java.util.LinkedHashMap<Long, UnitOfMeasureDto> result = new java.util.LinkedHashMap<>();
        UnitOfMeasure base = p.getBaseUnit();
        result.put(base.getId(), UnitOfMeasureDto.from(base));

        // Each ACTIVE bulk-pack unit follows; skip inactive/archived units and any that
        // duplicate the base unit.
        for (ProductBulkPack bp : bulkPacks.findByProductId(p.getId())) {
            UnitOfMeasure packUnit = bp.getUnit();
            if (packUnit.getStatus() == MasterStatus.ACTIVE) {
                result.putIfAbsent(packUnit.getId(), UnitOfMeasureDto.from(packUnit));
            }
        }

        return List.copyOf(result.values());
    }

    // -------------------------------------------------------------------------
    // Barcodes
    // -------------------------------------------------------------------------

    @Override
    public ProductBarcodeDto generateBarcode(String uid) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        List<ProductBarcode> all = barcodes.findByProductId(p.getId());
        // A carton's barcode does not count: it rings a carton, not the single item.
        List<ProductBarcode> existing = all.stream()
                .filter(b -> b.getUomId() == null || b.getUomId().equals(p.getBaseUnit().getId()))
                .toList();
        if (!existing.isEmpty()) {
            return ProductBarcodeDto.from(existing.stream().filter(ProductBarcode::isPrimary)
                    .findFirst().orElse(existing.get(0)));
        }
        String value = InHouseBarcode.forProduct(p.getId());
        // A scale-label rule on the same leading digits would read this as a weight or a price.
        boolean readAsScaleLabel = scaleRules
                .findByCompanyIdAndStatusOrderByPriorityAsc(p.getCompanyId(), MasterStatus.ACTIVE)
                .stream().anyMatch(r -> value.startsWith(r.getPrefix()));
        if (readAsScaleLabel) {
            throw new IllegalStateException("Barcodes starting " + InHouseBarcode.PREFIX
                    + " are used by a scale label rule in this company. Change that rule first.");
        }
        boolean primary = all.stream().noneMatch(ProductBarcode::isPrimary);
        ProductBarcode barcode = new ProductBarcode(p, value, primary, actorId());
        barcode.setBarcodeType(BarcodeType.EAN);
        barcode = barcodes.save(barcode);
        audit.record(AuditEvent.of(AuditActions.PRODUCT_BARCODE_ADD, "product_barcodes",
                        p.getId(), p.getUid())
                .detail(Map.of("barcode", value, "isPrimary", String.valueOf(primary),
                        "generated", "true")));
        return ProductBarcodeDto.from(barcode);
    }

    @Override
    public ProductBarcodeDto addBarcode(String uid, AddBarcodeRequest req) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        // company_id denormalised at ProductBarcode construction — invariant enforced there
        ProductBarcode barcode = new ProductBarcode(p, req.barcode(), req.primary(), actorId());
        // Optionally bind the barcode to a specific sellable unit (base or a configured pack) so a
        // scan resolves to that pack size (ADR-0048 per-pack pricing) — persona finding: scanning a
        // 1kg-bag vs 2kg-bag barcode was previously indistinguishable.
        if (req.unitUid() != null && !req.unitUid().isBlank()) {
            UnitOfMeasure unit = resolveUnit(p.getCompanyId(), req.unitUid());
            assertSellableUnitForProduct(p, unit);
            barcode.setUomId(unit.getId());
        }
        barcode = barcodes.save(barcode);
        audit.record(AuditEvent.of(AuditActions.PRODUCT_BARCODE_ADD, "product_barcodes",
                        p.getId(), p.getUid())
                .detail(Map.of("barcode", req.barcode(), "isPrimary", String.valueOf(req.primary()),
                        "unitUid", String.valueOf(req.unitUid()))));
        return ProductBarcodeDto.from(barcode);
    }

    /**
     * Asserts {@code unit} is a valid transaction unit for {@code product}: its base unit or a
     * configured bulk-pack unit. Mirrors the sale-line rule so a barcode can only bind to a unit the
     * product can actually be sold in.
     */
    private void assertSellableUnitForProduct(Product product, UnitOfMeasure unit) {
        boolean isBase = unit.getId().equals(product.getBaseUnit().getId());
        boolean isPack = bulkPacks.findByProductId(product.getId()).stream()
                .anyMatch(bp -> bp.getUnit().getId().equals(unit.getId()));
        if (!isBase && !isPack) {
            throw new IllegalArgumentException(
                    unit.getName() + " is not a valid unit for " + product.getName()
                            + ". A barcode can only address the base unit or a configured pack unit.");
        }
    }

    @Override
    public void removeBarcode(String productUid, String barcodeUid) {
        Product p = require(productUid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        // Security: resolve the child scoped to its parent product (SR finding F16).
        ProductBarcode barcode = barcodes.findByUidAndProductId(barcodeUid, p.getId())
                .orElseThrow(() -> new NotFoundException("Barcode not found."));
        barcodes.delete(barcode);
        audit.record(AuditEvent.of(AuditActions.PRODUCT_BARCODE_REMOVE, "product_barcodes",
                        p.getId(), p.getUid())
                .detail(Map.of("barcodeUid", barcodeUid)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductBarcodeDto> listBarcodes(String uid) {
        // Security fix (finding 3)
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        return barcodes.findByProductId(p.getId()).stream()
                .map(ProductBarcodeDto::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ProductBarcodeDto lookupBarcode(Long companyId, String barcode, boolean soldHere) {
        ProductBarcodeDto found = lookupBarcode(companyId, barcode);
        Long branchId = soldHere ? activeBranchId() : null;
        if (branchId != null && found.productId() != null) {
            // found came from the company-scoped lookup above, so its product is this company's.
            if (!productBranches.isSoldAt(found.productId(), branchId).orElse(true)) {
                throw new NotFoundException("This item is not sold at this branch.");
            }
        }
        return found;
    }

    @Override
    @Transactional(readOnly = true)
    public ProductBarcodeDto lookupBarcode(Long companyId, String barcode) {
        // Security fix (barcode lookup): constrain by active company — cross-tenant leak if not.
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        // Fast path: exact-match against product_barcodes (covers standard EAN/UPC/CODE128).
        // Derived fields are null — backward-compatible for POS clients (ADR-0044 D-1a v1).
        java.util.Optional<com.erp.modules.products.domain.entity.ProductBarcode> exact =
                barcodes.findByCompanyIdAndBarcode(companyId, barcode);
        if (exact.isPresent()) {
            return ProductBarcodeDto.from(exact.get());
        }

        // Slow path: attempt embedded-weight/price decode via per-company symbology rules (BR-9).
        // Only reached when the exact-match 404s (variable-digit scale labels never exact-match).
        EmbeddedBarcodeDecode decode = symbologyRules.decode(companyId, barcode)
                .orElseThrow(() -> new NotFoundException("Barcode not found in company: " + barcode));

        // Resolve the product using the item_match strategy of the matched rule.
        // decode.itemCode() is the substring extracted from the scanned barcode.
        // We need the ProductBarcode row so the response DTO shape is consistent.
        // BARCODE  → look up product_barcodes by barcode value (the item-code barcode).
        // PRODUCT_CODE → look up products.code, then return its primary (or first) barcode row.
        return resolveEmbeddedItemCode(companyId, barcode, decode);
    }

    /**
     * Resolves the item-code extracted from an embedded barcode to a ProductBarcode row.
     * Strategy: try BARCODE lookup first (item code is a stored barcode value), then fall back
     * to PRODUCT_CODE (item code is products.code). Both paths are O(index).
     * The original scanned barcode string is used in 404 messages for diagnostics.
     */
    private ProductBarcodeDto resolveEmbeddedItemCode(Long companyId, String scannedBarcode,
                                                   EmbeddedBarcodeDecode decode) {
        // BARCODE path: item code is itself a barcode value stored on a product.
        var byBarcode = barcodes.findByCompanyIdAndBarcode(companyId, decode.itemCode());
        if (byBarcode.isPresent()) {
            return ProductBarcodeDto.fromDecode(byBarcode.get(), decode);
        }
        // PRODUCT_CODE path: item code matches products.code. Weighed goods often have no barcode
        // of their own, so a product without a barcode row still resolves (#494).
        Product product = products.findByCompanyIdAndCode(companyId, decode.itemCode())
                .orElseThrow(() -> new NotFoundException(
                        "Product not found for embedded barcode: " + scannedBarcode));
        return barcodes.findByProductId(product.getId()).stream()
                .min(java.util.Comparator.comparing(b -> b.isPrimary() ? 0 : 1))
                .map(b -> ProductBarcodeDto.fromDecode(b, decode))
                .orElseGet(() -> ProductBarcodeDto.fromDecode(product, scannedBarcode, decode));
    }

    // -------------------------------------------------------------------------
    // Prices
    // -------------------------------------------------------------------------

    @Override
    public ProductPriceDto setPrice(String uid, SetProductPriceRequest req) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());

        // Security: resolve price list scoped to the product's company (SR finding F15).
        var priceList = priceLists.findByCompanyIdAndUid(p.getCompanyId(), req.priceListUid())
                .orElseThrow(() -> new NotFoundException("Price list not found."));

        // ADR-0048 D-1: null/blank unitUid (or a uid that resolves to the product's own base
        // unit) targets the base-unit row (unit_id IS NULL); any other uid must be a configured
        // product_bulk_pack unit for a per-unit (pack-specific) price row.
        UnitOfMeasure unit = resolvePriceUnit(p, req.unitUid());

        // upsert: one price per (product, price_list, unit) — base row when unit is null.
        ProductPrice pp = (unit == null
                ? prices.findByProductIdAndPriceListIdAndUnitIdIsNull(p.getId(), priceList.getId())
                : prices.findByProductIdAndPriceListIdAndUnitId(p.getId(), priceList.getId(), unit.getId()))
                .orElseGet(() -> new ProductPrice(p, priceList, unit, null, actorId()));

        // G-29: the price before this call ("" for a new row), for the leakage feed's price-change
        // line — product_prices keeps no history, so the audit row is the only record of it.
        BigDecimal previousAmount = amountOf(pp.getPrice());
        Money newPrice = MoneyDto.toMoney(req.price());
        // Product Master sends every price again on each save. Only a real change moves updated_at,
        // which "labels for changed prices" reads (#493).
        if (pp.getId() == null || !samePrice(pp.getPrice(), newPrice)) {
            pp.setPrice(newPrice);
            pp.setUpdatedAt(Instant.now());
            pp.setUpdatedBy(actorId());
        }

        ProductPrice saved = prices.save(pp);
        Map<String, Object> priceDetail = new LinkedHashMap<>();
        priceDetail.put("priceListUid", req.priceListUid());
        priceDetail.put("amount", req.price().amount());
        priceDetail.put("currency", req.price().currency());
        priceDetail.put("unit", unit == null ? "BASE" : "PACK");
        priceDetail.put("unitUid", unit == null ? "" : unit.getUid());
        priceDetail.put("previousAmount",
                previousAmount != null ? previousAmount.toPlainString() : "");
        audit.record(AuditEvent.of(AuditActions.PRODUCT_PRICE_SET, "product_prices", p.getId(), p.getUid())
                .detail(priceDetail));
        return ProductPriceDto.from(saved);
    }

    private static boolean samePrice(Money a, Money b) {
        return a != null && a.isPresent() && b != null && b.isPresent()
                && a.getAmount().compareTo(b.getAmount()) == 0
                && a.getCurrency().equals(b.getCurrency());
    }

    @Override
    public void removePrice(String productUid, String priceListUid, String unitUid) {
        Product p = require(productUid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        // Security: scope the price list to the product's company (SR finding F15).
        var priceList = priceLists.findByCompanyIdAndUid(p.getCompanyId(), priceListUid)
                .orElseThrow(() -> new NotFoundException("Price list not found."));

        Long unitId = resolveRemovalUnitId(p, unitUid);
        Optional<ProductPrice> pp = unitId == null
                ? prices.findByProductIdAndPriceListIdAndUnitIdIsNull(p.getId(), priceList.getId())
                : prices.findByProductIdAndPriceListIdAndUnitId(p.getId(), priceList.getId(), unitId);

        // Same drifted shape the resolver now tolerates: a row keyed on the base unit id rather than
        // on NULL, left behind by a base-unit change made before updateByUid started refusing them.
        // resolveRemovalUnitId coerces a base-unit uid to null exactly as the write path does, so
        // Remove looked for the NULL row, found nothing, and — because this is an ifPresent — did
        // nothing at all and said nothing. The row was unsellable AND unremovable: the one screen
        // that could have repaired it had a button that silently no-opped.
        if (pp.isEmpty() && unitId == null) {
            pp = prices.findByProductIdAndPriceListIdAndUnitId(
                    p.getId(), priceList.getId(), p.getBaseUnit().getId());
        }

        pp.ifPresent(price -> {
            prices.delete(price);
            audit.record(AuditEvent.of(AuditActions.PRODUCT_PRICE_REMOVE, "product_prices",
                            p.getId(), p.getUid())
                    .detail(Map.of("priceListUid", priceListUid,
                            "unit", unitId == null ? "BASE" : "PACK")));
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductPriceDto> listPrices(String uid) {
        // Security fix (finding 3)
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        // Ordered the way the walk-in resolver prefers rows (company default list first, then the
        // oldest row, rows that cannot price anything today last) — PRD-01 / POS-12. The deployed
        // OrbixPOS till previews the FIRST row of this listing in the sale currency, so this order is
        // what keeps the price the cashier sees equal to the price the sale posts. Same fields, same
        // rows; only the order is defined (it used to be whatever the database returned).
        return prices.findByProductId(p.getId()).stream()
                .sorted(SellingPriceRules.walkInPreference(calendar.today(p.getCompanyId())))
                .map(ProductPriceDto::from)
                .toList();
    }

    // -------------------------------------------------------------------------
    // Weighed goods (ADR-0044 D-1b)
    // -------------------------------------------------------------------------

    @Override
    public ProductDto setWeighing(String uid, SetProductWeighingRequest req) {
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());

        // Range checks with friendly, field-name-free messages (error-hygiene rule).
        if (req.tareWeight() != null && req.tareWeight().signum() < 0) {
            throw new IllegalArgumentException("Tare weight cannot be negative.");
        }
        if (req.scaleStep() != null && req.scaleStep().signum() <= 0) {
            throw new IllegalArgumentException("Scale step must be greater than zero.");
        }
        if (req.maxSaleWeight() != null && req.maxSaleWeight().signum() <= 0) {
            throw new IllegalArgumentException("Maximum sale weight must be greater than zero.");
        }

        // A weighed product must be priced per weight-unit, so its base unit must be a WEIGHT unit
        // (e.g. kilograms). Validating here means the sale path can trust the flag; misconfiguration
        // is rejected at set-up time with a friendly, actionable message.
        if (req.weighed()
                && (p.getBaseUnit() == null || p.getBaseUnit().getDimensionType() != DimensionType.WEIGHT)) {
            throw new IllegalArgumentException(
                    "A weighed product must use a weight base unit such as kilograms. "
                            + "Set the product's base unit to a weight unit first, then mark it weighed.");
        }

        p.setWeighed(req.weighed());
        // Tare / scale-step / max-weight are only meaningful for a weighed product; clear them when
        // unmarking so a later re-mark starts clean and non-weighed rows never carry stray config.
        p.setTareWeight(req.weighed() ? req.tareWeight() : null);
        p.setScaleStep(req.weighed() ? req.scaleStep() : null);
        p.setMaxSaleWeight(req.weighed() ? req.maxSaleWeight() : null);
        p.setUpdatedAt(Instant.now());
        p.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.PRODUCT_UPDATE, "products", p.getId(), p.getUid())
                .detail(Map.of(
                        "weighed", String.valueOf(req.weighed()),
                        "tareWeight", String.valueOf(p.getTareWeight()),
                        "scaleStep", String.valueOf(p.getScaleStep()),
                        "maxSaleWeight", String.valueOf(p.getMaxSaleWeight()))));
        return toDto(p);
    }

    // -------------------------------------------------------------------------
    // Components
    // -------------------------------------------------------------------------

    /** Setter-injected so hand-built services keep compiling. */
    private com.erp.modules.products.repository.BomRepository boms;

    @org.springframework.beans.factory.annotation.Autowired
    void setBoms(com.erp.modules.products.repository.BomRepository boms) {
        this.boms = boms;
    }

    @Override
    public ProductComponentDto addComponent(String uid, AddComponentRequest req) {
        Product composed = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), composed.getCompanyId());

        Product component = Lookups.orNotFound(
                products.findByUid(req.componentProductUid()), "Product", req.componentProductUid());

        // BR-PROD-05 (archived) + BR-PROD-06 (same company)
        compositionGuard.assertCanAddComponent(composed, component);

        if (components.findByComposedProductIdAndComponentProductId(
                composed.getId(), component.getId()).isPresent()) {
            throw new ConflictException("Component is already part of this product's recipe.");
        }

        ProductComponent line = new ProductComponent(composed, component, req.quantity(), actorId());
        if (req.yieldPercent() != null) {
            line.setYieldPercent(yieldPercent(req.yieldPercent()));
        }
        ProductComponent pc = components.save(line);
        audit.record(AuditEvent.of(AuditActions.PRODUCT_COMPONENT_ADD, "product_components",
                        composed.getId(), composed.getUid())
                .detail(Map.of("componentUid", req.componentProductUid(),
                        "quantity", req.quantity().toPlainString(),
                        "yieldPercent", line.getYieldPercent().toPlainString())));
        return ProductComponentDto.from(pc);
    }

    @Override
    public ProductComponentDto updateComponent(String composedUid, String componentUid,
            com.erp.modules.products.domain.dto.UpdateComponentRequest req) {
        Product composed = require(composedUid);
        scopeGuard.assertCanActIn(RequestContext.get(), composed.getCompanyId());
        Product component = Lookups.orNotFound(
                products.findByUid(componentUid), "Product", componentUid);
        ProductComponent pc = components.findByComposedProductIdAndComponentProductId(
                        composed.getId(), component.getId())
                .orElseThrow(() -> new NotFoundException("This item is not in the recipe."));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("componentUid", componentUid);
        detail.put("previousQuantity", pc.getQuantity().toPlainString());
        detail.put("previousYieldPercent", pc.getYieldPercent().toPlainString());
        pc.setQuantity(req.quantity());
        if (req.yieldPercent() != null) {
            pc.setYieldPercent(yieldPercent(req.yieldPercent()));
        }
        detail.put("quantity", pc.getQuantity().toPlainString());
        detail.put("yieldPercent", pc.getYieldPercent().toPlainString());
        audit.record(AuditEvent.of(AuditActions.PRODUCT_COMPONENT_UPDATE, "product_components",
                composed.getId(), composed.getUid()).detail(detail));
        return ProductComponentDto.from(pc);
    }

    /** Two decimals, as stored; rounding must not turn a tiny yield into none at all. */
    private static BigDecimal yieldPercent(BigDecimal asked) {
        BigDecimal y = asked.setScale(2, java.math.RoundingMode.HALF_UP);
        if (y.signum() <= 0 || y.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("The yield must be above 0 and up to 100 percent.");
        }
        return y;
    }

    private boolean hasRecipe(Long productId) {
        return !components.findByComposedProductId(productId).isEmpty() || hasActiveBom(productId);
    }

    private boolean hasActiveBom(Long productId) {
        return boms.existsByParentProductIdAndStatus(productId,
                com.erp.modules.products.domain.enums.BomStatus.ACTIVE);
    }

    private static void assertCanBeMadeInBatches(Product p, boolean hasRecipe) {
        if (!p.isStockable()) {
            throw new IllegalArgumentException("Only an item kept in stock can be made in batches.");
        }
        if (p.isSerialTracked()) {
            throw new IllegalArgumentException(
                    "An item tracked by serial number cannot be made in batches.");
        }
        if (!hasRecipe) {
            throw new IllegalArgumentException(
                    "Give the item a recipe before marking it as made in batches.");
        }
    }

    @Override
    public void removeComponent(String composedUid, String componentUid) {
        Product composed = require(composedUid);
        scopeGuard.assertCanActIn(RequestContext.get(), composed.getCompanyId());

        Product component = Lookups.orNotFound(
                products.findByUid(componentUid), "Product", componentUid);

        components.findByComposedProductIdAndComponentProductId(composed.getId(), component.getId())
                .ifPresent(pc -> {
                    if (composed.isMadeInBatches() && !hasActiveBom(composed.getId())
                            && components.findByComposedProductId(composed.getId()).size() == 1) {
                        throw new ConflictException("This item is made in batches, so its recipe "
                                + "cannot be empty. Turn off \"made in batches\" first.");
                    }
                    components.delete(pc);
                    audit.record(AuditEvent.of(AuditActions.PRODUCT_COMPONENT_REMOVE,
                                    "product_components", composed.getId(), composed.getUid())
                            .detail(Map.of("componentUid", componentUid)));
                });
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductComponentDto> listComponents(String uid) {
        // Security fix (finding 3)
        Product p = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        return components.findByComposedProductId(p.getId()).stream()
                .map(ProductComponentDto::from)
                .toList();
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private Product require(String uid) {
        return Lookups.orNotFound(products.findByUid(uid), "Product", uid);
    }

    private Long resolveCompanyId(String companyUid) {
        return companies.findByUid(companyUid)
                .map(c -> c.getId())
                .orElseThrow(() -> new NotFoundException("Company not found."));
    }

    /**
     * Hybrid product code: a blank request code auto-assigns the next PROD-#### for the company
     * (FR-PROD-23); a supplied code is trimmed/uppercased and must be unique within the company
     * (BR-PROD-08). The uq_product_company_code constraint is the DB backstop against a race.
     */
    private String resolveCode(Long companyId, String requestedCode) {
        if (requestedCode == null || requestedCode.isBlank()) {
            return codeGen.next(companyId);
        }
        String code = requestedCode.trim().toUpperCase();
        if (products.existsByCompanyIdAndCode(companyId, code)) {
            throw new ConflictException("Product code already exists in this company: " + code);
        }
        return code;
    }

    /**
     * Resolve a UnitOfMeasure uid scoped to {@code companyId} — cross-tenant safe (brief §F15 pattern).
     * Throws NotFoundException (mapped to 404) if the uid belongs to a different company or doesn't exist.
     */
    private UnitOfMeasure resolveUnit(Long companyId, String unitUid) {
        return units.findByCompanyIdAndUid(companyId, unitUid)
                .orElseThrow(() -> new NotFoundException("Unit of measure not found."));
    }

    /**
     * Resolves {@code unitUid} to the unit a price row should be keyed on (ADR-0048 D-1 invariant).
     * Null/blank → {@code null} (the base-unit row, unit_id IS NULL). A uid that resolves to the
     * product's own base unit is coerced to {@code null} too — base prices always live on the NULL
     * row. Any other uid must be a configured {@code product_bulk_pack} unit for this product, else
     * a price for it could never be applied to a line (mirrors {@code computeQtyInBase}'s guard).
     */
    private UnitOfMeasure resolvePriceUnit(Product product, String unitUid) {
        if (unitUid == null || unitUid.isBlank()) {
            return null;
        }
        UnitOfMeasure unit = resolveUnit(product.getCompanyId(), unitUid);
        if (unit.getId().equals(product.getBaseUnit().getId())) {
            return null;
        }
        boolean configuredPack = bulkPacks.findByProductId(product.getId()).stream()
                .anyMatch(bp -> bp.getUnit().getId().equals(unit.getId()));
        if (!configuredPack) {
            throw new IllegalArgumentException(
                    "This unit is not configured for this product. Add it as a bulk pack first, "
                            + "or use the product's base unit.");
        }
        return unit;
    }

    /**
     * Resolves {@code unitUid} to the unit id a price row was keyed on, for removal — same base
     * coercion as {@link #resolvePriceUnit} but without the configured-pack check (a row simply
     * won't exist for a unit that was never a valid price target, so the lookup is a safe no-op).
     */
    private Long resolveRemovalUnitId(Product product, String unitUid) {
        if (unitUid == null || unitUid.isBlank()) {
            return null;
        }
        UnitOfMeasure unit = resolveUnit(product.getCompanyId(), unitUid);
        return unit.getId().equals(product.getBaseUnit().getId()) ? null : unit.getId();
    }

    /**
     * Applies D-10 planning + sourcing fields to a Product.
     * preferredSupplierId is validated to belong to the same company before being set.
     */
    private void applyPlanningFields(Product p, Long companyId,
                                     java.math.BigDecimal reorderLevel,
                                     java.math.BigDecimal reorderQty,
                                     java.math.BigDecimal safetyStock,
                                     java.math.BigDecimal minStock,
                                     java.math.BigDecimal maxStock,
                                     Integer leadTimeDays,
                                     Boolean purchasable,
                                     Long preferredSupplierId) {
        p.setReorderLevel(reorderLevel);
        p.setReorderQty(reorderQty);
        p.setSafetyStock(safetyStock);
        p.setMinStock(minStock);
        p.setMaxStock(maxStock);
        p.setLeadTimeDays(leadTimeDays);
        if (purchasable != null) {
            p.setPurchasable(purchasable);
        }
        if (preferredSupplierId != null) {
            suppliers.findById(preferredSupplierId).ifPresentOrElse(s -> {
                if (!s.getCompanyId().equals(companyId)) {
                    throw new com.erp.platform.common.api.NotFoundException(
                            "The selected supplier was not found in this company.");
                }
                p.setPreferredSupplierId(preferredSupplierId);
            }, () -> {
                throw new com.erp.platform.common.api.NotFoundException(
                        "Supplier not found.");
            });
        } else {
            p.setPreferredSupplierId(null);
        }
    }

    /**
     * PRD-05: update-path planning fields - null means "unchanged" so a screen that does not show
     * a field cannot wipe it; a field named in {@code clearFields} is cleared explicitly.
     */
    private void applyPlanningUpdate(Product p, UpdateProductRequest req) {
        if (req.reorderLevel() != null) {
            p.setReorderLevel(req.reorderLevel());
        } else if (req.clears("reorderLevel")) {
            p.setReorderLevel(null);
        }
        if (req.reorderQty() != null) {
            p.setReorderQty(req.reorderQty());
        } else if (req.clears("reorderQty")) {
            p.setReorderQty(null);
        }
        if (req.safetyStock() != null) {
            p.setSafetyStock(req.safetyStock());
        } else if (req.clears("safetyStock")) {
            p.setSafetyStock(null);
        }
        if (req.minStock() != null) {
            p.setMinStock(req.minStock());
        } else if (req.clears("minStock")) {
            p.setMinStock(null);
        }
        if (req.maxStock() != null) {
            p.setMaxStock(req.maxStock());
        } else if (req.clears("maxStock")) {
            p.setMaxStock(null);
        }
        if (req.leadTimeDays() != null) {
            p.setLeadTimeDays(req.leadTimeDays());
        } else if (req.clears("leadTimeDays")) {
            p.setLeadTimeDays(null);
        }
        if (req.purchasable() != null) {
            p.setPurchasable(req.purchasable());
        }
        if (req.preferredSupplierId() != null) {
            // Same company-scoped validation as create (applyPlanningFields).
            applyPlanningFields(p, p.getCompanyId(), p.getReorderLevel(), p.getReorderQty(),
                    p.getSafetyStock(), p.getMinStock(), p.getMaxStock(), p.getLeadTimeDays(),
                    null, req.preferredSupplierId());
        } else if (req.clears("preferredSupplierId")) {
            p.setPreferredSupplierId(null);
        }
    }

    /**
     * PRD-04: applies the lot/serial/expiry tracking flags (null = keep the current value).
     *
     * <p>Lot and serial tracking are mutually exclusive (DB CHECK chk_product_tracking_exclusive),
     * and expiry dates live on batches, so expiry needs lot tracking.
     *
     * <p>LOT tracking may be switched on with stock on hand (ADR-0083, owner ruling): that stock has
     * no batch until someone gives it one, and it sells as before. SERIAL tracking may be switched on with stock on hand (#488): the units already on the
     * shelf are given their numbers afterwards on the register screen
     * ({@code POST /stock-serials/register}), and none can be sold until it has one.
     */
    private void applyTracking(Product p, Boolean lot, Boolean serial, Boolean expiry) {
        boolean newLot = lot != null ? lot : p.isLotTracked();
        boolean newSerial = serial != null ? serial : p.isSerialTracked();
        boolean newExpiry = expiry != null ? expiry : p.isExpiryTracked();
        if (newLot && newSerial) {
            throw new IllegalArgumentException(
                    "An item can be tracked by batch/lot or by serial number, not both. Choose one.");
        }
        if (newExpiry && !newLot) {
            throw new IllegalArgumentException(
                    "Expiry dates are recorded on batches. Turn on batch/lot tracking to track expiry.");
        }
        p.setLotTracked(newLot);
        p.setSerialTracked(newSerial);
        p.setExpiryTracked(newExpiry);
    }

    /** #488: a warranty of 1 to 120 months, or null for none (V122 CHECK). */
    private static Short warrantyMonths(Integer months) {
        if (months == null) {
            return null;
        }
        if (months < 1 || months > 120) {
            throw new IllegalArgumentException(
                    "Enter a warranty of 1 to 120 months, or leave it empty for no warranty.");
        }
        return months.shortValue();
    }

    /** ADR-0083: 1 to 730 days, or null for the company's setting (V133 CHECK). */
    private static Integer nearExpiryDays(Integer days) {
        if (days != null && (days < 1 || days > 730)) {
            throw new IllegalArgumentException("Enter a warning of 1 to 730 days, or leave it empty "
                    + "to use the company setting.");
        }
        return days;
    }

    /** The amount of {@code m}, or null when no money is set. */
    private static BigDecimal amountOf(Money m) {
        return m != null && m.isPresent() ? m.getAmount() : null;
    }

    /** Equal by value (1000 = 1000.0000); both null counts as equal. */
    private static boolean sameAmount(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String t = value.trim();
        return t.isEmpty() ? null : t;
    }

    /**
     * Defect 6b: rejects a SERVICE product with stockable=true before the DB CHECK
     * ({@code chk_product_service_stockable}) fires a generic constraint error (BR-PROD-01).
     */
    private static void assertServiceNotStockable(ProductType type, boolean stockable) {
        if (ProductType.SERVICE.equals(type) && stockable) {
            // BR-PROD-01
            throw new IllegalArgumentException(
                    "Service products cannot be marked as stockable.");
        }
    }

    private Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }
}
