package com.erp.modules.pharmacy.service;

import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.pharmacy.domain.dto.EqualMedicineDto;
import com.erp.modules.pharmacy.domain.dto.MedicineDto;
import com.erp.modules.pharmacy.domain.dto.PharmacyPolicyDto;
import com.erp.modules.pharmacy.domain.dto.SaveMedicineRequestDto;
import com.erp.modules.pharmacy.domain.entity.ProductMedicine;
import com.erp.modules.pharmacy.domain.enums.MedicineClass;
import com.erp.modules.pharmacy.repository.ProductMedicineRepository;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.ProductMedicineInfoDto;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.sales.domain.dto.SalesSettingsDto;
import com.erp.modules.sales.service.SalesSettingsService;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class MedicineServiceImpl implements MedicineService {

    private final ProductMedicineRepository medicines;
    private final ProductRepository products;
    private final ProductService productService;
    private final SalesSettingsService salesSettings;
    private final CompanyRepository companies;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final CompanyCalendar calendar;

    public MedicineServiceImpl(ProductMedicineRepository medicines, ProductRepository products,
                               ProductService productService, SalesSettingsService salesSettings,
                               CompanyRepository companies, ScopeGuard scopeGuard,
                               AuditService audit, JdbcTemplate jdbc, CompanyCalendar calendar) {
        this.medicines = medicines;
        this.products = products;
        this.productService = productService;
        this.salesSettings = salesSettings;
        this.companies = companies;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
        this.jdbc = jdbc;
        this.calendar = calendar;
    }

    @Override
    @Transactional(readOnly = true)
    public PharmacyPolicyDto policy(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        String companyUid = companies.findScopedById(companyId)
                .orElseThrow(() -> new NotFoundException("Company not found.")).getUid();
        SalesSettingsDto s = salesSettings.getByCompanyUid(companyUid);
        return new PharmacyPolicyDto(s.prescriptionAction(), s.controlledSecondPerson());
    }

    @Override
    @Transactional(readOnly = true)
    public MedicineDto get(String productUid) {
        Product p = product(productUid);
        return dto(p, medicines.findByCompanyIdAndProductId(p.getCompanyId(), p.getId())
                .orElse(null));
    }

    @Override
    public MedicineDto save(String productUid, SaveMedicineRequestDto request) {
        Product p = product(productUid);
        boolean controlled = request.medicineClass() == MedicineClass.CONTROLLED;
        if (controlled && !p.isStockable()) {
            throw new IllegalArgumentException(
                    "Only a stock item can be marked as a controlled medicine.");
        }
        if (controlled) {
            // The register is kept batch by batch.
            productService.requireBatchTracking(p.getCompanyId(), p.getId());
        }
        Long actor = actorId();
        ProductMedicine m = medicines.findByCompanyIdAndProductId(p.getCompanyId(), p.getId())
                .orElseGet(() -> new ProductMedicine(p.getId(), p.getCompanyId(), actor));
        m.classify(clean(request.genericName()), clean(request.strength()),
                clean(request.dosageForm()), request.medicineClass(), actor);
        m = medicines.save(m);
        audit.record(AuditEvent.of(AuditActions.PHARMACY_MEDICINE_CLASSIFY, "products",
                        p.getId(), p.getUid())
                .detail(Map.of("medicineClass", request.medicineClass().name())));
        return dto(p, m);
    }

    @Override
    @Transactional(readOnly = true)
    public List<EqualMedicineDto> equivalents(String productUid) {
        Product p = product(productUid);
        Long companyId = p.getCompanyId();
        ProductMedicine own = medicines.findByCompanyIdAndProductId(companyId, p.getId())
                .orElse(null);
        if (own == null || own.getGenericName() == null) {
            return List.of();
        }
        RequestContext.Principal ctx = RequestContext.get();
        Long branchId = ctx == null ? null : ctx.branchId();
        return medicines.findByCompanyIdAndSameGeneric(companyId, own.getGenericName()).stream()
                .filter(m -> !m.getProductId().equals(p.getId()) && sameStrengthAndForm(own, m))
                .map(m -> {
                    Product other = products.findByCompanyIdAndId(companyId, m.getProductId())
                            .orElse(null);
                    if (other == null || other.getStatus() != MasterStatus.ACTIVE
                            || !other.isSellable() || !sameBaseUnit(p, other)) {
                        return null;
                    }
                    return new EqualMedicineDto(other.getId(), other.getUid(), other.getCode(),
                            other.getName(), m.getGenericName(), m.getStrength(), m.getDosageForm(),
                            other.getBaseUnit().getUid(), other.getBaseUnit().getName(),
                            inDateQty(companyId, branchId, other.getId()));
                })
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> genericNames(Long companyId, String q) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return medicines.findGenericNames(companyId, q == null ? "" : q.strip(),
                PageRequest.of(0, 20));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> productIdsByGeneric(Long companyId, String q) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        if (q == null || q.isBlank()) {
            return List.of();
        }
        return medicines.findProductIdsByCompanyIdAndGenericName(companyId, q.strip());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductDto> withMedicine(Long companyId, List<ProductDto> list) {
        if (list.isEmpty()) {
            return list;
        }
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Map<Long, ProductMedicine> byId = medicines
                .findByCompanyIdAndProductIdIn(companyId, list.stream().map(ProductDto::id).toList())
                .stream()
                .collect(Collectors.toMap(ProductMedicine::getProductId, Function.identity()));
        if (byId.isEmpty()) {
            return list;
        }
        return list.stream().map(p -> {
            ProductMedicine m = byId.get(p.id());
            return m == null ? p : p.withMedicine(new ProductMedicineInfoDto(m.getGenericName(),
                    m.getStrength(), m.getDosageForm(), m.getMedicineClass()));
        }).toList();
    }

    static boolean sameStrengthAndForm(ProductMedicine a, ProductMedicine b) {
        return norm(a.getStrength()).equals(norm(b.getStrength()))
                && norm(a.getDosageForm()).equals(norm(b.getDosageForm()));
    }

    /** Whether two products are the same medicine for a prescription: brands of one generic. */
    static boolean sameMedicine(ProductMedicine a, ProductMedicine b) {
        return a != null && b != null && a.getGenericName() != null
                && norm(a.getGenericName()).equals(norm(b.getGenericName()))
                && sameStrengthAndForm(a, b);
    }

    static boolean sameBaseUnit(Product a, Product b) {
        return a.getBaseUnit() != null && b.getBaseUnit() != null
                && a.getBaseUnit().getId().equals(b.getBaseUnit().getId());
    }

    private static String norm(String s) {
        return s == null ? "" : s.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** On hand at the branch less what sits in expired batches. */
    private BigDecimal inDateQty(Long companyId, Long branchId, Long productId) {
        if (branchId == null) {
            return null;
        }
        return jdbc.queryForObject(
                "SELECT COALESCE((SELECT SUM(quantity) FROM stock_on_hand WHERE company_id = ? "
                + "AND branch_id = ? AND product_id = ?), 0) - COALESCE((SELECT SUM(qty_on_hand) "
                + "FROM stock_batches WHERE company_id = ? AND branch_id = ? AND product_id = ? "
                + "AND qty_on_hand > 0 AND expiry_date < ?), 0)",
                BigDecimal.class, companyId, branchId, productId, companyId, branchId, productId,
                java.sql.Date.valueOf(calendar.today(companyId)));
    }

    private Product product(String uid) {
        Product p = products.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("Product not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        return p;
    }

    private static MedicineDto dto(Product p, ProductMedicine m) {
        return m == null
                ? new MedicineDto(p.getUid(), p.getName(), null, null, null, MedicineClass.GENERAL,
                        null, p.isLotTracked())
                : new MedicineDto(p.getUid(), p.getName(), m.getGenericName(), m.getStrength(),
                        m.getDosageForm(), m.getMedicineClass(), m.getControlledSince(),
                        p.isLotTracked());
    }

    static String clean(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p == null ? null : p.userId();
    }
}
