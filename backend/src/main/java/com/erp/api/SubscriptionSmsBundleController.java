package com.erp.api;

import com.erp.modules.subscription.domain.dto.SaveSmsBundleRequest;
import com.erp.modules.subscription.domain.dto.SmsBundleDto;
import com.erp.modules.subscription.service.SmsBundleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The SMS bundles the platform sells to tenants (ADR-0090). */
@RestController
@RequestMapping("/api/v1/subscription-sms-bundles")
@Tag(name = "Tenant subscriptions")
public class SubscriptionSmsBundleController {

    private final SmsBundleService bundles;

    public SubscriptionSmsBundleController(SmsBundleService bundles) {
        this.bundles = bundles;
    }

    @GetMapping
    @Operation(summary = "Every SMS bundle, including those no longer sold")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public List<SmsBundleDto> list() {
        return bundles.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add an SMS bundle with its price before VAT")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public SmsBundleDto create(@Valid @RequestBody SaveSmsBundleRequest request) {
        return bundles.create(request);
    }

    @PutMapping("/uid/{uid}")
    @Operation(summary = "Change a bundle or stop selling it; issued invoices do not change")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public SmsBundleDto update(@PathVariable String uid,
                               @Valid @RequestBody SaveSmsBundleRequest request) {
        return bundles.update(uid, request);
    }
}
