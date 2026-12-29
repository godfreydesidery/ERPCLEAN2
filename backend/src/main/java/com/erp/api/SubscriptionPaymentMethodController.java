package com.erp.api;

import com.erp.modules.subscription.domain.dto.PaymentMethodDto;
import com.erp.modules.subscription.domain.dto.SavePaymentMethodRequest;
import com.erp.modules.subscription.service.SubscriptionPaymentMethodService;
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

/** The platform's bank and mobile money details for subscription invoices (ADR-0089). */
@RestController
@RequestMapping("/api/v1/subscription-payment-methods")
@Tag(name = "Tenant subscriptions")
public class SubscriptionPaymentMethodController {

    private final SubscriptionPaymentMethodService methods;

    public SubscriptionPaymentMethodController(SubscriptionPaymentMethodService methods) {
        this.methods = methods;
    }

    @GetMapping
    @Operation(summary = "How tenants can pay, including the methods that are switched off")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public List<PaymentMethodDto> list() {
        return methods.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a bank account or mobile money number")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public PaymentMethodDto create(@Valid @RequestBody SavePaymentMethodRequest request) {
        return methods.create(request);
    }

    @PutMapping("/uid/{uid}")
    @Operation(summary = "Change it, or switch it off; unpaid invoices show the new details")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public PaymentMethodDto update(@PathVariable String uid,
                                   @Valid @RequestBody SavePaymentMethodRequest request) {
        return methods.update(uid, request);
    }
}
