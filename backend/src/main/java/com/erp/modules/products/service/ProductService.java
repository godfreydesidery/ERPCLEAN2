package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.AddBarcodeRequest;
import com.erp.modules.products.domain.dto.AddComponentRequest;
import com.erp.modules.products.domain.dto.AssignProductBranchRequest;
import com.erp.modules.products.domain.dto.CreateBulkPackRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.ProductBarcodeDto;
import com.erp.modules.products.domain.dto.ProductBranchDto;
import com.erp.modules.products.domain.dto.SetBranchMenuRequest;
import com.erp.modules.products.domain.dto.ProductBulkPackDto;
import com.erp.modules.products.domain.dto.ProductComponentDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.dto.SetProductWeighingRequest;
import com.erp.modules.products.domain.dto.ProductPriceDto;
import com.erp.modules.products.domain.dto.UnitOfMeasureDto;
import com.erp.modules.products.domain.dto.UpdateBulkPackRequest;
import com.erp.modules.products.domain.dto.UpdateProductRequest;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ProductService {

    ProductDto create(CreateProductRequest req);

    ProductDto getByUid(String uid);

    /**
     * Internal lookup by numeric id — for cross-module callers (e.g. stock-count snapshot)
     * that hold a productId and need code/name for denormalisation.
     * No scope check; caller is responsible for asserting company scope.
     */
    ProductDto getById(Long id);

    Page<ProductDto> list(Long companyId, String q, Pageable pageable);

    /** {@link #list(Long, String, Pageable)} within one category; a blank category lists all. */
    Page<ProductDto> list(Long companyId, String q, String category, Pageable pageable);

    /** The categories of the company's active, sellable products, one per name, sorted. */
    List<String> listCategories(Long companyId);

    /**
     * {@link #list(Long, String, String, Pageable)} limited to the items sold at the caller's active
     * branch (ADR-0073). With no active branch it is the plain list.
     */
    Page<ProductDto> listSoldHere(Long companyId, String q, String category, Pageable pageable);

    /**
     * A search for {@code q} that also returns {@code alsoIds}, the products whose generic name
     * matched (ADR-0087). Same company scope, category and branch rules as the plain lists.
     */
    Page<ProductDto> listAlso(Long companyId, String q, String category, boolean soldHere,
                              java.util.Collection<Long> alsoIds, Pageable pageable);

    /** Switches batch tracking on, for a medicine that must be kept by batch (ADR-0087). */
    void requireBatchTracking(Long companyId, Long productId);

    /** {@link #listCategories} counting only the items sold at the caller's active branch. */
    List<String> listCategoriesSoldHere(Long companyId);

    ProductDto updateByUid(String uid, UpdateProductRequest req);

    /**
     * Sets only the product's category (blank clears it) — what restaurant routing reads to send
     * an item to the kitchen or the bar (ADR-0066). Trimmed, inner whitespace collapsed.
     */
    ProductDto setCategory(String uid, String category);

    void archiveByUid(String uid);

    void restoreByUid(String uid);

    // --- Branches ---
    ProductBranchDto assignBranch(String uid, AssignProductBranchRequest req);

    /**
     * Sets one branch's entry on the item's branch menu (ADR-0073) and returns all its rows. The
     * first entry ever written for an item first records every other branch as sold-there, so
     * turning an item off (or pricing it) at one branch never takes it off the rest.
     */
    List<ProductBranchDto> setBranchMenu(String uid, SetBranchMenuRequest req);

    void removeBranch(String uid, String branchUid);

    List<ProductBranchDto> listBranches(String uid);

    /**
     * Starts the target branch's menu from the source branch's (ADR-0073): every item that is
     * restricted to certain branches, sold at the source, and has NO entry yet at the target becomes
     * sold at the target, with the source's branch price. Fills gaps only — an item the target
     * already has an entry for is never changed, and items sold everywhere need nothing.
     */
    com.erp.modules.products.domain.dto.CopyBranchMenuResultDto copyBranchMenu(
            com.erp.modules.products.domain.dto.CopyBranchMenuRequest req);

    // --- Bulk packs ---
    ProductBulkPackDto addBulkPack(String uid, CreateBulkPackRequest req);

    /**
     * Corrects an existing pack's conversion factor in place (the only field an operator can get
     * wrong after the fact). Re-adding the unit cannot serve as the fix: (product_id, unit_id) is
     * UNIQUE, so it 409s. Returns the same advisory warnings as add, and audits old → new.
     */
    ProductBulkPackDto updateBulkPack(String productUid, String bulkPackUid,
                                      UpdateBulkPackRequest req);

    void removeBulkPack(String productUid, String bulkPackUid);

    List<ProductBulkPackDto> listBulkPacks(String uid);

    // --- Barcodes ---
    ProductBarcodeDto addBarcode(String uid, AddBarcodeRequest req);

    /**
     * Gives a product with no barcode an in-house one (#493). A product that already has a barcode
     * keeps it: its existing one is returned and nothing is added.
     */
    ProductBarcodeDto generateBarcode(String uid);

    void removeBarcode(String productUid, String barcodeUid);

    List<ProductBarcodeDto> listBarcodes(String uid);

    ProductBarcodeDto lookupBarcode(Long companyId, String barcode);

    /**
     * {@link #lookupBarcode(Long, String)}; with {@code soldHere} an item not sold at the caller's
     * active branch answers 404 "not sold at this branch" (ADR-0073), so a scan cannot ring it.
     */
    ProductBarcodeDto lookupBarcode(Long companyId, String barcode, boolean soldHere);

    // --- Prices ---
    ProductPriceDto setPrice(String uid, SetProductPriceRequest req);

    /**
     * Removes a price row. {@code unitUid} null/blank targets the base-unit row (unit_id IS NULL,
     * back-compatible with pre-ADR-0048 callers); a supplied uid targets that unit's per-unit row
     * (coerced to the base row when the uid resolves to the product's own base unit).
     */
    void removePrice(String productUid, String priceListUid, String unitUid);

    List<ProductPriceDto> listPrices(String uid);

    /**
     * Configures the product's weighed-goods (sell-by-weight) profile (ADR-0044 D-1b). When
     * {@code weighed=true} the product's base unit must be a WEIGHT unit, else the call is rejected.
     */
    ProductDto setWeighing(String uid, SetProductWeighingRequest req);

    // --- Valid transaction units ---

    /**
     * Returns the ordered list of units valid for transaction lines against this product:
     * the product's base unit first, then each configured ProductBulkPack unit (de-duplicated).
     * Used by the /uid/{uid}/units endpoint to drive unit-of-measure pickers in line editors.
     */
    List<UnitOfMeasureDto> listProductUnits(String productUid);

    // --- Components ---
    ProductComponentDto addComponent(String uid, AddComponentRequest req);

    /** Changes the quantity and yield of one recipe line in place (ADR-0085 B-3). */
    ProductComponentDto updateComponent(String composedUid, String componentUid,
                                        com.erp.modules.products.domain.dto.UpdateComponentRequest req);

    void removeComponent(String composedUid, String componentUid);

    List<ProductComponentDto> listComponents(String uid);
}
