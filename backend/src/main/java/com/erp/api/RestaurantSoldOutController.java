package com.erp.api;

import com.erp.modules.sales.domain.dto.SetSoldOutRequest;
import com.erp.modules.sales.domain.dto.SoldOutDto;
import com.erp.modules.sales.service.SoldOutService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Items that are sold out, or nearly, today (ADR-0085 A-1). */
@RestController
@RequestMapping("/api/v1/restaurant/sold-out")
public class RestaurantSoldOutController {

    private final SoldOutService soldOut;

    public RestaurantSoldOutController(SoldOutService soldOut) {
        this.soldOut = soldOut;
    }

    /** Today's marks only; everyone who takes orders or sells may see them. */
    @GetMapping
    @PreAuthorize("@perm.has('RESTAURANT.KITCHEN.MANAGE') or @perm.has('RESTAURANT.SETUP.MANAGE')"
            + " or @perm.has('RESTAURANT.ORDER.MANAGE') or @perm.has('POS.SALE.CREATE')")
    public List<SoldOutDto> list(@RequestParam(required = false) String branchUid) {
        return soldOut.list(branchUid);
    }

    /** 0 = sold out, N = only N left from now. Sending it again replaces it. */
    @PutMapping
    @PreAuthorize("@perm.has('RESTAURANT.KITCHEN.MANAGE') or @perm.has('RESTAURANT.SETUP.MANAGE')")
    public SoldOutDto set(@Valid @RequestBody SetSoldOutRequest request) {
        return soldOut.set(request);
    }

    /** Available again. */
    @DeleteMapping("/product/uid/{productUid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@perm.has('RESTAURANT.KITCHEN.MANAGE') or @perm.has('RESTAURANT.SETUP.MANAGE')")
    public void clear(@PathVariable String productUid,
                      @RequestParam(required = false) String branchUid) {
        soldOut.clear(branchUid, productUid);
    }
}
