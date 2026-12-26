package com.erp.api;

import com.erp.modules.stock.domain.dto.RegisterSerialsRequest;
import com.erp.modules.stock.domain.dto.RetireSerialsRequest;
import com.erp.modules.stock.domain.dto.SerialSearchDto;
import com.erp.modules.stock.domain.dto.SerialStockStatusDto;
import com.erp.modules.stock.domain.dto.StockSerialDto;
import com.erp.modules.stock.domain.enums.SerialStatus;
import com.erp.modules.stock.service.SerialSearchQuery;
import com.erp.modules.stock.service.StockSerialService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stock serial number read surface (ADR-0028 D-7, FR-INVD-23..27).
 *
 * <p>Units enter and leave stock through receipts, sales, transfers and adjustments. The writes
 * here only correct the numbers, never a quantity: {@link #register} gives them to units already on
 * the shelf, {@link #retire} takes off file those whose unit is gone (ADR-0078).
 *
 * <p>Permission gate: {@code STOCK.VIEW}; the writes need {@code STOCK.ADJUST}.
 */
@RestController
@RequestMapping("/api/v1/stock-serials")
public class StockSerialController {

    private final StockSerialService serialService;

    private final SerialSearchQuery search;

    public StockSerialController(StockSerialService serialService, SerialSearchQuery search) {
        this.serialService = serialService;
        this.search = search;
    }

    /** GET /api/v1/stock-serials/search?serialNumber= - a unit and its sales, in the active company. */
    @GetMapping("/search")
    @PreAuthorize("@perm.has('STOCK.VIEW')")
    public List<SerialSearchDto> search(@RequestParam String serialNumber) {
        return search.search(serialNumber);
    }

    /** Units with and without a number at one location of the active branch (default: where it sells). */
    @GetMapping("/status")
    @PreAuthorize("@perm.has('STOCK.ADJUST')")
    public SerialStockStatusDto status(@RequestParam String productUid,
                                       @RequestParam(required = false) String locationUid) {
        return serialService.stockStatus(productUid, locationUid);
    }

    /** Gives numbers to units already in stock at the active branch; never beyond stock on hand. */
    @PostMapping("/register")
    @PreAuthorize("@perm.has('STOCK.ADJUST')")
    public SerialStockStatusDto register(@Valid @RequestBody RegisterSerialsRequest request) {
        return serialService.register(request);
    }

    /** Takes numbers off file whose units are no longer here; no quantity moves (ADR-0078). */
    @PostMapping("/retire")
    @PreAuthorize("@perm.has('STOCK.ADJUST')")
    public SerialStockStatusDto retire(@Valid @RequestBody RetireSerialsRequest request) {
        return serialService.retire(request);
    }

    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.scoped(#uid, 'stockserial', 'STOCK.VIEW')")
    public StockSerialDto getByUid(@PathVariable String uid) {
        return serialService.getByUid(uid);
    }

    /**
     * GET /api/v1/stock-serials/lookup?companyId=&productId=&serialNumber=
     * Look up a specific serial by serial number within a company-product scope.
     */
    @GetMapping("/lookup")
    @PreAuthorize("@perm.has('STOCK.VIEW')")
    public StockSerialDto lookup(@RequestParam Long companyId,
                                  @RequestParam Long productId,
                                  @RequestParam String serialNumber) {
        return serialService.lookup(companyId, productId, serialNumber);
    }

    /**
     * GET /api/v1/stock-serials?companyId=&locationId=&productId=[&status=IN_STOCK]
     * Paged list at a location for a product; status filter optional.
     */
    @GetMapping
    @PreAuthorize("@perm.has('STOCK.VIEW')")
    public ApiResponse<List<StockSerialDto>> listAtLocation(
            @RequestParam Long companyId,
            @RequestParam Long locationId,
            @RequestParam Long productId,
            @RequestParam(required = false) SerialStatus status,
            Pageable pageable) {
        Page<StockSerialDto> page =
                serialService.listAtLocation(companyId, locationId, productId, status, pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }

    /**
     * GET /api/v1/stock-serials/product/uid/{productUid}?companyId=
     * Full history paged list by product uid (FR-INVD-27).
     */
    @GetMapping("/product/uid/{productUid}")
    @PreAuthorize("@perm.has('STOCK.VIEW')")
    public ApiResponse<List<StockSerialDto>> listByProduct(
            @PathVariable String productUid,
            @RequestParam Long companyId,
            Pageable pageable) {
        Page<StockSerialDto> page = serialService.listByProductUid(companyId, productUid, pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }
}
