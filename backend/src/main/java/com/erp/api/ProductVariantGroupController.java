package com.erp.api;

import com.erp.modules.products.domain.dto.CreateVariantGroupRequest;
import com.erp.modules.products.domain.dto.GenerateVariantsRequest;
import com.erp.modules.products.domain.dto.LinkVariantRequest;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.UpdateVariantGridRequest;
import com.erp.modules.products.domain.dto.UpdateVariantGroupRequest;
import com.erp.modules.products.domain.dto.VariantGroupDto;
import com.erp.modules.products.service.ProductVariantService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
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
 * Products that come in several colours or sizes (#489, ADR-0079). The service checks the company
 * of the loaded group on every call.
 */
@RestController
@RequestMapping("/api/v1/product-variant-groups")
public class ProductVariantGroupController {

    private final ProductVariantService variants;

    public ProductVariantGroupController(ProductVariantService variants) {
        this.variants = variants;
    }

    @GetMapping
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public ApiResponse<List<VariantGroupDto>> list(@RequestParam Long companyId,
                                                   @RequestParam(required = false) String q,
                                                   @PageableDefault(size = 20, sort = "name")
                                                   Pageable pageable) {
        Page<VariantGroupDto> page = variants.list(companyId, q, pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }

    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public VariantGroupDto get(@PathVariable String uid) {
        return variants.get(uid);
    }

    /** The till's picker: same gate as the product list it opens from. */
    @GetMapping("/uid/{uid}/sellable")
    @PreAuthorize("@perm.hasOrMember('PRODUCT.VIEW')")
    public List<ProductDto> sellableHere(@PathVariable String uid) {
        return variants.sellableHere(uid);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#request.companyUid,'company','PRODUCT.MANAGE')")
    public VariantGroupDto create(@Valid @RequestBody CreateVariantGroupRequest request) {
        return variants.create(request);
    }

    @PutMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('PRODUCT.MANAGE')")
    public VariantGroupDto update(@PathVariable String uid,
                                  @Valid @RequestBody UpdateVariantGroupRequest request) {
        return variants.update(uid, request);
    }

    @PostMapping("/uid/{uid}/generate")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('PRODUCT.MANAGE')")
    public VariantGroupDto generate(@PathVariable String uid,
                                    @Valid @RequestBody GenerateVariantsRequest request) {
        return variants.generate(uid, request);
    }

    @PostMapping("/uid/{uid}/products")
    @PreAuthorize("@perm.has('PRODUCT.MANAGE')")
    public VariantGroupDto link(@PathVariable String uid,
                                @Valid @RequestBody LinkVariantRequest request) {
        return variants.link(uid, request);
    }

    @DeleteMapping("/uid/{uid}/products/{productUid}")
    @PreAuthorize("@perm.has('PRODUCT.MANAGE')")
    public VariantGroupDto unlink(@PathVariable String uid, @PathVariable String productUid) {
        return variants.unlink(uid, productUid);
    }

    @PutMapping("/uid/{uid}/grid")
    @PreAuthorize("@perm.has('PRODUCT.MANAGE')")
    public VariantGroupDto updateGrid(@PathVariable String uid,
                                      @Valid @RequestBody UpdateVariantGridRequest request) {
        return variants.updateGrid(uid, request);
    }
}
