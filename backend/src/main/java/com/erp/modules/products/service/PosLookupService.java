package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.PosCatalogueItemDto;
import com.erp.modules.products.domain.dto.PosScanMatchDto;
import org.springframework.data.domain.Page;

/**
 * The till's catalogue reads in as few round trips as possible (G-54: POS-G08, POS-G30).
 *
 * <p>Both are pure reads over the same rules the till's existing calls apply — the branch menu
 * (ADR-0073), the barcode lookup, the price resolver — composed on the server so a scan costs one
 * request and the offline cache fills one page at a time instead of one product at a time.
 */
public interface PosLookupService {

    /** The till never asks for more than this many products in one catalogue page. */
    int MAX_CATALOGUE_PAGE = 500;

    /**
     * Resolves what a till typed or scanned: a barcode first (exact or embedded weight/price,
     * branch menu applied), then an exact product code from this branch's menu — the order the till
     * resolved it in with separate calls. Prices the match for {@code customerUid} in
     * {@code currency} (both optional, as {@code POST /product-prices/resolve}).
     *
     * <p>Never throws for "no match": returns {@link PosScanMatchDto#notFound} with the barcode
     * lookup's own refusal text.
     */
    PosScanMatchDto scan(Long companyId, String code, String customerUid, String currency);

    /**
     * One page of the products sold at the caller's active branch, in a stable order (by id), each
     * with its barcodes and bulk packs. {@code size} is capped at {@link #MAX_CATALOGUE_PAGE}.
     */
    Page<PosCatalogueItemDto> cataloguePage(Long companyId, int page, int size);
}
