package com.erp.api;

import com.erp.modules.sales.domain.dto.AddRestaurantTipRequest;
import com.erp.modules.sales.domain.dto.RestaurantTipDto;
import com.erp.modules.sales.domain.dto.VoidRestaurantTipRequest;
import com.erp.modules.sales.service.RestaurantTipService;
import jakarta.validation.Valid;
import java.util.List;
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
 * Tips on restaurant orders (ADR-0085 A-5). Tips given with the payment go in the payment itself;
 * paying them out to the waiter is on {@link PosSessionController}.
 */
@RestController
@RequestMapping("/api/v1/restaurant")
public class RestaurantTipController {

    private final RestaurantTipService tips;

    public RestaurantTipController(RestaurantTipService tips) {
        this.tips = tips;
    }

    /** Send an {@code Idempotency-Key} and reuse it on a retry, so a tip is never taken twice. */
    @PostMapping("/orders/uid/{uid}/tips")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE') and @perm.has('POS.SALE.CREATE')")
    public RestaurantTipDto add(
            @PathVariable String uid,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody AddRestaurantTipRequest request) {
        return tips.add(uid, idempotencyKey, request);
    }

    @GetMapping("/orders/uid/{uid}/tips")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public List<RestaurantTipDto> list(@PathVariable String uid) {
        return tips.list(uid);
    }

    /** Order-takers may call it; the service needs {@code RESTAURANT.ORDER.VOID} or an approval. */
    @PostMapping("/tips/uid/{uid}/void")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantTipDto cancel(@PathVariable String uid,
                                   @Valid @RequestBody VoidRestaurantTipRequest request) {
        return tips.cancel(uid, request);
    }
}
