package com.erp.api;

import com.erp.modules.pharmacy.service.MedicineService;
import com.erp.modules.products.domain.dto.AddBarcodeRequest;
import com.erp.modules.products.domain.dto.AddComponentRequest;
import com.erp.modules.products.domain.dto.AssignProductBranchRequest;
import com.erp.modules.products.domain.dto.BomDto;
import com.erp.modules.products.domain.dto.CreateBulkPackRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.ProductBarcodeDto;
import com.erp.modules.products.domain.dto.ProductBranchDto;
import com.erp.modules.products.domain.dto.SetBranchMenuRequest;
import com.erp.modules.products.domain.dto.ProductBulkPackDto;
import com.erp.modules.products.domain.dto.ProductComponentDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SetProductCategoryRequest;
import com.erp.modules.products.domain.dto.UnitOfMeasureDto;
import com.erp.modules.products.domain.dto.ProductPriceDto;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.dto.SetProductWeighingRequest;
import com.erp.modules.products.domain.dto.UpdateBulkPackRequest;
import com.erp.modules.products.domain.dto.UpdateProductRequest;
import com.erp.modules.products.service.BomService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.ProductVariantService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Product master administration (FR-PROD-01, ADR-0007 D-10/D-11/D-12).
 * Responses are auto-wrapped in {@code ApiResponse<T>} by {@code ApiResponseAdvice}.
 * Gates use {@code @perm.has} / {@code @perm.scoped} — NOT hasAuthority (brief §4.1).
 */
@RestController
@RequestMapping("/api/v1/products")
public class ProductController {

    private final ProductService productService;
    private final BomService bomService;
    private final ProductVariantService variants;
    private final MedicineService medicines;

    public ProductController(ProductService productService, BomService bomService,
                             ProductVariantService variants, MedicineService medicines) {
        this.medicines = medicines;
        this.variants = variants;
        this.productService = productService;
        this.bomService = bomService;
    }

    // -------------------------------------------------------------------------
    // Core CRUD
    // -------------------------------------------------------------------------

    // Product list is the picker most operational screens (manufacturing, stock, sales) render on
    // load. Allow PRODUCT.VIEW holders OR any scoped member of the active company: products are
    // low-sensitivity, company-scoped reference data, and the service applies its own company-scope
    // predicate (assertCanActIn on companyId), so this widens a READ within the tenant only — it does
    // NOT relax isolation (sim 2026-06-28, ISSUE-003/005/006).
    @GetMapping
    @PreAuthorize("@perm.hasOrMember('PRODUCT.VIEW')")
    public ApiResponse<List<ProductDto>> list(@RequestParam Long companyId,
                                              @RequestParam(required = false) String q,
                                              @RequestParam(required = false) String category,
                                              @RequestParam(defaultValue = "false") boolean soldHere,
                                              @RequestParam(defaultValue = "false") boolean includeGeneric,
                                              Pageable pageable) {
        // soldHere (ADR-0073): only the items sold at the caller's active branch — the till's view.
        // includeGeneric (ADR-0087) is opt-in: old pharmacy tills add the first hit on Enter.
        List<Long> generic = includeGeneric ? medicines.productIdsByGeneric(companyId, q) : List.of();
        Page<ProductDto> page = !generic.isEmpty()
                ? productService.listAlso(companyId, q, category, soldHere, generic, pageable)
                : soldHere ? productService.listSoldHere(companyId, q, category, pageable)
                : productService.list(companyId, q, category, pageable);
        return ApiResponse.ok(medicines.withMedicine(companyId,
                variants.withVariants(companyId, page.getContent())), PageMeta.from(page));
    }

