package com.erp.api;

import com.erp.modules.sales.domain.dto.PosSaleConflictDto;
import com.erp.modules.sales.domain.dto.ReasonRequest;
import com.erp.modules.sales.domain.dto.RestaurantDeliveryRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantRiderDto;
import com.erp.modules.sales.domain.dto.RestaurantRiderRequest;
import com.erp.modules.sales.domain.dto.RiderOwingDto;
import com.erp.modules.sales.domain.dto.RiderSettlementDto;
import com.erp.modules.sales.domain.dto.SendOutDeliveryRequest;
import com.erp.modules.sales.domain.dto.SettleRiderRequest;
import com.erp.modules.sales.domain.enums.RestaurantDeliveryStatus;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.service.RestaurantDeliveryService;
import com.erp.modules.sales.service.RestaurantRiderService;
import com.erp.platform.common.api.ApiResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Riders, delivery orders on their way and the money riders carry (ADR-0085 C-3, C-4). */
@RestController
@RequestMapping("/api/v1/restaurant")
public class RestaurantDeliveryController {

    private final RestaurantDeliveryService deliveries;
    private final RestaurantRiderService    riders;

    public RestaurantDeliveryController(RestaurantDeliveryService deliveries,
                                        RestaurantRiderService riders) {
        this.deliveries = deliveries;
        this.riders     = riders;
    }

    // ---------------------------------------------------------------- deliveries

    /** By the day an order was opened; with no day, every unpaid delivery and today's. */
    @GetMapping("/deliveries")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public List<RestaurantOrderDto> deliveries(
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) List<RestaurantDeliveryStatus> status,
            @RequestParam(required = false) String riderUid,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return deliveries.list(branchUid, status, riderUid, from, to);
    }

    @PutMapping("/orders/uid/{uid}/delivery")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantOrderDto change(@PathVariable String uid,
                                     @Valid @RequestBody RestaurantDeliveryRequest request) {
        return deliveries.change(uid, request);
    }

    @PostMapping("/orders/uid/{uid}/delivery/out")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantOrderDto out(@PathVariable String uid,
                                  @Valid @RequestBody(required = false) SendOutDeliveryRequest request) {
        return deliveries.sendOut(uid, request == null ? null : request.riderUid());
    }

    @PostMapping("/orders/uid/{uid}/delivery/delivered")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantOrderDto delivered(@PathVariable String uid) {
        return deliveries.delivered(uid);
    }

    @PostMapping("/orders/uid/{uid}/delivery/returned")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public RestaurantOrderDto returned(@PathVariable String uid,
                                       @Valid @RequestBody ReasonRequest request) {
        return deliveries.returned(uid, request.reason());
    }

    // ---------------------------------------------------------------- riders

    @GetMapping("/riders")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE') or @perm.has('RESTAURANT.SETUP.MANAGE')")
    public List<RestaurantRiderDto> riders(@RequestParam(required = false) String branchUid) {
        return riders.list(branchUid);
    }

    @PostMapping("/riders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('RESTAURANT.SETUP.MANAGE')")
    public RestaurantRiderDto createRider(@Valid @RequestBody RestaurantRiderRequest request) {
        return riders.create(request);
    }

    @PutMapping("/riders/uid/{uid}")
    @PreAuthorize("@perm.has('RESTAURANT.SETUP.MANAGE')")
    public RestaurantRiderDto updateRider(@PathVariable String uid,
                                          @Valid @RequestBody RestaurantRiderRequest request) {
        return riders.update(uid, request);
    }

    /** What each rider still has to hand in. */
    @GetMapping("/riders/owing")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE')")
    public List<RiderOwingDto> owing(@RequestParam(required = false) String branchUid) {
        return riders.owing(branchUid);
    }

    /** The rider hands in the money: every order paid in full, or none. */
    @PostMapping("/riders/uid/{uid}/settle")
    @PreAuthorize("@perm.has('RESTAURANT.ORDER.MANAGE') and @perm.has('POS.SALE.CREATE')")
    public RiderSettlementDto settle(@PathVariable String uid,
                                     @Valid @RequestBody SettleRiderRequest request) {
        return riders.settle(uid, request);
    }

    /** A refused payment reads the same here as on the order itself. */
    @ExceptionHandler(PosSaleFlowException.class)
    public ResponseEntity<ApiResponse<PosSaleConflictDto>> handlePosSaleFlow(PosSaleFlowException ex) {
        return RestaurantOrderController.posSaleFlow(ex);
    }
}
