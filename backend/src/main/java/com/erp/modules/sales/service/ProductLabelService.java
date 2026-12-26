package com.erp.modules.sales.service;

import com.erp.modules.products.domain.dto.SellingPriceQuery;
import com.erp.modules.products.domain.dto.UnitPriceQuoteDto;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.ProductBarcode;
import com.erp.modules.products.repository.ProductBarcodeRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.service.PriceResolutionService;
import com.erp.modules.sales.domain.dto.LabelRowDto;
import com.erp.modules.sales.domain.dto.PrintLabelsRequest;
import com.erp.modules.sales.domain.entity.TaxRate;
import com.erp.modules.sales.repository.TaxRateRepository;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.money.CurrencyCode;
import com.erp.platform.common.money.CurrencyMinorUnits;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shelf and barcode labels (#493). The price printed is the walk-in price the till charges at the
 * caller's branch, VAT included, so the shelf and the till agree.
 */
@Service
public class ProductLabelService {

    /** 50 A4 sheets of 24. */
    static final int MAX_LABELS = 1200;

    static final int MAX_PRODUCTS = 500;

    private final ProductRepository products;
    private final ProductBarcodeRepository barcodes;
    private final PriceResolutionService prices;
    private final TaxRateRepository taxRates;
    private final CurrencyMinorUnits minorUnits;
    private final CompanyCalendar calendar;
    private final ScopeGuard scopeGuard;

    public ProductLabelService(ProductRepository products, ProductBarcodeRepository barcodes,
                               PriceResolutionService prices, TaxRateRepository taxRates,
                               CurrencyMinorUnits minorUnits, CompanyCalendar calendar,
                               ScopeGuard scopeGuard) {
        this.products = products;
        this.barcodes = barcodes;
        this.prices = prices;
        this.taxRates = taxRates;
        this.minorUnits = minorUnits;
        this.calendar = calendar;
        this.scopeGuard = scopeGuard;
    }

    @Transactional(readOnly = true)
    public byte[] render(PrintLabelsRequest req) {
        return ProductLabelPdf.render(req.kind(), labels(req));
    }

    /** The price and barcode each product's label will carry; ids of another company are left out. */
    @Transactional(readOnly = true)
    public List<LabelRowDto> rows(Long companyId, List<Long> productIds) {
        requireActiveCompany(companyId);
        if (productIds.size() > MAX_PRODUCTS) {
            throw new IllegalArgumentException(
                    "Choose at most " + MAX_PRODUCTS + " products at a time.");
        }
        return productIds.stream().distinct()
                .map(id -> products.findByCompanyIdAndId(companyId, id).orElse(null))
                .filter(java.util.Objects::nonNull)
                .map(p -> new LabelRowDto(p.getId(), p.getUid(), p.getCode(), p.getName(),
                        p.getBaseUnit().getName(), shelfPrice(companyId, p), baseUnitBarcode(p)))
                .toList();
    }

    List<ProductLabelPdf.Label> labels(PrintLabelsRequest req) {
        requireActiveCompany(req.companyId());
        long total = req.items().stream().mapToLong(PrintLabelsRequest.Item::copies).sum();
        if (total > MAX_LABELS) {
            throw new IllegalArgumentException("That is " + total + " labels. Print at most "
                    + MAX_LABELS + " at a time.");
        }
        List<ProductLabelPdf.Label> out = new ArrayList<>();
        for (PrintLabelsRequest.Item item : req.items()) {
            Product p = products.findByCompanyIdAndUid(req.companyId(), item.productUid())
                    .orElseThrow(() -> new NotFoundException("Product not found."));
            String barcode = baseUnitBarcode(p);
            if (req.kind() == PrintLabelsRequest.Kind.BARCODE && barcode == null) {
                throw new IllegalArgumentException(
                        p.getName() + " has no barcode. Give it one first.");
            }
            out.add(new ProductLabelPdf.Label(p.getName(), p.getCode(), p.getBaseUnit().getName(),
                    shelfPrice(req.companyId(), p), barcode, item.copies()));
        }
        return out;
    }

    /** The price depends on the active branch, so the branch must belong to the company asked for. */
    private void requireActiveCompany(Long companyId) {
        RequestContext.Principal who = RequestContext.get();
        scopeGuard.assertCanActIn(who, companyId);
        if (who == null || !companyId.equals(who.companyId())) {
            throw new IllegalArgumentException("Switch to a branch of that company to print its labels.");
        }
    }

    /** The barcode that rings the base unit: a carton's barcode must not go on a single piece. */
    private String baseUnitBarcode(Product p) {
        return barcodes.findByProductId(p.getId()).stream()
                .filter(b -> b.getUomId() == null || b.getUomId().equals(p.getBaseUnit().getId()))
                .sorted((a, b) -> Boolean.compare(b.isPrimary(), a.isPrimary()))
                .map(ProductBarcode::getBarcode).findFirst().orElse(null);
    }

    private String shelfPrice(Long companyId, Product p) {
        Long branchId = RequestContext.get() == null ? null : RequestContext.get().branchId();
        UnitPriceQuoteDto quote = prices.findSellingPriceQuote(new SellingPriceQuery(companyId,
                p.getId(), p.getBaseUnit().getId(), null, null, null, null,
                calendar.today(companyId), branchId)).quote().orElse(null);
        if (quote == null) {
            return null;
        }
        int scale = minorUnits.of(CurrencyCode.of(quote.currency()));
        BigDecimal gross = quote.amount().setScale(scale, RoundingMode.HALF_UP);
        if (!quote.vatInclusive()) {
            BigDecimal rate = taxRates.findByCompanyIdAndVatStatus(companyId, p.getVatStatus())
                    .map(TaxRate::getRate).orElse(BigDecimal.ZERO);
            // Net and VAT rounded apart, exactly as the invoice does for a quantity of one.
            gross = gross.add(gross.multiply(rate).setScale(scale, RoundingMode.HALF_UP));
        }
        return quote.currency() + " " + String.format(java.util.Locale.ROOT, "%,." + scale + "f", gross);
    }
}