    /** The product categories (departments) in use, for the till's category buttons. */
    @GetMapping("/categories")
    @PreAuthorize("@perm.hasOrMember('PRODUCT.VIEW')")
    public List<String> categories(@RequestParam Long companyId,
                                   @RequestParam(defaultValue = "false") boolean soldHere) {
        return soldHere
                ? productService.listCategoriesSoldHere(companyId)
                : productService.listCategories(companyId);
    }

    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public ProductDto get(@PathVariable String uid) {
        ProductDto product = productService.getByUid(uid);
        return variants.withVariants(product.companyId(), List.of(product)).get(0);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#request.companyUid,'company','PRODUCT.MANAGE')")
    public ProductDto create(@Valid @RequestBody CreateProductRequest request) {
        return productService.create(request);
    }

    @PutMapping("/uid/{uid}")
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public ProductDto update(@PathVariable String uid,
                             @Valid @RequestBody UpdateProductRequest request) {
        return productService.updateByUid(uid, request);
    }

    /** Sets only the category — e.g. from the restaurant routing screen (ADR-0066). */
    @PutMapping("/uid/{uid}/category")
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public ProductDto setCategory(@PathVariable String uid,
                                  @Valid @RequestBody SetProductCategoryRequest request) {
        return productService.setCategory(uid, request.category());
    }

    @PutMapping("/uid/{uid}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public void archive(@PathVariable String uid) {
        productService.archiveByUid(uid);
    }

    @PutMapping("/uid/{uid}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public void restore(@PathVariable String uid) {
        productService.restoreByUid(uid);
    }

    // -------------------------------------------------------------------------
    // Branches
    // -------------------------------------------------------------------------

    @GetMapping("/uid/{uid}/branches")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public List<ProductBranchDto> listBranches(@PathVariable String uid) {
        return productService.listBranches(uid);
    }

    @PostMapping("/uid/{uid}/branches")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.BRANCH.ASSIGN')")
    public ProductBranchDto assignBranch(@PathVariable String uid,
                                         @Valid @RequestBody AssignProductBranchRequest request) {
        return productService.assignBranch(uid, request);
    }

    /** One branch's entry on the item's branch menu — sold there, and its price there (ADR-0073). */
    @PutMapping("/uid/{uid}/branch-menu")
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.BRANCH.ASSIGN')")
    public List<ProductBranchDto> setBranchMenu(@PathVariable String uid,
                                                @Valid @RequestBody SetBranchMenuRequest request) {
        return productService.setBranchMenu(uid, request);
    }

    @DeleteMapping("/uid/{uid}/branches/{branchUid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.BRANCH.ASSIGN')")
    public void removeBranch(@PathVariable String uid, @PathVariable String branchUid) {
        productService.removeBranch(uid, branchUid);
    }

    /**
     * Start a branch's menu and branch prices from another branch's (ADR-0073). Fills gaps only:
     * nothing the target branch already has is changed. Gated on the target branch's company.
     */
    @PostMapping("/branch-menu/copy")
    @PreAuthorize("@perm.scoped(#request.targetBranchUid,'branch','PRODUCT.BRANCH.ASSIGN')")
    public com.erp.modules.products.domain.dto.CopyBranchMenuResultDto copyBranchMenu(
            @Valid @RequestBody com.erp.modules.products.domain.dto.CopyBranchMenuRequest request) {
        return productService.copyBranchMenu(request);
    }

    // -------------------------------------------------------------------------
    // Valid transaction units
    // -------------------------------------------------------------------------

    @GetMapping("/uid/{uid}/units")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public List<UnitOfMeasureDto> listUnits(@PathVariable String uid) {
        return productService.listProductUnits(uid);
    }

    // -------------------------------------------------------------------------
    // Bulk packs
    // -------------------------------------------------------------------------

    @GetMapping("/uid/{uid}/bulk-packs")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public List<ProductBulkPackDto> listBulkPacks(@PathVariable String uid) {
        return productService.listBulkPacks(uid);
    }

    @PostMapping("/uid/{uid}/bulk-packs")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public ProductBulkPackDto addBulkPack(@PathVariable String uid,
                                          @Valid @RequestBody CreateBulkPackRequest request) {
        return productService.addBulkPack(uid, request);
    }

    /**
     * Corrects a pack's conversion factor. Without this the only "fix" for a wrong factor was
     * delete + re-add, and re-adding hit the (product_id, unit_id) UNIQUE constraint.
     */
    @PutMapping("/uid/{uid}/bulk-packs/{bulkPackUid}")
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public ProductBulkPackDto updateBulkPack(@PathVariable String uid,
                                             @PathVariable String bulkPackUid,
                                             @Valid @RequestBody UpdateBulkPackRequest request) {
        return productService.updateBulkPack(uid, bulkPackUid, request);
    }

    @DeleteMapping("/uid/{uid}/bulk-packs/{bulkPackUid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public void removeBulkPack(@PathVariable String uid, @PathVariable String bulkPackUid) {
        productService.removeBulkPack(uid, bulkPackUid);
    }

    // -------------------------------------------------------------------------
    // Barcodes
    // -------------------------------------------------------------------------

    @GetMapping("/uid/{uid}/barcodes")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public List<ProductBarcodeDto> listBarcodes(@PathVariable String uid) {
        return productService.listBarcodes(uid);
    }

    @PostMapping("/uid/{uid}/barcodes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public ProductBarcodeDto addBarcode(@PathVariable String uid,
                                        @Valid @RequestBody AddBarcodeRequest request) {
        return productService.addBarcode(uid, request);
    }

    /** Gives a product with no barcode an in-house one (#493); one that has a barcode keeps it. */
    @PostMapping("/uid/{uid}/barcodes/generate")
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public ProductBarcodeDto generateBarcode(@PathVariable String uid) {
        return productService.generateBarcode(uid);
    }

    @DeleteMapping("/uid/{uid}/barcodes/{barcodeUid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public void removeBarcode(@PathVariable String uid, @PathVariable String barcodeUid) {
        productService.removeBarcode(uid, barcodeUid);
    }

    /**
     * POS barcode lookup — resolves a scannable barcode to its product within the active company
     * (NFR-PROD-01). Scoped by companyId to prevent cross-tenant leaks (brief §3.1 barcode rule).
     */
    @GetMapping("/barcode-lookup")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public ProductBarcodeDto lookupBarcode(@RequestParam Long companyId,
                                           @RequestParam String barcode,
                                           @RequestParam(defaultValue = "false") boolean soldHere) {
        return productService.lookupBarcode(companyId, barcode, soldHere);
    }

    // -------------------------------------------------------------------------
    // Prices
    // -------------------------------------------------------------------------

    @GetMapping("/uid/{uid}/prices")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public List<ProductPriceDto> listPrices(@PathVariable String uid) {
        return productService.listPrices(uid);
    }

    @PostMapping("/uid/{uid}/prices")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public ProductPriceDto setPrice(@PathVariable String uid,
                                    @Valid @RequestBody SetProductPriceRequest request) {
        return productService.setPrice(uid, request);
    }

    @DeleteMapping("/uid/{uid}/prices/{priceListUid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public void removePrice(@PathVariable String uid, @PathVariable String priceListUid,
                            @RequestParam(required = false) String unitUid) {
        productService.removePrice(uid, priceListUid, unitUid);
    }

    // -------------------------------------------------------------------------
    // Weighed goods (ADR-0044 D-1b)
    // -------------------------------------------------------------------------

    @PostMapping("/uid/{uid}/weighing")
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public ProductDto setWeighing(@PathVariable String uid,
                                  @Valid @RequestBody SetProductWeighingRequest request) {
        return productService.setWeighing(uid, request);
    }

    // -------------------------------------------------------------------------
    // Components
    // -------------------------------------------------------------------------

    @GetMapping("/uid/{uid}/components")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public List<ProductComponentDto> listComponents(@PathVariable String uid) {
        return productService.listComponents(uid);
    }

    @PostMapping("/uid/{uid}/components")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public ProductComponentDto addComponent(@PathVariable String uid,
                                            @Valid @RequestBody AddComponentRequest request) {
        return productService.addComponent(uid, request);
    }

    /** Changes the quantity and yield of one recipe line in place (ADR-0085 B-3). */
    @PutMapping("/uid/{uid}/components/{componentUid}")
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public ProductComponentDto updateComponent(
            @PathVariable String uid, @PathVariable String componentUid,
            @Valid @RequestBody com.erp.modules.products.domain.dto.UpdateComponentRequest request) {
        return productService.updateComponent(uid, componentUid, request);
    }

    @DeleteMapping("/uid/{uid}/components/{componentUid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@perm.scoped(#uid,'product','PRODUCT.MANAGE')")
    public void removeComponent(@PathVariable String uid, @PathVariable String componentUid) {
        productService.removeComponent(uid, componentUid);
    }

    // -------------------------------------------------------------------------
    // BOM convenience — promote legacy recipe to a multi-level BOM draft (ADR-0026 D-5/OQ-BOM-01)
    // -------------------------------------------------------------------------

    @PostMapping("/uid/{uid}/promote-recipe-to-bom")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#uid,'product','BOM.MANAGE')")
    public BomDto promoteRecipeToBom(@PathVariable String uid,
                                     @RequestParam Long companyId) {
        return bomService.promoteRecipeToDraftBom(uid, companyId);
    }
}
