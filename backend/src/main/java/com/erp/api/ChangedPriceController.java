package com.erp.api;

import com.erp.modules.products.domain.dto.ChangedPricesDto;
import com.erp.modules.products.service.ChangedPriceQuery;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Products whose selling price at the caller's branch changed since a date (#493). */
@RestController
@RequestMapping("/api/v1/product-prices")
public class ChangedPriceController {

    private final ChangedPriceQuery changedPrices;

    public ChangedPriceController(ChangedPriceQuery changedPrices) {
        this.changedPrices = changedPrices;
    }

    @GetMapping("/changed")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public ChangedPricesDto changed(
            @RequestParam Long companyId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate since,
            @RequestParam(required = false) Long afterId,
            @RequestParam(defaultValue = "500") int limit) {
        return changedPrices.changedSince(companyId, since, afterId, limit);
    }
}
