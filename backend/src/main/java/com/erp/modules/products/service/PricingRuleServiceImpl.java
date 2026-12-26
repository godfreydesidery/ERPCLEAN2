package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.CreateCustomerPriceRequest;
import com.erp.modules.products.domain.dto.CreatePriceTierRequest;
import com.erp.modules.products.domain.dto.CreatePromotionRequest;
import com.erp.modules.products.domain.dto.CustomerPriceDto;
import com.erp.modules.products.domain.dto.PriceTierDto;
import com.erp.modules.products.domain.dto.PromotionDto;
import com.erp.modules.products.domain.entity.CustomerPrice;
import com.erp.modules.products.domain.entity.PriceTier;
import com.erp.modules.products.domain.entity.PriceList;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.Promotion;
import com.erp.modules.products.domain.enums.PromotionEffect;
import com.erp.modules.products.domain.enums.PromotionTarget;
import com.erp.modules.products.domain.dto.PromotionUsageDto;
import com.erp.modules.products.domain.dto.RecordPromotionUsageRequest;
import com.erp.modules.products.domain.entity.PromotionUsage;
import com.erp.modules.products.repository.CustomerPriceRepository;
import com.erp.modules.products.repository.PriceListRepository;
import com.erp.modules.products.repository.PriceTierRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.PromotionRepository;
import com.erp.modules.products.repository.PromotionUsageRepository;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.modules.products.domain.dto.BelowCostItemDto;
import com.erp.modules.products.domain.dto.OfferProductDto;
import com.erp.modules.products.domain.dto.UpdatePromotionRequest;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.security.PermissionResolver;
import java.math.BigDecimal;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.money.CurrencyCode;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CRUD for pricing rules: price tiers, customer prices, promotions (ADR-0029 D-6, FR-SD-09/10/11).
 */
@Service
@Transactional
public class PricingRuleServiceImpl implements PricingRuleService {

    private static final int EVERY_DAY = 127;

    private final PriceTierRepository      tiers;
    private final CustomerPriceRepository  customerPrices;
    private final PromotionRepository      promotions;
    private final PromotionUsageRepository promotionUsages;
    private final ProductRepository        products;
    private final PriceListRepository      priceLists;
    private final CustomerRepository       customers;
    private final CompanyRepository        companies;
    private final ProductBranchGuard       branchGuard;
    private final ScopeGuard               scopeGuard;
    private final AuditService             audit;
    private final UnitOfMeasureRepository  units;
    private final PermissionResolver       permissions;
    private final OfferBelowCostCheck      belowCostCheck;

    public PricingRuleServiceImpl(PriceTierRepository tiers,
                                   CustomerPriceRepository customerPrices,
                                   PromotionRepository promotions,
                                   PromotionUsageRepository promotionUsages,
                                   ProductRepository products,
                                   PriceListRepository priceLists,
                                   CustomerRepository customers,
                                   CompanyRepository companies,
                                   ProductBranchGuard branchGuard,
                                   ScopeGuard scopeGuard,
                                   AuditService audit,
                                   UnitOfMeasureRepository units,
                                   PermissionResolver permissions,
                                   OfferBelowCostCheck belowCostCheck) {
        this.tiers           = tiers;
        this.customerPrices  = customerPrices;
        this.promotions      = promotions;
        this.promotionUsages = promotionUsages;
        this.products        = products;
        this.priceLists      = priceLists;
        this.customers       = customers;
        this.companies       = companies;
        this.branchGuard     = branchGuard;
        this.scopeGuard      = scopeGuard;
        this.audit           = audit;
        this.units           = units;
        this.permissions     = permissions;
        this.belowCostCheck  = belowCostCheck;
    }

    // ---- Price Tiers -----------------------------------------------------------

