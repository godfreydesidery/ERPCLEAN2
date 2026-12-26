package com.erp.modules.products.service;

import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.products.domain.dto.AddBarcodeRequest;
import com.erp.modules.products.domain.dto.CreateBulkPackRequest;
import com.erp.modules.products.domain.dto.CreateProductAttributeRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreateVariantGroupRequest;
import com.erp.modules.products.domain.dto.GenerateVariantsRequest;
import com.erp.modules.products.domain.dto.LinkVariantRequest;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SaveAttributeValueRequest;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.dto.SetProductWeighingRequest;
import com.erp.modules.products.domain.dto.UpdateVariantGridRequest;
import com.erp.modules.products.domain.dto.UpdateVariantGroupRequest;
import com.erp.modules.products.domain.dto.VariantAttributeDto;
import com.erp.modules.products.domain.dto.VariantGroupDto;
import com.erp.modules.products.domain.dto.VariantLabelRow;
import com.erp.modules.products.domain.entity.PriceList;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.ProductAttribute;
import com.erp.modules.products.domain.entity.ProductAttributeValue;
import com.erp.modules.products.domain.entity.ProductBarcode;
import com.erp.modules.products.domain.entity.ProductBranch;
import com.erp.modules.products.domain.entity.ProductBulkPack;
import com.erp.modules.products.domain.entity.ProductVariant;
import com.erp.modules.products.domain.entity.ProductVariantGroup;
import com.erp.modules.products.domain.entity.ProductVariantGroupAttribute;
import com.erp.modules.products.domain.entity.ProductVariantValue;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.repository.PriceListRepository;
import com.erp.modules.products.repository.ProductAttributeRepository;
import com.erp.modules.products.repository.ProductAttributeValueRepository;
import com.erp.modules.products.repository.ProductBarcodeRepository;
import com.erp.modules.products.repository.ProductBranchRepository;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.modules.products.repository.ProductPriceRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.ProductVariantGroupAttributeRepository;
import com.erp.modules.products.repository.ProductVariantGroupRepository;
import com.erp.modules.products.repository.ProductVariantRepository;
import com.erp.modules.products.repository.ProductVariantValueRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ProductVariantServiceImpl implements ProductVariantService {

    private static final int MAX_NAME = 200;
    private static final long NONE = -1L;

    /** 64GB before 128GB, then Black before Blue: attribute by attribute, in naming order. */
    private static final Comparator<List<VariantAttributeDto>> BY_VALUES = (x, y) -> {
        for (int i = 0; i < Math.min(x.size(), y.size()); i++) {
            int c = Comparator.comparingInt(VariantAttributeDto::sortOrder)
                    .thenComparing(VariantAttributeDto::value).compare(x.get(i), y.get(i));
            if (c != 0) {
                return c;
            }
        }
        return 0;
    };

    private final ProductService productService;
    private final ProductRepository products;
    private final ProductBranchRepository productBranches;
    private final ProductBulkPackRepository bulkPacks;
    private final ProductBarcodeRepository barcodes;
    private final ProductPriceRepository prices;
    private final PriceListRepository priceLists;
    private final ProductAttributeRepository attributes;
    private final ProductAttributeValueRepository values;
    private final ProductVariantGroupRepository groups;
    private final ProductVariantGroupAttributeRepository groupAttributes;
    private final ProductVariantRepository variants;
    private final ProductVariantValueRepository variantValues;
    private final CompanyRepository companies;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;
    private final ProductAttributeService attributeService;

    /** Set by Spring; absent in hand-built unit tests. */
    private ProductMedicineSource medicines;

    @org.springframework.beans.factory.annotation.Autowired
    void setMedicines(ProductMedicineSource medicines) {
        this.medicines = medicines;
    }

    public ProductVariantServiceImpl(ProductService productService, ProductRepository products,
                                     ProductBranchRepository productBranches,
                                     ProductBulkPackRepository bulkPacks,
                                     ProductBarcodeRepository barcodes,
                                     ProductPriceRepository prices,
                                     PriceListRepository priceLists,
                                     ProductAttributeRepository attributes,
                                     ProductAttributeValueRepository values,
                                     ProductVariantGroupRepository groups,
                                     ProductVariantGroupAttributeRepository groupAttributes,
                                     ProductVariantRepository variants,
                                     ProductVariantValueRepository variantValues,
                                     CompanyRepository companies, ScopeGuard scopeGuard,
                                     AuditService audit,
                                     ProductAttributeService attributeService) {
        this.productService = productService;
        this.products = products;
        this.productBranches = productBranches;
        this.bulkPacks = bulkPacks;
        this.barcodes = barcodes;
        this.prices = prices;
        this.priceLists = priceLists;
        this.attributes = attributes;
        this.values = values;
        this.groups = groups;
        this.groupAttributes = groupAttributes;
        this.variants = variants;
        this.variantValues = variantValues;
        this.companies = companies;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
        this.attributeService = attributeService;
    }

    // ---- groups ---------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Page<VariantGroupDto> list(Long companyId, String q, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Page<ProductVariantGroup> page =
                groups.search(companyId, q == null ? "" : q.trim(), pageable);
        List<Long> ids = page.getContent().stream().map(ProductVariantGroup::getId).toList();
        if (ids.isEmpty()) {
            return page.map(g -> dto(g, List.of(), 0, null));
        }
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : variants.countByGroup(companyId, ids)) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        Map<Long, List<VariantGroupDto.Attribute>> byGroup = attributesOf(companyId, ids);
        return page.map(g -> dto(g, byGroup.getOrDefault(g.getId(), List.of()),
                counts.getOrDefault(g.getId(), 0L), null));
    }

    @Override
    @Transactional(readOnly = true)
    public VariantGroupDto get(String uid) {
        return detail(require(uid));
    }

    @Override
    public VariantGroupDto create(CreateVariantGroupRequest req) {
        Long companyId = companies.findByUid(req.companyUid()).map(Company::getId)
                .orElseThrow(() -> new NotFoundException("Company not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        String name = req.name().trim();
        assertNameFree(companyId, name, NONE);

        List<String> uids = List.copyOf(new LinkedHashSet<>(req.attributeUids()));
        Map<String, ProductAttribute> found = attributes.findByCompanyIdAndUidIn(companyId, uids)
                .stream().collect(Collectors.toMap(ProductAttribute::getUid, a -> a));
        List<ProductAttribute> chosen = new ArrayList<>();
        for (String attributeUid : uids) {
            ProductAttribute a = found.get(attributeUid);
            if (a == null) {
                throw new NotFoundException("Attribute not found.");
            }
            chosen.add(a);
        }
        return detail(createGroup(companyId, name, chosen));
    }

    private ProductVariantGroup createGroup(Long companyId, String name,
                                            List<ProductAttribute> chosen) {
        ProductVariantGroup g = groups.save(new ProductVariantGroup(companyId, name, actorId()));
        short position = 0;
        for (ProductAttribute a : chosen) {
            if (a.getStatus() != MasterStatus.ACTIVE) {
                throw new IllegalArgumentException(a.getName() + " is no longer in use.");
            }
            groupAttributes.save(
                    new ProductVariantGroupAttribute(companyId, g.getId(), a.getId(), position++));
        }
        audit.record(AuditEvent.of(AuditActions.VARIANT_GROUP_CREATE, "product_variant_groups",
                g.getId(), g.getUid()).detail(Map.of("name", name)));
        return g;
    }

    @Override
    public VariantGroupDto update(String uid, UpdateVariantGroupRequest req) {
        ProductVariantGroup g = require(uid);
        String name = req.name().trim();
        assertNameFree(g.getCompanyId(), name, g.getId());
        g.setName(name);
        if (req.status() != null) {
            g.setStatus(req.status());
        }
        g.setUpdatedAt(Instant.now());
        g.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.VARIANT_GROUP_UPDATE, "product_variant_groups",
                g.getId(), g.getUid())
                .detail(Map.of("name", name, "status", g.getStatus().name())));
        return detail(g);
    }

    // ---- variants -------------------------------------------------------------------------

    @Override
    public VariantGroupDto generate(String uid, GenerateVariantsRequest req) {
        ProductVariantGroup g = requireActive(uid);
        Company company = companies.findScopedById(g.getCompanyId())
                .orElseThrow(() -> new NotFoundException("Company not found."));
        Product source = blank(req.copyFromProductUid()) ? null
                : products(g.getCompanyId(), List.of(req.copyFromProductUid()))
                        .get(req.copyFromProductUid());
        if (source == null && req.settings() == null) {
            throw new IllegalArgumentException(
                    "Choose a product to copy the settings from, or fill them in.");
        }
        String currency = currency(req.currency(), company);
        for (GenerateVariantsRequest.Row row : req.variants()) {
            List<ProductAttributeValue> chosen = chosenValues(g, row.valueUids());
            assertFree(g, chosen);
            String name = blank(row.name()) ? defaultName(g, chosen) : row.name().trim();
            if (name.length() > MAX_NAME) {
                throw new IllegalArgumentException("This name is too long: " + name);
            }
            // The one place products are created, so codes, unique names, audit and the plan's
            // product limit apply here too.
            ProductDto p = productService.create(source != null
                    ? copyOf(source, company, row.code(), name)
                    : fromSettings(req.settings(), company, row.code(), name, currency));
            if (source != null) {
                copyDetails(source, p);
            }
            record(g, p.id(), chosen);
            setPrice(company, p.id(), p.uid(), req.priceListUid(), row.price(), req.currency());
            if (!blank(row.barcode())) {
                addBarcode(g.getCompanyId(), p.uid(), p.name(), List.of(), row.barcode());
            }
        }
        return detail(g);
    }

    @Override
    public VariantGroupDto link(String uid, LinkVariantRequest req) {
        ProductVariantGroup g = requireActive(uid);
        Product p = products(g.getCompanyId(), List.of(req.productUid())).get(req.productUid());
        if (variants.findByCompanyIdAndProductId(g.getCompanyId(), p.getId()).isPresent()) {
            throw new ConflictException(p.getName() + " is already in a variant group.");
        }
        addMember(g, p, req.valueUids());
        return detail(g);
    }

    private void addMember(ProductVariantGroup g, Product p, List<String> valueUids) {
        List<ProductAttributeValue> chosen = chosenValues(g, valueUids);
        assertFree(g, chosen);
        record(g, p.getId(), chosen);
        audit.record(AuditEvent.of(AuditActions.VARIANT_GROUP_LINK, "product_variant_groups",
                g.getId(), g.getUid()).detail(Map.of("productUid", p.getUid())));
    }

    // ---- by name (spreadsheet import) ------------------------------------------------------

    @Override
    public void assignByName(Long companyId, String productUid, String groupName,
                             Map<String, String> attributeValues) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Product p = products(companyId, List.of(productUid)).get(productUid);
        ProductVariantGroup g = groups.findByName(companyId, groupName).orElse(null);
        ProductVariant current =
                variants.findByCompanyIdAndProductId(companyId, p.getId()).orElse(null);
        if (current != null && (g == null || !current.getGroupId().equals(g.getId()))) {
            throw new ConflictException(p.getName() + " is already in another variant group. "
                    + "Take it out of that group on the Variants screen first.");
        }
        List<ProductAttribute> ofGroup = g == null ? null : attributesFor(g, attributeValues);
        if (current != null) {
            if (!current.getVariantKey().equals(existingKey(ofGroup, attributeValues))) {
                throw new ConflictException(p.getName() + " is already in " + g.getName()
                        + " with different attribute values. Take it out of the group on the "
                        + "Variants screen first.");
            }
            return;
        }
        if (g == null) {
            ofGroup = attributeValues.keySet().stream()
                    .map(name -> findOrCreateAttribute(companyId, name)).toList();
            g = createGroup(companyId, groupName.trim(), ofGroup);
        } else {
            requireActive(g.getUid());
        }
        List<String> valueUids = new ArrayList<>();
        for (ProductAttribute a : ofGroup) {
            valueUids.add(findOrCreateValue(a, valueFor(a, attributeValues)).getUid());
        }
        addMember(g, p, valueUids);
    }

    /** The group's own attributes, refused unless the file names exactly those. */
    private List<ProductAttribute> attributesFor(ProductVariantGroup g, Map<String, String> given) {
        List<Long> ids = groupAttributes
                .findByCompanyIdAndGroupIdInOrderByPositionAsc(g.getCompanyId(), List.of(g.getId()))
                .stream().map(ProductVariantGroupAttribute::getAttributeId).toList();
        Map<Long, ProductAttribute> byId = attributes.findByCompanyIdAndIdIn(g.getCompanyId(), ids)
                .stream().collect(Collectors.toMap(ProductAttribute::getId, a -> a));
        List<ProductAttribute> own = ids.stream().map(byId::get).toList();
        if (own.size() != given.size() || own.stream().anyMatch(a -> valueFor(a, given) == null)) {
            throw new IllegalArgumentException(g.getName() + " varies by " + own.stream()
                    .map(ProductAttribute::getName).collect(Collectors.joining(" and "))
                    + ". Give one value for each of these, and no others.");
        }
        return own;
    }

    private static String valueFor(ProductAttribute a, Map<String, String> given) {
        return given.entrySet().stream()
                .filter(e -> e.getKey().trim().equalsIgnoreCase(a.getName().trim()))
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    /** The variant key these values would give; empty when one of them does not exist yet. */
    private String existingKey(List<ProductAttribute> ofGroup, Map<String, String> given) {
        List<ProductAttributeValue> found = new ArrayList<>();
        for (ProductAttribute a : ofGroup) {
            values.findByValue(a.getCompanyId(), a.getId(), valueFor(a, given))
                    .ifPresent(found::add);
        }
        return found.size() == ofGroup.size() ? key(found) : "";
    }

    private ProductAttribute findOrCreateAttribute(Long companyId, String name) {
        return attributes.findByName(companyId, name).orElseGet(() -> {
            Company company = companies.findScopedById(companyId)
                    .orElseThrow(() -> new NotFoundException("Company not found."));
            attributeService.create(
                    new CreateProductAttributeRequest(company.getUid(), name.trim(), null));
            return attributes.findByName(companyId, name)
                    .orElseThrow(() -> new NotFoundException("Attribute not found."));
        });
    }

    private ProductAttributeValue findOrCreateValue(ProductAttribute a, String value) {
        return values.findByValue(a.getCompanyId(), a.getId(), value).orElseGet(() -> {
            attributeService.addValue(a.getUid(),
                    new SaveAttributeValueRequest(value.trim(), null, null));
            return values.findByValue(a.getCompanyId(), a.getId(), value)
                    .orElseThrow(() -> new NotFoundException("Value not found."));
        });
    }

    @Override
    public VariantGroupDto unlink(String uid, String productUid) {
        ProductVariantGroup g = require(uid);
        Product p = products(g.getCompanyId(), List.of(productUid)).get(productUid);
        ProductVariant v = variants.findByCompanyIdAndProductId(g.getCompanyId(), p.getId())
                .filter(x -> x.getGroupId().equals(g.getId()))
                .orElseThrow(() -> new NotFoundException(p.getName() + " is not in this group."));
        variantValues.deleteByCompanyIdAndProductId(g.getCompanyId(), p.getId());
        variantValues.flush();
        variants.delete(v);
        audit.record(AuditEvent.of(AuditActions.VARIANT_GROUP_UNLINK, "product_variant_groups",
                g.getId(), g.getUid()).detail(Map.of("productUid", p.getUid())));
        variants.flush();
        return detail(g);
    }

    @Override
    public VariantGroupDto updateGrid(String uid, UpdateVariantGridRequest req) {
        ProductVariantGroup g = require(uid);
        Company company = companies.findScopedById(g.getCompanyId())
                .orElseThrow(() -> new NotFoundException("Company not found."));
        Map<String, Product> inGroup = variants.findProductsOfGroup(g.getCompanyId(), g.getId())
                .stream().collect(Collectors.toMap(Product::getUid, p -> p));
        Map<Long, List<ProductBarcode>> codes = barcodesOf(g.getCompanyId(), inGroup.values());
        for (UpdateVariantGridRequest.Row row : req.rows()) {
            Product p = inGroup.get(row.productUid());
            if (p == null) {
                throw new NotFoundException("One of the products is no longer in this group.");
            }
            setPrice(company, p.getId(), p.getUid(), req.priceListUid(), row.price(),
                    req.currency());
            if (!blank(row.barcode())) {
                List<ProductBarcode> existing = codes.getOrDefault(p.getId(), List.of());
                if (ownBarcode(p, existing) != null) {
                    throw new ConflictException(p.getName()
                            + " already has a barcode. Change it on the product itself.");
                }
                addBarcode(g.getCompanyId(), p.getUid(), p.getName(), existing, row.barcode());
            } else if (Boolean.TRUE.equals(row.generateBarcode())) {
                productService.generateBarcode(p.getUid());
            }
        }
        return detail(g);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductDto> sellableHere(String uid) {
        ProductVariantGroup g = require(uid);
        RequestContext.Principal who = RequestContext.get();
        List<ProductDto> found = variants.findSellableOfGroupAt(g.getCompanyId(), g.getId(),
                        who == null || who.branchId() == null ? NONE : who.branchId())
                .stream().map(ProductDto::from).toList();
        if (medicines != null) {
            found = medicines.attach(g.getCompanyId(), found);
        }
        return withVariants(g.getCompanyId(), found).stream()
                .sorted(Comparator.comparing(
                        p -> p.attributes() == null ? List.of() : p.attributes(), BY_VALUES))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductDto> withVariants(Long companyId, List<ProductDto> products) {
        if (products.isEmpty()) {
            return products;
        }
        Map<Long, List<VariantLabelRow>> rows = variants
                .findLabels(companyId, products.stream().map(ProductDto::id).toList()).stream()
                .collect(Collectors.groupingBy(VariantLabelRow::productId));
        if (rows.isEmpty()) {
            return products;
        }
        return products.stream().map(p -> {
            List<VariantLabelRow> mine = rows.get(p.id());
            return mine == null ? p : p.withVariant(mine.get(0).groupUid(),
                    mine.get(0).groupName(), attributeDtos(mine));
        }).toList();
    }

    // ---- creating a variant ---------------------------------------------------------------

    private static CreateProductRequest copyOf(Product s, Company company, String code, String name) {
        return new CreateProductRequest(company.getUid(), code, name, s.getDescription(),
                s.getType(), s.isSellable(), s.isStockable(), s.getBaseUnit().getUid(),
                MoneyDto.from(s.getCost()), s.getVatStatus(), s.getReorderLevel(), s.getReorderQty(),
                s.getSafetyStock(), s.getMinStock(), s.getMaxStock(), s.getLeadTimeDays(),
                s.isPurchasable(), s.getPreferredSupplierId(), s.getRestrictedKind(),
                s.getCategory(), s.getBrand(), s.getManufacturer(), s.getHsCode(), s.getImageUrl(),
                s.getNotes(), s.isLotTracked(), s.isSerialTracked(), s.isExpiryTracked(), null,
                s.getWarrantyMonths() == null ? null : s.getWarrantyMonths().intValue(),
                s.getNearExpiryDays());
    }

    private static CreateProductRequest fromSettings(GenerateVariantsRequest.Settings s,
                                                     Company company, String code, String name,
                                                     String currency) {
        return new CreateProductRequest(company.getUid(), code, name, null, ProductType.GOODS, true,
                true, s.baseUnitUid(),
                s.cost() == null ? null : new MoneyDto(s.cost().toPlainString(), currency),
                s.vatStatus(), null, null, null, null, null, null, null, null, null, s.category(),
                s.brand(), null, null, null, null, null, s.serialTracked(), null, null);
    }

    /** Weighing, packs and where it is sold; never the source's prices, branch prices or stock. */
    private void copyDetails(Product source, ProductDto created) {
        if (source.isWeighed()) {
            productService.setWeighing(created.uid(), new SetProductWeighingRequest(true,
                    source.getTareWeight(), source.getScaleStep(), source.getMaxSaleWeight()));
        }
        for (ProductBulkPack pack : bulkPacks.findByProductId(source.getId())) {
            // Left behind when the base unit was changed to what used to be a pack.
            if (!pack.getUnit().getId().equals(source.getBaseUnit().getId())) {
                productService.addBulkPack(created.uid(), new CreateBulkPackRequest(
                        pack.getUnit().getUid(), pack.getFactorToBase()));
            }
        }
        List<ProductBranch> menu = productBranches.findByProductId(source.getId());
        if (!menu.isEmpty()) {
            Product p = products.findByCompanyIdAndId(source.getCompanyId(), created.id())
                    .orElseThrow(() -> new NotFoundException("Product not found."));
            for (ProductBranch row : menu) {
                ProductBranch copy = new ProductBranch(p, row.getBranchId(), actorId());
                copy.setActive(row.isActive());
                copy.setReorderLevel(row.getReorderLevel());
                productBranches.save(copy);
            }
        }
    }

    /** The variant and its values, always written together. */
    private void record(ProductVariantGroup g, Long productId, List<ProductAttributeValue> chosen) {
        // Flushed: the value rows below point at it.
        variants.saveAndFlush(new ProductVariant(g.getCompanyId(), productId, g.getId(),
                key(chosen), actorId()));
        for (ProductAttributeValue v : chosen) {
            variantValues.save(new ProductVariantValue(g.getCompanyId(), productId,
                    v.getAttributeId(), v.getId()));
        }
    }

    /** Without a currency of its own, a price keeps the one it had, then takes the list's. */
    private void setPrice(Company company, Long productId, String productUid, String priceListUid,
                          BigDecimal price, String asked) {
        if (price == null) {
            return;
        }
        if (blank(priceListUid)) {
            throw new IllegalArgumentException("Choose the price list the prices are for.");
        }
        String currency = asked;
        if (blank(asked)) {
            PriceList list = priceLists.findByCompanyIdAndUid(company.getId(), priceListUid)
                    .orElseThrow(() -> new NotFoundException("Price list not found."));
            currency = prices.findByProductIdAndPriceListIdAndUnitIdIsNull(productId, list.getId())
                    .map(row -> MoneyDto.from(row.getPrice())).map(MoneyDto::currency)
                    .orElseGet(() -> list.getCurrency() == null ? company.getBaseCurrency()
                            : list.getCurrency().value());
        }
        productService.setPrice(productUid, new SetProductPriceRequest(priceListUid,
                new MoneyDto(price.toPlainString(), currency)));
    }

    private void addBarcode(Long companyId, String productUid, String productName,
                            List<ProductBarcode> existing, String raw) {
        String code = raw.trim();
        barcodes.findByCompanyIdAndBarcode(companyId, code).ifPresent(b -> {
            throw new ConflictException("Barcode " + code + " for " + productName
                    + " is already used by " + b.getProduct().getName() + ".");
        });
        productService.addBarcode(productUid, new AddBarcodeRequest(code,
                existing.stream().noneMatch(ProductBarcode::isPrimary)));
    }

    // ---- checks ---------------------------------------------------------------------------

    /** One value for every attribute of the group, in naming order; anything else is refused. */
    private List<ProductAttributeValue> chosenValues(ProductVariantGroup g, List<String> uids) {
        Map<Long, ProductAttributeValue> byAttribute = new HashMap<>();
        for (ProductAttributeValue v : values.findByCompanyIdAndUidIn(g.getCompanyId(), uids)) {
            if (v.getStatus() != MasterStatus.ACTIVE) {
                throw new IllegalArgumentException(v.getValue() + " is no longer in use.");
            }
            byAttribute.put(v.getAttributeId(), v);
        }
        List<Long> wanted = groupAttributes
                .findByCompanyIdAndGroupIdInOrderByPositionAsc(g.getCompanyId(), List.of(g.getId()))
                .stream().map(ProductVariantGroupAttribute::getAttributeId).toList();
        if (uids.size() != wanted.size() || byAttribute.size() != wanted.size()
                || !byAttribute.keySet().containsAll(wanted)) {
            throw new IllegalArgumentException(
                    "Choose one value for each attribute of " + g.getName() + ".");
        }
        return wanted.stream().map(byAttribute::get).toList();
    }

    private void assertFree(ProductVariantGroup g, List<ProductAttributeValue> chosen) {
        if (variants.existsByCompanyIdAndGroupIdAndVariantKey(g.getCompanyId(), g.getId(),
                key(chosen))) {
            throw new ConflictException(defaultName(g, chosen) + " is already in this group.");
        }
    }

    private static String key(List<ProductAttributeValue> chosen) {
        return chosen.stream().map(ProductAttributeValue::getId).sorted().map(String::valueOf)
                .collect(Collectors.joining("-"));
    }

    private static String defaultName(ProductVariantGroup g, List<ProductAttributeValue> chosen) {
        return g.getName() + " " + chosen.stream().map(ProductAttributeValue::getValue)
                .collect(Collectors.joining(" "));
    }

    private void assertNameFree(Long companyId, String name, Long exceptId) {
        if (groups.nameTaken(companyId, name, exceptId)) {
            throw new ConflictException("There is already a variant group called " + name + ".");
        }
    }

    /** By uid; refuses when any is missing or belongs to another company. */
    private Map<String, Product> products(Long companyId, List<String> uids) {
        Map<String, Product> found = products.findByCompanyIdAndUidIn(companyId, uids).stream()
                .collect(Collectors.toMap(Product::getUid, p -> p));
        if (!found.keySet().containsAll(uids)) {
            throw new NotFoundException("Product not found.");
        }
        return found;
    }

    private ProductVariantGroup require(String uid) {
        ProductVariantGroup g = groups.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("Variant group not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), g.getCompanyId());
        return g;
    }

    private ProductVariantGroup requireActive(String uid) {
        ProductVariantGroup g = require(uid);
        if (g.getStatus() != MasterStatus.ACTIVE) {
            throw new IllegalArgumentException(
                    g.getName() + " is archived. Restore it to add variants.");
        }
        return g;
    }

    // ---- reading --------------------------------------------------------------------------

    private VariantGroupDto detail(ProductVariantGroup g) {
        Long companyId = g.getCompanyId();
        List<Product> found = variants.findProductsOfGroup(companyId, g.getId());
        Map<Long, List<VariantLabelRow>> labels = variants.findLabelsOfGroup(companyId, g.getId())
                .stream().collect(Collectors.groupingBy(VariantLabelRow::productId));
        Map<Long, List<ProductBarcode>> codes = barcodesOf(companyId, found);
        Map<Long, List<VariantGroupDto.Price>> priced = new HashMap<>();
        if (!found.isEmpty()) {
            prices.findBasePricesOf(companyId, found.stream().map(Product::getId).toList())
                    .forEach(pp -> priced.computeIfAbsent(pp.getProduct().getId(),
                            k -> new ArrayList<>()).add(new VariantGroupDto.Price(
                                    pp.getPriceList().getUid(), MoneyDto.from(pp.getPrice()))));
        }
        List<VariantGroupDto.Variant> rows = found.stream().map(p -> new VariantGroupDto.Variant(
                        p.getUid(), p.getCode(), p.getName(), p.getStatus(), p.isSerialTracked(),
                        attributeDtos(labels.getOrDefault(p.getId(), List.of())),
                        priced.getOrDefault(p.getId(), List.of()),
                        ownBarcode(p, codes.getOrDefault(p.getId(), List.of()))))
                .sorted(Comparator.comparing(VariantGroupDto.Variant::attributes, BY_VALUES))
                .toList();
        return dto(g, attributesOf(companyId, List.of(g.getId())).getOrDefault(g.getId(), List.of()),
                rows.size(), rows);
    }

    private Map<Long, List<VariantGroupDto.Attribute>> attributesOf(Long companyId, List<Long> ids) {
        List<ProductVariantGroupAttribute> links =
                groupAttributes.findByCompanyIdAndGroupIdInOrderByPositionAsc(companyId, ids);
        Map<Long, ProductAttribute> byId = links.isEmpty() ? Map.of()
                : attributes.findByCompanyIdAndIdIn(companyId, links.stream()
                        .map(ProductVariantGroupAttribute::getAttributeId).distinct().toList())
                        .stream().collect(Collectors.toMap(ProductAttribute::getId, a -> a));
        return links.stream().collect(Collectors.groupingBy(ProductVariantGroupAttribute::getGroupId,
                Collectors.mapping(l -> {
                    ProductAttribute a = byId.get(l.getAttributeId());
                    return new VariantGroupDto.Attribute(a.getUid(), a.getName());
                }, Collectors.toList())));
    }

    private Map<Long, List<ProductBarcode>> barcodesOf(Long companyId,
                                                       java.util.Collection<Product> of) {
        return of.isEmpty() ? Map.of()
                : barcodes.findByCompanyIdAndProductIdIn(companyId,
                                of.stream().map(Product::getId).toList()).stream()
                        .collect(Collectors.groupingBy(b -> b.getProduct().getId()));
    }

    /** The barcode of the single item; a carton's does not count. */
    private static String ownBarcode(Product p, List<ProductBarcode> all) {
        return all.stream()
                .filter(b -> b.getUomId() == null || b.getUomId().equals(p.getBaseUnit().getId()))
                .min(Comparator.comparing(b -> !b.isPrimary()))
                .map(ProductBarcode::getBarcode).orElse(null);
    }

    private static List<VariantAttributeDto> attributeDtos(List<VariantLabelRow> rows) {
        return rows.stream().map(r -> new VariantAttributeDto(r.attributeUid(), r.attributeName(),
                r.valueUid(), r.value(), r.sortOrder())).toList();
    }

    private static VariantGroupDto dto(ProductVariantGroup g,
                                       List<VariantGroupDto.Attribute> attributes, long count,
                                       List<VariantGroupDto.Variant> rows) {
        return new VariantGroupDto(g.getId(), g.getUid(), g.getCompanyId(), g.getName(),
                g.getStatus(), attributes, count, rows);
    }

    private static String currency(String asked, Company company) {
        return blank(asked) ? company.getBaseCurrency() : asked.trim();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p == null ? null : p.userId();
    }
}
