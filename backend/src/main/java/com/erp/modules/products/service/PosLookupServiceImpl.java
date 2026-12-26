package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.PosCatalogueItemDto;
import com.erp.modules.products.domain.dto.PosScanMatchDto;
import com.erp.modules.products.domain.dto.ProductBarcodeDto;
import com.erp.modules.products.domain.dto.ProductBulkPackDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.ResolveUnitPricesRequest;
import com.erp.modules.products.domain.dto.ResolvedUnitPriceDto;
import com.erp.modules.products.domain.dto.UnitOfMeasureDto;
import com.erp.modules.products.repository.ProductBarcodeRepository;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.platform.common.api.NotFoundException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Composes the till's existing catalogue reads on the server (G-54). Every rule stays where it
 * lives — {@link ProductService} applies tenant scope and the branch menu, the price resolver
 * prices — so this class adds no rule of its own, only fewer round trips.
 */
@Service
public class PosLookupServiceImpl implements PosLookupService {

    private static final Logger log = LoggerFactory.getLogger(PosLookupServiceImpl.class);

    /** The till's own search size when it looks for an exact product code. */
    static final int CODE_SEARCH_SIZE = 40;

    /** Longer than any barcode or product code; anything longer cannot match. */
    static final int MAX_CODE_LENGTH = 128;

    private final ProductService productService;
    private final UnitPriceLookupService unitPrices;
    private final ProductBarcodeRepository barcodes;
    private final ProductBulkPackRepository bulkPacks;
    private final ProductVariantService variants;

    public PosLookupServiceImpl(ProductService productService,
                                UnitPriceLookupService unitPrices,
                                ProductBarcodeRepository barcodes,
                                ProductBulkPackRepository bulkPacks,
                                ProductVariantService variants) {
        this.variants = variants;
        this.productService = productService;
        this.unitPrices = unitPrices;
        this.barcodes = barcodes;
        this.bulkPacks = bulkPacks;
    }

    /**
     * Deliberately NOT one transaction: each step runs in the read transaction of the service it
     * calls. The barcode lookup answers "no match" by throwing, and inside a shared transaction that
     * would mark the whole read rollback-only and fail the code match that follows.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PosScanMatchDto scan(Long companyId, String code, String customerUid, String currency) {
        String value = code == null ? "" : code.trim();
        if (value.isEmpty() || value.length() > MAX_CODE_LENGTH) {
            return PosScanMatchDto.notFound(null);
        }

        // 1) Barcode — exact or embedded, refused when not sold at this branch (soldHere = true),
        //    exactly as GET /products/barcode-lookup?soldHere=true answers the till.
        String refusal = null;
        ProductBarcodeDto barcode = null;
        try {
            barcode = productService.lookupBarcode(companyId, value, true);
        } catch (NotFoundException e) {
            refusal = e.getMessage();
        }
        if (barcode != null) {
            ProductDto product = productOrNull(barcode.productUid());
            if (product != null) {
                String unitUid = scannedUnitUid(barcode.uomId(), product);
                return new PosScanMatchDto(true, PosScanMatchDto.BY_BARCODE, null, barcode, product,
                        productService.listBulkPacks(product.uid()), unitUid,
                        priceOrNull(product.uid(), unitUid, customerUid, currency));
            }
        }

        // 2) An exact product code on this branch's menu — the till's own search (same size, same
        //    case-insensitive equality), so a keyed internal code resolves as it always did.
        ProductDto byCode = productService
                .listSoldHere(companyId, value, null, PageRequest.of(0, CODE_SEARCH_SIZE))
                .getContent().stream()
                .filter(p -> p.code() != null && p.code().equalsIgnoreCase(value))
                .findFirst()
                .orElse(null);
        if (byCode != null) {
            return new PosScanMatchDto(true, PosScanMatchDto.BY_CODE, null, null, byCode,
                    productService.listBulkPacks(byCode.uid()), null,
                    priceOrNull(byCode.uid(), null, customerUid, currency));
        }
        return PosScanMatchDto.notFound(refusal);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PosCatalogueItemDto> cataloguePage(Long companyId, int page, int size) {
        int pageSize = Math.max(1, Math.min(size, MAX_CATALOGUE_PAGE));
        // The same list the till pages today (soldHere, tenant-scoped in the service), sorted by id
        // so a concurrent edit cannot shift a product between pages and skip it (ADR-0068 D-2).
        Page<ProductDto> products = productService.listSoldHere(companyId, null, null,
                PageRequest.of(Math.max(0, page), pageSize, Sort.by(Sort.Direction.ASC, "id")));
        List<Long> ids = products.getContent().stream().map(ProductDto::id).toList();
        if (ids.isEmpty()) {
            return products.map(p -> new PosCatalogueItemDto(p, List.of(), List.of()));
        }
        Map<Long, List<ProductBarcodeDto>> barcodesByProduct =
                barcodes.findByCompanyIdAndProductIdIn(companyId, ids).stream()
                        .map(ProductBarcodeDto::from)
                        .collect(Collectors.groupingBy(ProductBarcodeDto::productId));
        Map<Long, List<ProductBulkPackDto>> packsByProduct =
                bulkPacks.findWithUnitByCompanyIdAndProductIdIn(companyId, ids).stream()
                        .map(ProductBulkPackDto::from)
                        .collect(Collectors.groupingBy(ProductBulkPackDto::productId));
        // One more query for the page (#489), so the till can group variants while offline too.
        Map<Long, ProductDto> grouped = variants.withVariants(companyId, products.getContent())
                .stream().collect(Collectors.toMap(ProductDto::id, p -> p));
        return products.map(p -> new PosCatalogueItemDto(grouped.get(p.id()),
                barcodesByProduct.getOrDefault(p.id(), List.of()),
                packsByProduct.getOrDefault(p.id(), List.of())));
    }

    /** The product behind a barcode, or null when it is gone — the till then searches instead. */
    private ProductDto productOrNull(String productUid) {
        try {
            return productService.getByUid(productUid);
        } catch (NotFoundException e) {
            return null;
        }
    }

    /**
     * The uid of the unit a pack label names ({@code uomId}), or null for the base unit — also when
     * the unit is not one the product is sold in, which the till treats as the base unit too.
     */
    private String scannedUnitUid(Long uomId, ProductDto product) {
        if (uomId == null) {
            return null;
        }
        for (UnitOfMeasureDto u : productService.listProductUnits(product.uid())) {
            if (uomId.equals(u.id())) {
                return u.uid().equals(product.baseUnitUid()) ? null : u.uid();
            }
        }
        return null;
    }

    /**
     * The resolver's price for one unit, or null when it could not answer (an unknown customer, a
     * pricing error). The till then asks {@code /product-prices/resolve} itself, as it always has,
     * and shows that answer — a failed price never blocks the scan.
     */
    private ResolvedUnitPriceDto priceOrNull(String productUid, String unitUid, String customerUid,
                                             String currency) {
        try {
            List<ResolvedUnitPriceDto> rows = unitPrices.resolve(new ResolveUnitPricesRequest(
                    List.of(productUid), unitUid, blankToNull(customerUid), blankToNull(currency)));
            return rows.isEmpty() ? null : rows.get(0);
        } catch (RuntimeException e) {
            log.debug("POS scan: price not resolved for {} ({})", productUid, e.getClass().getSimpleName());
            return null;
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
