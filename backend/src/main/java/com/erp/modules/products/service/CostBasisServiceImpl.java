package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.CostBasisDto;
import com.erp.modules.products.domain.dto.SellingPriceQuery;
import com.erp.modules.products.domain.dto.UnitPriceQuoteDto;
import com.erp.modules.products.domain.dto.UnitPriceQuoteResult;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.tax.VatFacts;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CostBasisServiceImpl implements CostBasisService {

    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final PriceResolutionService prices;
    private final VatFacts vatFacts;
    private final ScopeGuard scopeGuard;

    public CostBasisServiceImpl(ProductRepository products, UnitOfMeasureRepository units,
                                PriceResolutionService prices, VatFacts vatFacts,
                                ScopeGuard scopeGuard) {
        this.products = products;
        this.units = units;
        this.prices = prices;
        this.vatFacts = vatFacts;
        this.scopeGuard = scopeGuard;
    }

    @Override
    public CostBasisDto of(Long companyId, Long productId, Long unitId, Long branchId) {
        boolean registered = vatFacts.registered(companyId);
        BigDecimal rate = vatFacts.standardRate(companyId);
        if (productId == null) {
            return new CostBasisDto(registered, rate, null, null);
        }
        Product product = products.findByCompanyIdAndId(companyId, productId)
                .orElseThrow(() -> new NotFoundException("Product not found."));
        UnitPriceQuoteResult quote = prices.findSellingPriceQuote(new SellingPriceQuery(
                companyId, productId, unitId != null ? unitId : product.getBaseUnit().getId(),
                null, null, null, null, null, branchId));
        if (!quote.isResolved()) {
            return new CostBasisDto(registered, rate, null, null);
        }
        UnitPriceQuoteDto price = quote.price();
        // Only a registered company takes VAT out of a standard-rated price.
        BigDecimal net = price.vatInclusive() && registered
                && product.getVatStatus() == VatStatus.STANDARD
                ? price.amount().divide(BigDecimal.ONE.add(rate), 4, RoundingMode.HALF_UP)
                : price.amount();
        return new CostBasisDto(registered, rate, net, price.currency());
    }

    @Override
    public CostBasisDto forCaller(String productUid, String unitUid) {
        RequestContext.Principal caller = RequestContext.get();
        Long companyId = caller.companyId();
        scopeGuard.assertCanActIn(caller, companyId);
        if (productUid == null || productUid.isBlank()) {
            return of(companyId, null, null, null);
        }
        Long productId = products.findByCompanyIdAndUid(companyId, productUid)
                .orElseThrow(() -> new NotFoundException("Product not found.")).getId();
        Long unitId = unitUid == null || unitUid.isBlank() ? null
                : units.findByCompanyIdAndUid(companyId, unitUid)
                        .orElseThrow(() -> new NotFoundException("Unit of measure not found."))
                        .getId();
        return of(companyId, productId, unitId, caller.branchId());
    }
}
