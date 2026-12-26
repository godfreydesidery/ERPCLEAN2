package com.erp.api;

import com.erp.modules.products.domain.dto.CreateProductAttributeRequest;
import com.erp.modules.products.domain.dto.ProductAttributeDto;
import com.erp.modules.products.domain.dto.SaveAttributeValueRequest;
import com.erp.modules.products.domain.dto.SaveProductAttributeRequest;
import com.erp.modules.products.service.ProductAttributeService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
 * Colour, Storage and the like, with their values (#489). The service checks the company of the
 * loaded row on every call.
 */
@RestController
@RequestMapping("/api/v1/product-attributes")
public class ProductAttributeController {

    private final ProductAttributeService attributes;

    public ProductAttributeController(ProductAttributeService attributes) {
        this.attributes = attributes;
    }

    @GetMapping
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public List<ProductAttributeDto> list(@RequestParam Long companyId) {
        return attributes.list(companyId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#request.companyUid,'company','PRODUCT.MANAGE')")
    public ProductAttributeDto create(@Valid @RequestBody CreateProductAttributeRequest request) {
        return attributes.create(request);
    }

    @PutMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('PRODUCT.MANAGE')")
    public ProductAttributeDto update(@PathVariable String uid,
                                      @Valid @RequestBody SaveProductAttributeRequest request) {
        return attributes.update(uid, request);
    }

    @PostMapping("/uid/{uid}/values")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('PRODUCT.MANAGE')")
    public ProductAttributeDto addValue(@PathVariable String uid,
                                        @Valid @RequestBody SaveAttributeValueRequest request) {
        return attributes.addValue(uid, request);
    }

    @PutMapping("/values/uid/{uid}")
    @PreAuthorize("@perm.has('PRODUCT.MANAGE')")
    public ProductAttributeDto updateValue(@PathVariable String uid,
                                           @Valid @RequestBody SaveAttributeValueRequest request) {
        return attributes.updateValue(uid, request);
    }
}
