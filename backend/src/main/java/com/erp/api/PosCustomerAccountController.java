package com.erp.api;

import com.erp.modules.sales.domain.dto.PosCustomerAccountDto;
import com.erp.modules.sales.domain.dto.PosDebtPaymentDto;
import com.erp.modules.sales.domain.dto.PosDebtPaymentRequest;
import com.erp.modules.sales.service.PosCustomerAccountService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * A customer's account at the till (G-44, owner ruling 2026-12-23).
 *
 * <ul>
 *   <li>{@code GET /api/v1/pos/customers/uid/{uid}/account} — the balance a till shows when a named
 *       customer is picked. Gated by the seeded {@code AR.VIEW} (CASHIER holds it) and scoped to the
 *       customer's company.</li>
 *   <li>{@code POST /api/v1/pos/sessions/uid/{uid}/debt-payments} — a customer paying what they
 *       owe, taken on the caller's own open session. Gated by the seeded {@code AR.RECEIPT.RECORD}
 *       (CASHIER holds it) and scoped to the session's company. Supply an {@code Idempotency-Key}
 *       and reuse it on a retry: the same key never records the money twice.</li>
 * </ul>
 * No new permission codes. Online only: the offline till does not call either.
 */
@RestController
@RequestMapping("/api/v1/pos")
public class PosCustomerAccountController {

    private final PosCustomerAccountService service;

    public PosCustomerAccountController(PosCustomerAccountService service) {
        this.service = service;
    }

    @GetMapping("/customers/uid/{uid}/account")
    @PreAuthorize("@perm.scoped(#uid,'customer','AR.VIEW')")
    public PosCustomerAccountDto account(@PathVariable String uid) {
        return service.account(uid);
    }

    @PostMapping("/sessions/uid/{uid}/debt-payments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#uid,'possession','AR.RECEIPT.RECORD')")
    public PosDebtPaymentDto takeDebtPayment(
            @PathVariable String uid,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody PosDebtPaymentRequest req) {
        return service.takeDebtPayment(uid, idempotencyKey, req);
    }
}