    @Override
    public PriceTierDto createTier(CreatePriceTierRequest req) {
        Product product = requireProductByUid(req.productUid());
        scopeGuard.assertCanActIn(RequestContext.get(), product.getCompanyId());
        PriceList pl = requirePriceListByUid(req.priceListUid(), product.getCompanyId());

        // Validate no duplicate break floor
        if (tiers.existsDuplicateBreak(product.getId(), pl.getId(), req.minQty(), -1L)) {
            throw new ConflictException("A tier with min_qty " + req.minQty() + " already exists for this product+price_list.");
        }

        PriceTier tier = new PriceTier(
                product.getCompanyId(), product.getId(), pl.getId(),
                req.minQty(), req.unitPriceAmount(), req.currency(),
                actorId());
        if (req.maxQty() != null) {
            if (req.maxQty().compareTo(req.minQty()) < 0) {
                throw new IllegalArgumentException(
                        "The largest quantity cannot be below the smallest quantity.");
            }
            tier.limitTo(req.maxQty());
        }
        tier = tiers.save(tier);

        audit.record(AuditEvent.of(AuditActions.PRICING_TIER_CREATE, "price_tiers", tier.getId(), tier.getUid())
                .detail(Map.of("productId", String.valueOf(product.getId()),
                               "priceListId", String.valueOf(pl.getId()),
                               "minQty", req.minQty().toPlainString())));
        return toDto(tier);
    }

    @Override
    @Transactional(readOnly = true)
    public PriceTierDto getTierByUid(String uid) {
        PriceTier tier = requireTierByUid(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), tier.getCompanyId());
        return toDto(tier);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PriceTierDto> listTiers(Long companyId, Long productId, Long priceListId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return tiers.findByCompanyIdAndProductIdAndPriceListId(companyId, productId, priceListId)
                .stream().map(this::toDto).toList();
    }

