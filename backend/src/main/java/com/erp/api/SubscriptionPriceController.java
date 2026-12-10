package com.erp.api;

import com.erp.modules.subscription.domain.dto.SavePricesRequest;
import com.erp.modules.subscription.domain.dto.SubscriptionPriceDto;
import com.erp.modules.subscription.service.SubscriptionBillingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The platform operator's subscription price list (ADR-0075 D-1). Prices exclude VAT. */
@RestController
@RequestMapping("/api/v1/subscription-prices")
@Tag(name = "Tenant subscriptions")
public class SubscriptionPriceController {

    private final SubscriptionBillingService billing;

    public SubscriptionPriceController(SubscriptionBillingService billing) {
        this.billing = billing;
    }

    @GetMapping
    @Operation(summary = "The price of each plan and add-on, per billing cycle")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public List<SubscriptionPriceDto> list() {
        return billing.prices();
    }

    @PutMapping
    @Operation(summary = "Set prices; a row with no amount removes that price")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public List<SubscriptionPriceDto> save(@Valid @RequestBody SavePricesRequest request) {
        return billing.savePrices(request);
    }
}
