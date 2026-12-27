package com.erp.api;

import com.erp.modules.products.domain.dto.PosOffersDto;
import com.erp.modules.sales.service.PosQuoteService;
import com.erp.modules.products.domain.dto.PosCatalogueItemDto;
import com.erp.modules.products.domain.dto.PosScanMatchDto;
import com.erp.modules.products.service.PosLookupService;
import com.erp.modules.sales.domain.dto.PosScanResultDto;
import com.erp.modules.stock.domain.dto.StockOnHandDto;
import com.erp.modules.stock.service.StockService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import com.erp.platform.security.PermissionChecks;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The till's catalogue reads in fewer round trips (G-54). Pure reads, gated on the same
 * {@code PRODUCT.VIEW} as the barcode lookup and the barcode/pack lists they replace; stock rows are
 * added only for a caller who holds {@code STOCK.VIEW}, as {@code GET /stock/on-hand} requires.
 * Older tills never call these; newer tills fall back to the separate calls when a server answers
 * 404 here.
 */
@RestController
@RequestMapping("/api/v1/pos")
public class PosLookupController {

    private static final Logger log = LoggerFactory.getLogger(PosLookupController.class);

    /** The till's own stock read size for one product code. */
    private static final int STOCK_READ_SIZE = 200;

    private final PosLookupService lookup;
    private final StockService stockService;
    private final PermissionChecks perm;

    private final PosQuoteService quotes;

    public PosLookupController(PosLookupService lookup, StockService stockService,
                               PermissionChecks perm, PosQuoteService quotes) {
        this.quotes = quotes;
        this.lookup = lookup;
        this.stockService = stockService;
        this.perm = perm;
    }

    /**
     * GET /api/v1/pos/scan?companyId=&code=[&customerUid=&currency=] — one scan, one round trip:
     * the product, its packs, the unit the label sells in, the price for the basket's customer and
     * the branch stock. "No match" is {@code found = false}, never a 404.
     */
    @GetMapping("/scan")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public PosScanResultDto scan(@RequestParam Long companyId,
                                 @RequestParam String code,
                                 @RequestParam(required = false) String customerUid,
                                 @RequestParam(required = false) String currency) {
        PosScanMatchDto match = lookup.scan(companyId, code, customerUid, currency);
        return PosScanResultDto.of(match, match.found() ? stockFor(match) : null);
    }

    /** ADR-0086: offers the till may apply while offline. */
    @GetMapping("/offers")
    @PreAuthorize("@perm.has('POS.SALE.CREATE')")
    public PosOffersDto offers(@RequestParam Long companyId) {
        return quotes.offlineOffers(companyId);
    }

    /**
     * GET /api/v1/pos/catalogue?companyId=&page=&size= — one page (by id) of the products sold at
     * the caller's active branch, each with its barcodes and bulk packs: the till's offline cache
     * fills one page per request instead of two requests per product (ADR-0068 D-2 phase 3).
     */
    @GetMapping("/catalogue")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public ApiResponse<List<PosCatalogueItemDto>> catalogue(
            @RequestParam Long companyId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "200") int size) {
        Page<PosCatalogueItemDto> result = lookup.cataloguePage(companyId, page, size);
        return ApiResponse.ok(result.getContent(), PageMeta.from(result));
    }

    /**
     * The branch's on-hand rows for the matched product — the read the till made with
     * {@code GET /stock/on-hand?q=<code>}, kept to that product. Null (no hint) for a caller without
     * STOCK.VIEW, or when stock cannot be read here (no active branch): a stock hint must never
     * stop a scan.
     */
    private List<StockOnHandDto> stockFor(PosScanMatchDto match) {
        if (match.product() == null || !perm.has("STOCK.VIEW")) {
            return null;
        }
        Long productId = match.product().id();
        try {
            return stockService.listOnHand(match.product().code(), PageRequest.of(0, STOCK_READ_SIZE))
                    .getContent().stream()
                    .filter(r -> productId.equals(r.productId()))
                    .toList();
        } catch (RuntimeException e) {
            log.debug("POS scan: stock not read ({})", e.getClass().getSimpleName());
            return null;
        }
    }
}