    @Override
    public void deactivateTier(String uid) {
        PriceTier tier = requireTierByUid(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), tier.getCompanyId());
        tier.setStatus(MasterStatus.INACTIVE);
        tier.setUpdatedAt(Instant.now());
        tier.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.PRICING_TIER_DEACTIVATE, "price_tiers", tier.getId(), tier.getUid()));
    }

    // ---- Customer Prices -------------------------------------------------------

    @Override
    public CustomerPriceDto createCustomerPrice(CreateCustomerPriceRequest req) {
        Product product = requireProductByUid(req.productUid());
        scopeGuard.assertCanActIn(RequestContext.get(), product.getCompanyId());
        // Scoped to the product's company: another company's customer is "not found".
        var customer = customers.findByCompanyIdAndUid(product.getCompanyId(), req.customerUid())
                .orElseThrow(() -> NotFoundException.of("Customer", req.customerUid()));

        CustomerPrice cp = new CustomerPrice(
                product.getCompanyId(), customer.getId(), product.getId(),
                req.unitPriceAmount(), req.currency(),
                req.effectiveFrom(), req.effectiveTo(),
                actorId());
        cp = customerPrices.save(cp);

        audit.record(AuditEvent.of(AuditActions.CUSTOMER_PRICE_CREATE, "customer_prices", cp.getId(), cp.getUid())
                .detail(Map.of("customerId", String.valueOf(customer.getId()),
                               "productId", String.valueOf(product.getId()))));
        return toDto(cp);
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerPriceDto getCustomerPriceByUid(String uid) {
        CustomerPrice cp = requireCustomerPriceByUid(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), cp.getCompanyId());
        return toDto(cp);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerPriceDto> listCustomerPrices(Long companyId, Long customerId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return customerPrices.findByCompanyIdAndCustomerId(companyId, customerId)
                .stream().map(this::toDto).toList();
    }

    @Override
    public void deactivateCustomerPrice(String uid) {
        CustomerPrice cp = requireCustomerPriceByUid(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), cp.getCompanyId());
        cp.setStatus(MasterStatus.INACTIVE);
        cp.setUpdatedAt(Instant.now());
        cp.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.CUSTOMER_PRICE_DEACTIVATE, "customer_prices", cp.getId(), cp.getUid()));
    }

    // ---- Promotions ------------------------------------------------------------

    @Override
    public PromotionDto createPromotion(CreatePromotionRequest req) {
        var company = requireCompanyId(req.companyUid());
        scopeGuard.assertCanActIn(RequestContext.get(), company);
        if (promotions.existsByCompanyIdAndCode(company, req.code())) {
            throw new ConflictException("An offer with this code already exists.");
        }
        validateOffer(req);
        requireFreeName(company, req.name(), 0L);

        Promotion promo = new Promotion(
                company, req.code(), req.name(),
                req.target(), null, null,
                req.effect(), req.effectValue(),
                req.effectiveFrom(), req.effectiveTo(),
                req.priority(), actorId());
        applyRule(promo, req);
        promo = promotions.save(promo);

        audit.record(AuditEvent.of(AuditActions.PROMOTION_CREATE, "promotions", promo.getId(), promo.getUid())
                .detail(offerDetail(promo)));
        return detailDto(promo);
    }

    @Override
    public PromotionDto updatePromotion(String uid, UpdatePromotionRequest req) {
        Promotion promo = requirePromotionByUid(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), promo.getCompanyId());
        if (promo.getStatus() != MasterStatus.ACTIVE) {
            throw new ConflictException("This offer has been stopped and cannot be changed.");
        }
        CreatePromotionRequest rule = new CreatePromotionRequest(
                null, promo.getCode(), req.name(), req.target(), req.targetProductUid(),
                req.targetCategory(), req.effect(), req.effectValue(), req.effectiveFrom(),
                req.effectiveTo(), req.priority(), req.targetCustomerUid(), req.targetBranchUid(),
                req.minThreshold(), req.usageLimit(), req.couponCode(), req.combinable(),
                req.runDays(), req.startTime(), req.endTime(), req.targetSegment(), req.unitUid(),
                req.buyQty(), req.getQty(), req.targetProductUids(), req.allowBelowCost());
        validateOffer(rule);
        requireFreeName(promo.getCompanyId(), req.name(), promo.getId());
        promo.setName(req.name());
        promo.setTarget(req.target());
        promo.setEffect(req.effect());
        promo.setEffectValue(req.effectValue());
        promo.setEffectiveFrom(req.effectiveFrom());
        promo.setEffectiveTo(req.effectiveTo());
        promo.setPriority(req.priority());
        applyRule(promo, rule);
        promo.setUpdatedAt(Instant.now());
        promo.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.PROMOTION_CREATE, "promotions", promo.getId(), promo.getUid())
                .detail(offerDetail(promo)));
        return detailDto(promo);
    }

    @Override
    @Transactional(readOnly = true)
    public PromotionDto getPromotionByUid(String uid) {
        Promotion promo = requirePromotionByUid(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), promo.getCompanyId());
        return detailDto(promo);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PromotionDto> listPromotions(Long companyId, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return promotions.findByCompanyId(companyId, pageable).map(this::toDto);
    }

    @Override
    public void deactivatePromotion(String uid) {
        Promotion promo = requirePromotionByUid(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), promo.getCompanyId());
        promo.setStatus(MasterStatus.INACTIVE);
        promo.setUpdatedAt(Instant.now());
        promo.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.PROMOTION_DEACTIVATE, "promotions", promo.getId(), promo.getUid()));
    }

    /** Stopped offers keep their names, so past receipts and reports stay clear. */
    private void requireFreeName(Long companyId, String name, Long exceptId) {
        if (promotions.nameTaken(companyId, name, exceptId)) {
            throw new ConflictException("An offer with this name already exists (stopped offers count too). "
                    + "Use another name, for example with the month or year.");
        }
    }

    /** Sets everything an offer can be changed to; every uid is looked up in the offer's company. */
    private void applyRule(Promotion promo, CreatePromotionRequest req) {
        Long company = promo.getCompanyId();
        PromotionTarget target = req.target();
        promo.setTargetProductId(target == PromotionTarget.PRODUCT
                ? productIdIn(company, req.targetProductUid()) : null);
        promo.replaceProductIds(target == PromotionTarget.PRODUCTS
                ? req.targetProductUids().stream().map(u -> productIdIn(company, u)).distinct().toList()
                : List.of());
        promo.setTargetCategory(target == PromotionTarget.CATEGORY ? req.targetCategory() : null);
        promo.setTargetCustomerId(isBlank(req.targetCustomerUid()) ? null
                : customers.findByCompanyIdAndUid(company, req.targetCustomerUid())
                        .orElseThrow(() -> NotFoundException.of("Customer", req.targetCustomerUid()))
                        .getId());
        promo.setTargetBranchId(isBlank(req.targetBranchUid()) ? null
                : branchGuard.resolveAndAssertSameCompany(company, req.targetBranchUid()));
        promo.setTargetSegment(req.targetSegment());
        promo.setMinThreshold(req.minThreshold());
        promo.setUsageLimit(req.usageLimit());
        promo.setCouponCode(isBlank(req.couponCode()) ? null : req.couponCode());
        promo.setCombinable(Boolean.TRUE.equals(req.combinable()));
        promo.setRunDays((short) (req.runDays() == null ? EVERY_DAY : req.runDays()));
        promo.setStartTime(req.startTime());
        promo.setEndTime(req.endTime());
        promo.setUnitId(isBlank(req.unitUid()) ? null
                : units.findByCompanyIdAndUid(company, req.unitUid())
                        .orElseThrow(() -> NotFoundException.of("Unit", req.unitUid()))
                        .getId());
        boolean multiBuy = isMultiBuy(req.effect());
        promo.setBuyQty(multiBuy ? req.buyQty() : null);
        promo.setGetQty(req.effect() == PromotionEffect.BUY_X_GET_Y ? req.getQty() : null);
        promo.setBelowCostAllowedBy(Boolean.TRUE.equals(req.allowBelowCost())
                ? belowCostApprover() : null);
    }

    private Long productIdIn(Long companyId, String productUid) {
        return products.findByCompanyIdAndUid(companyId, productUid)
                .orElseThrow(() -> NotFoundException.of("Product", productUid))
                .getId();
    }

    private Long belowCostApprover() {
        var principal = RequestContext.get();
        if (principal == null || !permissions.hasPermission(
                principal, "SALES.BELOW_COST.OVERRIDE", System.currentTimeMillis())) {
            throw new ForbiddenException(
                    "You do not have permission to allow an offer that sells below cost.");
        }
        return principal.userId();
    }

    private static void validateOffer(CreatePromotionRequest req) {
        require(!req.effectiveTo().isBefore(req.effectiveFrom()),
                "The end date cannot be before the start date.");
        require(req.target() != PromotionTarget.PRODUCT || !isBlank(req.targetProductUid()),
                "Choose the item this offer is for.");
        require(req.target() != PromotionTarget.PRODUCTS
                        || (req.targetProductUids() != null && !req.targetProductUids().isEmpty()),
                "Choose the items this offer is for.");
        require(req.target() != PromotionTarget.CATEGORY || !isBlank(req.targetCategory()),
                "Choose the category this offer is for.");
        require((req.startTime() == null) == (req.endTime() == null),
                "Give both a start time and an end time, or neither.");
        require(req.startTime() == null || !req.startTime().equals(req.endTime()),
                "The start time and end time cannot be the same.");
        require(req.runDays() == null || (req.runDays() >= 1 && req.runDays() <= EVERY_DAY),
                "Choose at least one day of the week.");
        require(req.usageLimit() == null || req.usageLimit() > 0,
                "The number of uses must be above zero.");
        require(req.minThreshold() == null || (req.effect() == PromotionEffect.PERCENT_DISCOUNT
                        && req.minThreshold().signum() > 0),
                "A spending level can only be used with a percentage off, and must be above zero.");
        validateEffect(req);
    }

    private static void validateEffect(CreatePromotionRequest req) {
        BigDecimal value = req.effectValue();
        boolean withinPercent = value.signum() >= 0 && value.compareTo(BigDecimal.valueOf(100)) <= 0;
        switch (req.effect()) {
            case PERCENT_DISCOUNT -> require(withinPercent, "The percentage must be between 0 and 100.");
            case BUY_X_GET_Y -> {
                require(isWholeAtLeast(req.buyQty(), 1) && isWholeAtLeast(req.getQty(), 1),
                        "Give whole quantities for what is bought and what is given.");
                require(withinPercent && value.signum() > 0,
                        "The percentage off must be above 0 and at most 100.");
            }
            case N_FOR_PRICE -> {
                require(isWholeAtLeast(req.buyQty(), 2), "Give a whole quantity of two or more.");
                require(value.signum() > 0, "The price must be above zero.");
            }
            case AMOUNT_DISCOUNT, OVERRIDE_PRICE -> require(value.signum() >= 0,
                    "The amount cannot be negative.");
        }
    }

    private static boolean isWholeAtLeast(BigDecimal quantity, int smallest) {
        return quantity != null && quantity.stripTrailingZeros().scale() <= 0
                && quantity.compareTo(BigDecimal.valueOf(smallest)) >= 0
                && quantity.compareTo(BigDecimal.valueOf(1000)) <= 0;
    }

    private static boolean isMultiBuy(PromotionEffect effect) {
        return effect == PromotionEffect.BUY_X_GET_Y || effect == PromotionEffect.N_FOR_PRICE;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static Map<String, Object> offerDetail(Promotion promo) {
        return Map.of("code", promo.getCode(),
                "effect", promo.getEffect().name(),
                "effectValue", promo.getEffectValue().toPlainString(),
                "belowCostAllowed", promo.getBelowCostAllowedBy() != null);
    }

    /**
     * Records a single redemption of a promotion and enforces its {@code usage_limit} (P2 D5,
     * ADR-0041 D5). Exposed so the sales side can call this when it applies a promotion to a
     * document — the products module owns the {@code promotion_usages} append-only log.
     *
     * <p>Enforcement: when the promotion has a non-null {@code usage_limit}, the count of existing
     * redemptions must be strictly below the limit before a new row is recorded; otherwise a
     * {@link ConflictException} is thrown (no row is written). The customer is optional
     * (anonymous/walk-in).
     */
    @Override
    public PromotionUsageDto recordUsage(RecordPromotionUsageRequest req) {
        Promotion promo = requirePromotionByUid(req.promotionUid());
        scopeGuard.assertCanActIn(RequestContext.get(), promo.getCompanyId());

        Integer limit = promo.getUsageLimit();
        if (limit != null && promotionUsages.countByCompanyIdAndPromotionIdAndReversedAtIsNull(
                promo.getCompanyId(), promo.getId()) >= limit) {
            throw new ConflictException(
                    "Promotion " + promo.getCode() + " has reached its usage limit of " + limit + ".");
        }

        Long customerId = null;
        if (req.customerUid() != null && !req.customerUid().isBlank()) {
            customerId = customers.findByCompanyIdAndUid(promo.getCompanyId(), req.customerUid())
                    .orElseThrow(() -> NotFoundException.of("Customer", req.customerUid()))
                    .getId();
        }

        PromotionUsage usage = new PromotionUsage(
                promo.getCompanyId(), promo.getId(), customerId,
                actorId(), req.orderUid(), req.amount());
        usage = promotionUsages.save(usage);
        return PromotionUsageDto.from(usage);
    }

    // ---- helpers ---------------------------------------------------------------

    private PriceTier requireTierByUid(String uid) {
        return tiers.findByUid(uid).orElseThrow(() -> NotFoundException.of("PriceTier", uid));
    }

    private CustomerPrice requireCustomerPriceByUid(String uid) {
        return customerPrices.findByUid(uid).orElseThrow(() -> NotFoundException.of("CustomerPrice", uid));
    }

    private Promotion requirePromotionByUid(String uid) {
        return promotions.findByUid(uid).orElseThrow(() -> NotFoundException.of("Promotion", uid));
    }

    private Product requireProductByUid(String uid) {
        return products.findByUid(uid).orElseThrow(() -> NotFoundException.of("Product", uid));
    }

    private PriceList requirePriceListByUid(String uid, Long companyId) {
        return priceLists.findByCompanyIdAndUid(companyId, uid).orElseThrow(() -> NotFoundException.of("PriceList", uid));
    }

    private Long requireCompanyId(String companyUid) {
        return companies.findByUid(companyUid)
                .orElseThrow(() -> NotFoundException.of("Company", companyUid))
                .getId();
    }

    private Long actorId() {
        var principal = RequestContext.get();
        return (principal != null) ? principal.userId() : null;
    }

    private PriceTierDto toDto(PriceTier t) {
        return new PriceTierDto(t.getId(), t.getUid(), t.getCompanyId(),
                t.getProductId(), t.getPriceListId(),
                t.getMinQty(), t.getMaxQty(), t.getUnitPriceAmount(), CurrencyCode.value(t.getCurrency()), t.getStatus());
    }

    private CustomerPriceDto toDto(CustomerPrice cp) {
        return new CustomerPriceDto(cp.getId(), cp.getUid(), cp.getCompanyId(),
                cp.getCustomerId(), cp.getProductId(),
                cp.getUnitPriceAmount(), CurrencyCode.value(cp.getCurrency()),
                cp.getEffectiveFrom(), cp.getEffectiveTo(), cp.getStatus());
    }

    /** One offer in full, with the items it would sell at or below cost. */
    private PromotionDto detailDto(Promotion p) {
        return toDto(p, belowCostCheck.itemsBelowCost(p));
    }

    private PromotionDto toDto(Promotion p) {
        return toDto(p, List.of());
    }

    private PromotionDto toDto(Promotion p, List<BelowCostItemDto> belowCostItems) {
        Long company = p.getCompanyId();
        List<Long> targetIds = p.getTargetProductId() != null
                ? List.of(p.getTargetProductId()) : List.copyOf(p.getProductIds());
        List<OfferProductDto> targets = targetIds.stream()
                .flatMap(id -> products.findByCompanyIdAndId(company, id).stream())
                .map(x -> new OfferProductDto(x.getId(), x.getUid(), x.getName()))
                .toList();
        String unitUid = p.getUnitId() == null ? null : units
                .findByCompanyIdAndId(company, p.getUnitId())
                .map(u -> u.getUid()).orElse(null);
        String customerUid = p.getTargetCustomerId() == null ? null : customers
                .findByCompanyIdAndId(company, p.getTargetCustomerId())
                .map(c -> c.getUid()).orElse(null);
        String branchUid = p.getTargetBranchId() == null ? null
                : branchGuard.uidOf(company, p.getTargetBranchId());
        return new PromotionDto(p.getId(), p.getUid(), p.getCompanyId(),
                p.getCode(), p.getName(), p.getTarget(),
                p.getTargetProductId(), p.getTargetCategory(),
                p.getEffect(), p.getEffectValue(),
                p.getEffectiveFrom(), p.getEffectiveTo(),
                p.getPriority(),
                p.getTargetCustomerId(), p.getTargetBranchId(),
                p.getMinThreshold(), p.getUsageLimit(),
                p.getCouponCode(), p.isCombinable(),
                p.getStatus(),
                p.getRunDays(), p.getStartTime(), p.getEndTime(), p.getTargetSegment(),
                p.getUnitId(), unitUid, p.getBuyQty(), p.getGetQty(),
                targets, customerUid, branchUid,
                p.getBelowCostAllowedBy() != null, belowCostItems,
                promotionUsages
                        .countByCompanyIdAndPromotionIdAndReversedAtIsNull(company, p.getId()));
    }
}
