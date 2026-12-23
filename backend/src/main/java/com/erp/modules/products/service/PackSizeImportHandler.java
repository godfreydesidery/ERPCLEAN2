package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.CreateBulkPackRequest;
import com.erp.modules.products.domain.dto.ProductBulkPackDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.UpdateBulkPackRequest;
import com.erp.modules.products.domain.entity.UnitOfMeasure;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.platform.bulk.BulkImportHandler;
import com.erp.platform.bulk.ColumnSpec;
import com.erp.platform.bulk.ImportContext;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportParsers;
import com.erp.platform.bulk.ImportRow;
import com.erp.platform.bulk.RowOutcome;
import com.erp.platform.common.domain.MasterStatus;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pack sizes import (G-52 / B-31): one row per product pack — "CRATE of SODA-300 = 24 bottles" —
 * so a supermarket's cartons, crates and boxes are set up in one sheet instead of keyed product by
 * product. Each row goes through {@link ProductService#addBulkPack} or
 * {@link ProductService#updateBulkPack}, so the screen's rules hold: the base unit can't be its own
 * pack, the pack unit must be a count unit or the base unit's dimension, and suspicious factors
 * (e.g. a CARTON smaller than a BOX) come back as warnings in the row message.
 *
 * <p>A pack the product already has is updated to the new size (or skipped when unchanged).
 * Export lists every product's current packs, so download → edit → re-upload corrects sizes.
 * All or nothing per file.
 */
@Component
@Transactional
public class PackSizeImportHandler implements BulkImportHandler {

    static final String COL_PRODUCT = "Product Code";
    static final String COL_NAME = "Product Name";
    static final String COL_BASE = "Base Unit";
    static final String COL_UNIT = "Pack Unit Code";
    static final String COL_FACTOR = "Base Units per Pack";

    private static final int EXPORT_MAX = 50_000;

    private final ProductService products;
    private final UnitOfMeasureRepository units;

    public PackSizeImportHandler(ProductService products, UnitOfMeasureRepository units) {
        this.products = products;
        this.units = units;
    }

    @Override
    public String key() {
        return "pack-sizes";
    }

    @Override
    public String displayName() {
        return "Pack sizes (units of measure)";
    }

    @Override
    public String permissionCode() {
        return "PRODUCT.IMPORT";
    }

    @Override
    public boolean atomic() {
        return true;
    }

    @Override
    public String guidance() {
        return "One row per pack: the product, the pack unit (e.g. CRATE) and how many base units "
                + "it holds (e.g. 24). A pack the product already has is changed to the new size. "
                + "The whole file is imported, or nothing is.";
    }

    @Override
    public List<ColumnSpec> columns(Long companyId) {
        List<String> unitCodes = units.findByCompanyId(companyId).stream()
                .map(UnitOfMeasure::getCode).sorted().toList();
        return List.of(
                ColumnSpec.of(COL_PRODUCT, true, "Existing product code."),
                ColumnSpec.reference(COL_NAME, "The product's name. Not imported."),
                ColumnSpec.reference(COL_BASE, "The product's base unit — what the size counts. Not imported."),
                unitCodes.isEmpty() || unitCodes.size() > 200
                        ? ColumnSpec.of(COL_UNIT, true, "Unit of measure code of the pack, e.g. CRATE.")
                        : ColumnSpec.choice(COL_UNIT, true, "Unit of measure code of the pack, e.g. CRATE.", unitCodes),
                ColumnSpec.number(COL_FACTOR, true, "How many base units one pack holds, e.g. 24."));
    }

    @Override
    public List<LinkedHashMap<String, String>> exportRows(Long companyId, Map<String, String> params) {
        List<LinkedHashMap<String, String>> out = new ArrayList<>();
        for (ProductDto p : products.list(companyId, null, Pageable.ofSize(EXPORT_MAX)).getContent()) {
            if (p.status() != MasterStatus.ACTIVE) {
                continue;
            }
            for (ProductBulkPackDto pack : products.listBulkPacks(p.uid())) {
                LinkedHashMap<String, String> row = new LinkedHashMap<>();
                row.put(COL_PRODUCT, p.code());
                row.put(COL_NAME, p.name());
                row.put(COL_BASE, p.baseUnitCode());
                row.put(COL_UNIT, pack.unitCode());
                row.put(COL_FACTOR, pack.factorToBase().stripTrailingZeros().toPlainString());
                out.add(row);
            }
        }
        return out;
    }

    @Override
    public RowOutcome process(Long companyId, ImportRow row, ImportMode mode, ImportContext ctx) {
        String code = ImportParsers.requireText(row, COL_PRODUCT).trim();
        ProductDto product = products.list(companyId, code, Pageable.unpaged()).getContent().stream()
                .filter(p -> code.equalsIgnoreCase(p.code()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Product '" + code + "' was not found."));
        String unitCode = ImportParsers.requireText(row, COL_UNIT).trim();
        UnitOfMeasure unit = units.findByCompanyIdAndCode(companyId, unitCode)
                .or(() -> units.findByCompanyIdAndCode(companyId, unitCode.toUpperCase(Locale.ROOT)))
                .orElseThrow(() -> new IllegalArgumentException("Unit '" + unitCode
                        + "' was not found. Add it under Units of Measure first."));
        BigDecimal factor = ImportParsers.parseDecimal(row, COL_FACTOR);
        if (factor == null || factor.signum() <= 0) {
            throw new IllegalArgumentException("'" + COL_FACTOR + "' must be more than zero.");
        }
        if (!ctx.claimSet("pack").add(product.uid() + "|" + unit.getId())) {
            throw new IllegalArgumentException(unit.getCode() + " for " + code + " appears twice in this file.");
        }
        String ref = code + " " + unit.getCode();
        ProductBulkPackDto existing = products.listBulkPacks(product.uid()).stream()
                .filter(b -> unit.getUid().equals(b.unitUid()))
                .findFirst().orElse(null);
        if (existing != null) {
            if (existing.factorToBase().compareTo(factor) == 0) {
                return RowOutcome.skip(row.rowNumber(), ref, "Already " + plain(factor) + " — no change.");
            }
            ProductBulkPackDto updated = products.updateBulkPack(product.uid(), existing.uid(),
                    new UpdateBulkPackRequest(factor));
            return RowOutcome.update(row.rowNumber(), ref).withMessage(
                    "Was " + plain(existing.factorToBase()) + ", now " + plain(factor) + warnings(updated));
        }
        ProductBulkPackDto added = products.addBulkPack(product.uid(), new CreateBulkPackRequest(unit.getUid(), factor));
        return RowOutcome.create(row.rowNumber(), ref).withMessage(
                "1 " + unit.getCode() + " = " + plain(factor) + " " + product.baseUnitCode() + warnings(added));
    }

    private static String warnings(ProductBulkPackDto dto) {
        return dto.warnings() == null || dto.warnings().isEmpty() ? "."
                : ". Check: " + String.join(" ", dto.warnings());
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }
}
