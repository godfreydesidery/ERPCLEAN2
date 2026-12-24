package com.erp.modules.sales.domain.dto;

import com.erp.modules.products.domain.dto.PosScanMatchDto;
import com.erp.modules.products.domain.dto.ProductBarcodeDto;
import com.erp.modules.products.domain.dto.ProductBulkPackDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.ResolvedUnitPriceDto;
import com.erp.modules.stock.domain.dto.StockOnHandDto;
import java.util.List;

/**
 * {@code GET /api/v1/pos/scan} — everything a till needs to ring one scan, in one round trip
 * (G-54, POS-G08): the match ({@link PosScanMatchDto}) plus the branch's on-hand rows for it.
 *
 * @param stock the product's on-hand rows at the caller's active branch, one per stock location,
 *              as {@code GET /stock/on-hand} returns them; null when the caller may not read stock
 *              (no {@code STOCK.VIEW}) or it could not be read — the till then shows no hint, as
 *              before. An empty list means the branch holds none.
 */
public record PosScanResultDto(
        boolean found,
        String matchedBy,
        String refusal,
        ProductBarcodeDto barcode,
        ProductDto product,
        List<ProductBulkPackDto> packs,
        String unitUid,
        ResolvedUnitPriceDto price,
        List<StockOnHandDto> stock) {

    public static PosScanResultDto of(PosScanMatchDto match, List<StockOnHandDto> stock) {
        return new PosScanResultDto(match.found(), match.matchedBy(), match.refusal(),
                match.barcode(), match.product(), match.packs(), match.unitUid(), match.price(),
                match.found() ? stock : null);
    }
}
