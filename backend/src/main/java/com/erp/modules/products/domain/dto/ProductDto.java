package com.erp.modules.products.domain.dto;

import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.RestrictedKind;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.money.MoneyDto;
import java.math.BigDecimal;
import java.util.List;

/**
 * Full response DTO for a Product (ADR-0007 D-12).
 * Carries both {@code id} (JSON string via global Long-as-string config) and {@code uid}.
 * baseUnit fields are enriched from the UnitOfMeasure association (UoM cutover), mirroring
 * how ProductPriceDto carries priceList code/name.
 * vatStatus added in V5 (ADR-0008 D-5a).
 * D-10 planning/sourcing fields added in ADR-0040.
 *
 * <p>{@code warnings} carries SOFT advisory messages raised by the write that produced this
 * response (e.g. a base-unit change that silently re-interprets existing stock and cost). The save
 * still happened — these are signals, not refusals. Always empty on read paths.
 */
public record ProductDto(
        Long id,
        String uid,
        Long companyId,
        String code,
        String name,
        String description,
        ProductType type,
        boolean sellable,
        boolean stockable,
        boolean lotTracked,
        boolean serialTracked,
        boolean expiryTracked,
        String baseUnitUid,
        String baseUnitCode,
        String baseUnitName,
        MoneyDto cost,
        VatStatus vatStatus,
        MasterStatus status,
        // P2-M3 descriptive / logistics attributes
        String brand,
        String manufacturer,
        BigDecimal weight,
        BigDecimal volume,
        String dimensions,
        String hsCode,
        Long version,
        String createdAt,
        Long createdBy,
        String updatedAt,
        Long updatedBy,
        // D-10 planning + sourcing
        BigDecimal reorderLevel,
        BigDecimal reorderQty,
        BigDecimal safetyStock,
        BigDecimal minStock,
        BigDecimal maxStock,
        Integer leadTimeDays,
        boolean purchasable,
        Long preferredSupplierId,
        // ADR-0044 D-3a age-restriction gate
        RestrictedKind restrictedKind,
        // ADR-0044 D-1b weighed goods (sell-by-weight)
        boolean weighed,
        BigDecimal tareWeight,
        BigDecimal scaleStep,
        BigDecimal maxSaleWeight,
        // Soft advisories from the write that produced this response; empty on reads.
        List<String> warnings,
        // PRD-03: department/category label, image and notes (columns pre-existed; additive)
        String category,
        String imageUrl,
        String notes,
        // #489 (ADR-0079): the variant group and this product's values. Null when it is in no
        // group, and on reads that do not ask (see ProductVariantService#withVariants).
        String variantGroupUid,
        String variantGroupName,
        List<VariantAttributeDto> attributes,
        // #488: warranty given with each unit sold, in months; null = none
        Integer warrantyMonths,
        // ADR-0083: days before expiry to warn; null = the company's setting
        Integer nearExpiryDays,
        // ADR-0085 B-3: made first, then sold and used from stock instead of by its recipe
        boolean madeInBatches,
        // ADR-0087: filled by the pharmacy module on product lists; null when not set
        ProductMedicineInfoDto medicine
) {

    /**
     * Backward-compatible constructor for the pre-{@code warnings} shape — every existing caller
     * (and the stock module's test fixtures) keeps compiling and gets no warnings.
     */
    public ProductDto(
            Long id, String uid, Long companyId, String code, String name, String description,
            ProductType type, boolean sellable, boolean stockable, boolean lotTracked,
            boolean serialTracked, boolean expiryTracked, String baseUnitUid, String baseUnitCode,
            String baseUnitName, MoneyDto cost, VatStatus vatStatus, MasterStatus status,
            String brand, String manufacturer, BigDecimal weight, BigDecimal volume,
            String dimensions, String hsCode, Long version, String createdAt, Long createdBy,
            String updatedAt, Long updatedBy, BigDecimal reorderLevel, BigDecimal reorderQty,
            BigDecimal safetyStock, BigDecimal minStock, BigDecimal maxStock, Integer leadTimeDays,
            boolean purchasable, Long preferredSupplierId, RestrictedKind restrictedKind,
            boolean weighed, BigDecimal tareWeight, BigDecimal scaleStep, BigDecimal maxSaleWeight) {
        this(id, uid, companyId, code, name, description, type, sellable, stockable, lotTracked,
                serialTracked, expiryTracked, baseUnitUid, baseUnitCode, baseUnitName, cost,
                vatStatus, status, brand, manufacturer, weight, volume, dimensions, hsCode, version,
                createdAt, createdBy, updatedAt, updatedBy, reorderLevel, reorderQty, safetyStock,
                minStock, maxStock, leadTimeDays, purchasable, preferredSupplierId, restrictedKind,
                weighed, tareWeight, scaleStep, maxSaleWeight, List.of(), null, null, null, null, null, null, null, null,
                false, null);
    }

    /** Same product, with soft advisories attached (write paths only). */
    public ProductDto withWarnings(List<String> warnings) {
        if (warnings == null || warnings.isEmpty()) {
            return this;
        }
        return new ProductDto(id, uid, companyId, code, name, description, type, sellable,
                stockable, lotTracked, serialTracked, expiryTracked, baseUnitUid, baseUnitCode,
                baseUnitName, cost, vatStatus, status, brand, manufacturer, weight, volume,
                dimensions, hsCode, version, createdAt, createdBy, updatedAt, updatedBy,
                reorderLevel, reorderQty, safetyStock, minStock, maxStock, leadTimeDays,
                purchasable, preferredSupplierId, restrictedKind, weighed, tareWeight, scaleStep,
                maxSaleWeight, List.copyOf(warnings), category, imageUrl, notes, variantGroupUid,
                variantGroupName, attributes, warrantyMonths, nearExpiryDays, madeInBatches, medicine);
    }

    /** Same product, with its variant group and attribute values attached (#489). */
    public ProductDto withVariant(String groupUid, String groupName,
                                  List<VariantAttributeDto> values) {
        return new ProductDto(id, uid, companyId, code, name, description, type, sellable,
                stockable, lotTracked, serialTracked, expiryTracked, baseUnitUid, baseUnitCode,
                baseUnitName, cost, vatStatus, status, brand, manufacturer, weight, volume,
                dimensions, hsCode, version, createdAt, createdBy, updatedAt, updatedBy,
                reorderLevel, reorderQty, safetyStock, minStock, maxStock, leadTimeDays,
                purchasable, preferredSupplierId, restrictedKind, weighed, tareWeight, scaleStep,
                maxSaleWeight, warnings, category, imageUrl, notes, groupUid, groupName, values,
                warrantyMonths, nearExpiryDays, madeInBatches, medicine);
    }

    /** Same product, carrying its medicine details (ADR-0087). */
    public ProductDto withMedicine(ProductMedicineInfoDto info) {
        return new ProductDto(
                id, uid, companyId, code, name, description, type, sellable, stockable,
                lotTracked, serialTracked, expiryTracked, baseUnitUid, baseUnitCode,
                baseUnitName, cost, vatStatus, status, brand, manufacturer, weight,
                volume, dimensions, hsCode, version, createdAt, createdBy, updatedAt,
                updatedBy, reorderLevel, reorderQty, safetyStock, minStock, maxStock,
                leadTimeDays, purchasable, preferredSupplierId, restrictedKind, weighed,
                tareWeight, scaleStep, maxSaleWeight, warnings, category, imageUrl,
                notes, variantGroupUid, variantGroupName, attributes, warrantyMonths,
                nearExpiryDays, madeInBatches, info);
    }

    public static ProductDto from(Product p) {
        return new ProductDto(
                p.getId(),
                p.getUid(),
                p.getCompanyId(),
                p.getCode(),
                p.getName(),
                p.getDescription(),
                p.getType(),
                p.isSellable(),
                p.isStockable(),
                p.isLotTracked(),
                p.isSerialTracked(),
                p.isExpiryTracked(),
                p.getBaseUnit() != null ? p.getBaseUnit().getUid()  : null,
                p.getBaseUnit() != null ? p.getBaseUnit().getCode() : null,
                p.getBaseUnit() != null ? p.getBaseUnit().getName() : null,
                MoneyDto.from(p.getCost()),
                p.getVatStatus(),
                p.getStatus(),
                // P2-M3
                p.getBrand(),
                p.getManufacturer(),
                p.getWeight(),
                p.getVolume(),
                p.getDimensions(),
                p.getHsCode(),
                p.getVersion(),
                p.getCreatedAt() != null ? p.getCreatedAt().toString() : null,
                p.getCreatedBy(),
                p.getUpdatedAt() != null ? p.getUpdatedAt().toString() : null,
                p.getUpdatedBy(),
                // D-10
                p.getReorderLevel(),
                p.getReorderQty(),
                p.getSafetyStock(),
                p.getMinStock(),
                p.getMaxStock(),
                p.getLeadTimeDays(),
                p.isPurchasable(),
                p.getPreferredSupplierId(),
                p.getRestrictedKind(),
                // ADR-0044 D-1b
                p.isWeighed(),
                p.getTareWeight(),
                p.getScaleStep(),
                p.getMaxSaleWeight(),
                List.of(),
                p.getCategory(),
                p.getImageUrl(),
                p.getNotes(),
                null, null, null,
                p.getWarrantyMonths() == null ? null : p.getWarrantyMonths().intValue(),
                p.getNearExpiryDays(),
                p.isMadeInBatches(),
                null
        );
    }
}
