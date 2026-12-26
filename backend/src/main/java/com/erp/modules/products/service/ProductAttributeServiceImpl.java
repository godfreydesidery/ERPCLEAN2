package com.erp.modules.products.service;

import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.products.domain.dto.CreateProductAttributeRequest;
import com.erp.modules.products.domain.dto.ProductAttributeDto;
import com.erp.modules.products.domain.dto.SaveAttributeValueRequest;
import com.erp.modules.products.domain.dto.SaveProductAttributeRequest;
import com.erp.modules.products.domain.entity.ProductAttribute;
import com.erp.modules.products.domain.entity.ProductAttributeValue;
import com.erp.modules.products.repository.ProductAttributeRepository;
import com.erp.modules.products.repository.ProductAttributeValueRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ProductAttributeServiceImpl implements ProductAttributeService {

    /** Leaves room to put a value in between later. */
    private static final int ORDER_STEP = 10;
    private static final long NONE = -1L;

    private final ProductAttributeRepository attributes;
    private final ProductAttributeValueRepository values;
    private final CompanyRepository companies;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;

    public ProductAttributeServiceImpl(ProductAttributeRepository attributes,
                                       ProductAttributeValueRepository values,
                                       CompanyRepository companies, ScopeGuard scopeGuard,
                                       AuditService audit) {
        this.attributes = attributes;
        this.values = values;
        this.companies = companies;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductAttributeDto> list(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Map<Long, List<ProductAttributeValue>> byAttribute =
                values.findByCompanyIdOrderBySortOrderAscValueAsc(companyId).stream()
                        .collect(Collectors.groupingBy(ProductAttributeValue::getAttributeId));
        return attributes.findByCompanyIdOrderByNameAsc(companyId).stream()
                .map(a -> dto(a, byAttribute.getOrDefault(a.getId(), List.of())))
                .toList();
    }

    @Override
    public ProductAttributeDto create(CreateProductAttributeRequest req) {
        Long companyId = companies.findByUid(req.companyUid()).map(c -> c.getId())
                .orElseThrow(() -> new NotFoundException("Company not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        String name = req.name().trim();
        assertNameFree(companyId, name, NONE);
        ProductAttribute a = attributes.save(new ProductAttribute(companyId, name, actorId()));
        if (req.values() != null) {
            for (String v : req.values()) {
                add(a, v, null);
            }
        }
        audit.record(AuditEvent.of(AuditActions.PRODUCT_ATTRIBUTE_CREATE, "product_attributes",
                a.getId(), a.getUid()).detail(Map.of("name", name)));
        return dto(a);
    }

    @Override
    public ProductAttributeDto update(String uid, SaveProductAttributeRequest req) {
        ProductAttribute a = require(uid);
        String name = req.name().trim();
        assertNameFree(a.getCompanyId(), name, a.getId());
        a.setName(name);
        if (req.status() != null) {
            a.setStatus(req.status());
        }
        a.setUpdatedAt(Instant.now());
        a.setUpdatedBy(actorId());
        auditChange(a, Map.of("name", name, "status", a.getStatus().name()));
        return dto(a);
    }

    @Override
    public ProductAttributeDto addValue(String attributeUid, SaveAttributeValueRequest req) {
        ProductAttribute a = require(attributeUid);
        add(a, req.value(), req.sortOrder());
        auditChange(a, Map.of("valueAdded", req.value().trim()));
        return dto(a);
    }

    @Override
    public ProductAttributeDto updateValue(String valueUid, SaveAttributeValueRequest req) {
        ProductAttributeValue v = values.findByUid(valueUid)
                .orElseThrow(() -> new NotFoundException("Value not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), v.getCompanyId());
        String value = req.value().trim();
        assertValueFree(v.getCompanyId(), v.getAttributeId(), value, v.getId());
        v.setValue(value);
        if (req.sortOrder() != null) {
            v.setSortOrder(req.sortOrder().shortValue());
        }
        if (req.status() != null) {
            v.setStatus(req.status());
        }
        v.setUpdatedAt(Instant.now());
        v.setUpdatedBy(actorId());
        ProductAttribute a = attributes
                .findByCompanyIdAndIdIn(v.getCompanyId(), List.of(v.getAttributeId())).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Attribute not found."));
        auditChange(a, Map.of("value", value, "status", v.getStatus().name()));
        return dto(a);
    }

    private void add(ProductAttribute a, String raw, Integer sortOrder) {
        String value = raw.trim();
        assertValueFree(a.getCompanyId(), a.getId(), value, NONE);
        int order = sortOrder != null ? sortOrder : valuesOf(a).stream()
                .mapToInt(ProductAttributeValue::getSortOrder).max().orElse(0) + ORDER_STEP;
        values.save(new ProductAttributeValue(a.getCompanyId(), a.getId(), value,
                (short) Math.min(order, Short.MAX_VALUE), actorId()));
    }

    private void assertNameFree(Long companyId, String name, Long exceptId) {
        if (attributes.nameTaken(companyId, name, exceptId)) {
            throw new ConflictException("There is already an attribute called " + name + ".");
        }
    }

    private void assertValueFree(Long companyId, Long attributeId, String value, Long exceptId) {
        if (values.valueTaken(companyId, attributeId, value, exceptId)) {
            throw new ConflictException(value + " is already in the list.");
        }
    }

    private ProductAttribute require(String uid) {
        ProductAttribute a = attributes.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("Attribute not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), a.getCompanyId());
        return a;
    }

    private void auditChange(ProductAttribute a, Map<String, Object> detail) {
        audit.record(AuditEvent.of(AuditActions.PRODUCT_ATTRIBUTE_UPDATE, "product_attributes",
                a.getId(), a.getUid()).detail(detail));
    }

    private List<ProductAttributeValue> valuesOf(ProductAttribute a) {
        return values.findByCompanyIdOrderBySortOrderAscValueAsc(a.getCompanyId()).stream()
                .filter(v -> v.getAttributeId().equals(a.getId())).toList();
    }

    private ProductAttributeDto dto(ProductAttribute a) {
        return dto(a, valuesOf(a));
    }

    private static ProductAttributeDto dto(ProductAttribute a, List<ProductAttributeValue> values) {
        return new ProductAttributeDto(a.getId(), a.getUid(), a.getCompanyId(), a.getName(),
                a.getStatus(), values.stream()
                        .map(v -> new ProductAttributeDto.Value(v.getId(), v.getUid(), v.getValue(),
                                v.getSortOrder(), v.getStatus()))
                        .toList());
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p == null ? null : p.userId();
    }
}
