package com.erp.api;

import com.erp.modules.sales.domain.dto.ReasonRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationRequest;
import com.erp.modules.sales.domain.dto.SeatReservationRequest;
import com.erp.modules.sales.domain.enums.RestaurantReservationStatus;
import com.erp.modules.sales.domain.dto.KeepDepositRequest;
import com.erp.modules.sales.domain.dto.RefundDepositRequest;
import com.erp.modules.sales.domain.dto.TakeDepositRequest;
import com.erp.modules.sales.service.RestaurantDepositService;
import com.erp.modules.sales.service.RestaurantReservationService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Table bookings (ADR-0085 C-1). */
@RestController
@RequestMapping("/api/v1/restaurant/reservations")
public class RestaurantReservationController {

    private final RestaurantReservationService reservations;
    private final RestaurantDepositService deposits;

    public RestaurantReservationController(RestaurantReservationService reservations,
                                           RestaurantDepositService deposits) {
        this.reservations = reservations;
        this.deposits     = deposits;
    }

    /** By the day a booking is for (the company's business days); today when no day is given. */
    @GetMapping
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public List<RestaurantReservationDto> list(
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) List<RestaurantReservationStatus> status) {
        return reservations.list(branchUid, from, to, status);
    }

    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantReservationDto get(@PathVariable String uid) {
        return reservations.get(uid);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantReservationDto create(@Valid @RequestBody RestaurantReservationRequest request) {
        return reservations.create(request);
    }

    @PutMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantReservationDto update(@PathVariable String uid,
                                           @Valid @RequestBody RestaurantReservationRequest request) {
        return reservations.update(uid, request);
    }

    /** The guests are here: opens their order and returns it. */
    @PostMapping("/uid/{uid}/seat")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantOrderDto seat(@PathVariable String uid,
                                   @Valid @RequestBody(required = false) SeatReservationRequest request) {
        return reservations.seat(uid, request);
    }

    @PostMapping("/uid/{uid}/cancel")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantReservationDto cancel(@PathVariable String uid,
                                           @Valid @RequestBody ReasonRequest request) {
        return reservations.cancel(uid, request.reason());
    }

    @PostMapping("/uid/{uid}/no-show")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantReservationDto noShow(@PathVariable String uid) {
        return reservations.noShow(uid);
    }

    // ---- deposits (C-2): the Idempotency-Key header or the body's idempotencyKey, either works ----

    @PostMapping("/uid/{uid}/deposits")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE') and @perm.has('POS.SALE.CREATE')")
    public RestaurantReservationDto takeDeposit(
            @PathVariable String uid,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TakeDepositRequest request) {
        return deposits.take(uid, idempotencyKey, request);
    }

    /** A till user may call it; the service needs {@code RESTAURANT.ORDER.VOID} or an approval. */
    @PostMapping("/uid/{uid}/deposits/refund")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE') and @perm.has('POS.SESSION.OPEN')")
    public RestaurantReservationDto refundDeposit(
            @PathVariable String uid,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody RefundDepositRequest request) {
        return deposits.refund(uid, idempotencyKey, request);
    }

    /** Moves no cash; the service needs {@code RESTAURANT.ORDER.VOID} or an approval. */
    @PostMapping("/uid/{uid}/deposits/keep")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantReservationDto keepDeposit(
            @PathVariable String uid,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody KeepDepositRequest request) {
        return deposits.keep(uid, idempotencyKey, request);
    }
}
