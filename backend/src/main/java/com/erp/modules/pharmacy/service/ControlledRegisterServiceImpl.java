package com.erp.modules.pharmacy.service;

import com.erp.modules.iam.service.StepUpAuthService;
import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.pharmacy.domain.dto.ControlledCheckDto;
import com.erp.modules.pharmacy.domain.dto.ControlledProductDto;
import com.erp.modules.pharmacy.domain.dto.ControlledRegisterDto;
import com.erp.modules.pharmacy.domain.dto.ControlledRegisterRowDto;
import com.erp.modules.pharmacy.domain.dto.DispenseDto;
import com.erp.modules.pharmacy.domain.dto.SaveControlledCheckRequestDto;
import com.erp.modules.pharmacy.domain.entity.ControlledDrugCheck;
import com.erp.modules.pharmacy.repository.ControlledDrugCheckRepository;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ControlledRegisterServiceImpl implements ControlledRegisterService {

    private final ControlledRegisterQuery query;
    private final DispenseReadQuery dispenseQuery;
    private final ControlledDrugCheckRepository checks;
    private final ProductRepository products;
    private final StockLocationRepository locations;
    private final StepUpAuthService stepUp;
    private final UserLookupService users;
    private final CompanyCalendar calendar;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;

    public ControlledRegisterServiceImpl(ControlledRegisterQuery query,
                                         DispenseReadQuery dispenseQuery,
                                         ControlledDrugCheckRepository checks,
                                         ProductRepository products,
                                         StockLocationRepository locations, StepUpAuthService stepUp,
                                         UserLookupService users, CompanyCalendar calendar,
                                         ScopeGuard scopeGuard, AuditService audit) {
        this.query = query;
        this.dispenseQuery = dispenseQuery;
        this.checks = checks;
        this.products = products;
        this.locations = locations;
        this.stepUp = stepUp;
        this.users = users;
        this.calendar = calendar;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ControlledProductDto> products() {
        RequestContext.Principal ctx = branch();
        return query.products(ctx.companyId(), ctx.branchId(), null);
    }

    @Override
    @Transactional(readOnly = true)
    public ControlledRegisterDto register(String productUid, LocalDate from, LocalDate to) {
        RequestContext.Principal ctx = branch();
        Long companyId = ctx.companyId();
        Long productId = product(companyId, productUid).getId();
        ControlledProductDto product = query.products(companyId, ctx.branchId(), productId).stream()
                .findFirst()
                .orElseThrow(() -> new NotFoundException(
                        "This medicine has no controlled register."));
        var entries = query.rows(companyId, ctx.branchId(), productId,
                startOf(companyId, from), endOf(companyId, to));
        Set<Long> ids = new HashSet<>();
        entries.forEach(e -> {
            ids.add(e.dispensedBy());
            ids.add(e.witnessedBy());
        });
        ids.remove(null);
        Map<Long, String> names = ids.isEmpty() ? Map.of() : users.displayNamesByIds(ids);
        List<ControlledRegisterRowDto> rows = entries.stream().map(e -> {
            var r = e.row();
            return new ControlledRegisterRowDto(r.postedAt(), r.locationUid(), r.locationName(),
                    r.lotNumber(), r.expiryDate(), r.movementType(), r.documentType(),
                    r.documentNumber(), r.quantity(), r.balance(), r.patientName(),
                    r.prescriberName(), r.prescriberRegNo(), r.prescriptionNumber(),
                    r.customerName(), e.dispensedBy() == null ? null : names.get(e.dispensedBy()),
                    e.witnessedBy() == null ? null : names.get(e.witnessedBy()));
        }).toList();
        return new ControlledRegisterDto(product, rows,
                query.balances(companyId, ctx.branchId(), productId),
                query.waiting(companyId, ctx.branchId(), productId));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ControlledCheckDto> checks(String productUid, Pageable pageable) {
        RequestContext.Principal ctx = branch();
        Page<ControlledDrugCheck> page = productUid == null || productUid.isBlank()
                ? checks.findByCompanyIdAndBranchIdOrderByCreatedAtDescIdDesc(
                        ctx.companyId(), ctx.branchId(), pageable)
                : checks.findByCompanyIdAndBranchIdAndProductIdOrderByCreatedAtDescIdDesc(
                        ctx.companyId(), ctx.branchId(),
                        product(ctx.companyId(), productUid).getId(), pageable);
        return page.map(this::dto);
    }

    @Override
    public ControlledCheckDto check(SaveControlledCheckRequestDto request) {
        RequestContext.Principal ctx = branch();
        Long companyId = ctx.companyId();
        Product product = product(companyId, request.productUid());
        if (query.products(companyId, ctx.branchId(), product.getId()).isEmpty()) {
            throw new ConflictException("This medicine is not a controlled medicine.");
        }
        StockLocation location = locations.findByUid(request.locationUid())
                .filter(l -> l.getCompanyId().equals(companyId)
                        && l.getBranchId().equals(ctx.branchId()))
                .orElseThrow(() -> new NotFoundException("Stock location not found."));
        var verdict = stepUp.verifyAuthoriserUid(request.witnessUid(),
                DispensingRulesImpl.WITNESS_PERMISSION, companyId);
        Long witness = verdict.authorised()
                ? users.idByUid(request.witnessUid().strip()).orElse(null) : null;
        if (witness == null) {
            throw new ConflictException(
                    "A second person who may witness controlled medicines must confirm the count.");
        }
        String lot = MedicineServiceImpl.clean(request.lotNumber());
        ControlledDrugCheck saved = checks.save(ControlledDrugCheck.builder()
                .companyId(companyId).branchId(ctx.branchId()).locationId(location.getId())
                .productId(product.getId()).lotNumber(lot)
                .bookQty(query.book(companyId, ctx.branchId(), location.getId(), product.getId(), lot))
                .countedQty(request.countedQty()).note(MedicineServiceImpl.clean(request.note()))
                .countedBy(ctx.userId()).witnessedBy(witness)
                .build());
        audit.record(AuditEvent.of(AuditActions.PHARMACY_CONTROLLED_CHECK,
                        "controlled_drug_checks", saved.getId(), saved.getUid())
                .detail(Map.of("productUid", product.getUid(),
                        "bookQty", saved.getBookQty().toPlainString(),
                        "countedQty", saved.getCountedQty().toPlainString())));
        return dto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<DispenseDto> dispenses(Long companyId, LocalDate from, LocalDate to,
                                       boolean withoutPrescription, Pageable pageable) {
        RequestContext.Principal ctx = branch();
        scopeGuard.assertCanActIn(ctx, companyId);
        // The list is of the active branch, so it must be a branch of the company asked about.
        if (!companyId.equals(ctx.companyId())) {
            throw new ForbiddenException("Switch to that company before reading its records.");
        }
        return dispenseQuery.search(companyId, ctx.branchId(), startOf(companyId, from),
                endOf(companyId, to), withoutPrescription, pageable);
    }

    private ControlledCheckDto dto(ControlledDrugCheck c) {
        String productUid = null;
        String productName = null;
        Product p = products.findByCompanyIdAndId(c.getCompanyId(), c.getProductId()).orElse(null);
        if (p != null) {
            productUid = p.getUid();
            productName = p.getName();
        }
        String location = locations.findByCompanyIdAndId(c.getCompanyId(), c.getLocationId())
                .map(StockLocation::getName).orElse(null);
        Set<Long> ids = new HashSet<>();
        ids.add(c.getCountedBy());
        ids.add(c.getWitnessedBy());
        ids.remove(null);
        Map<Long, String> names = users.displayNamesByIds(ids);
        return new ControlledCheckDto(c.getUid(), c.getCreatedAt(), productUid, productName,
                location, c.getLotNumber(), c.getBookQty(), c.getCountedQty(),
                c.getCountedQty().subtract(c.getBookQty()), c.getNote(),
                names.get(c.getCountedBy()),
                c.getWitnessedBy() == null ? null : names.get(c.getWitnessedBy()));
    }

    private Product product(Long companyId, String uid) {
        return products.findByUid(uid)
                .filter(p -> p.getCompanyId().equals(companyId))
                .orElseThrow(() -> new NotFoundException("Product not found."));
    }

    private Instant startOf(Long companyId, LocalDate day) {
        return day == null ? null : calendar.startOfDay(companyId, day);
    }

    private Instant endOf(Long companyId, LocalDate day) {
        return day == null ? null : calendar.endOfDayExclusive(companyId, day);
    }

    private RequestContext.Principal branch() {
        RequestContext.Principal p = RequestContext.get();
        if (p == null || p.companyId() == null || p.branchId() == null) {
            throw new ForbiddenException("Select a branch first.");
        }
        scopeGuard.assertCanActIn(p, p.companyId());
        return p;
    }
}
