package com.erp.modules.products.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.products.domain.dto.CostBasisDto;
import com.erp.modules.products.domain.dto.UnitPriceQuoteDto;
import com.erp.modules.products.domain.dto.UnitPriceQuoteResult;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.UnitOfMeasure;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.platform.common.tax.VatFacts;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Issue #598: the selling price a typed cost is compared with. */
class CostBasisServiceImplTest {

    private final ProductRepository products = mock(ProductRepository.class);
    private final PriceResolutionService prices = mock(PriceResolutionService.class);
    private final VatFacts vat = mock(VatFacts.class);
    private final Product product = mock(Product.class);
    private final CostBasisServiceImpl service = new CostBasisServiceImpl(products,
            mock(UnitOfMeasureRepository.class), prices, vat, mock(ScopeGuard.class));

    @BeforeEach
    void setUp() {
        when(products.findByCompanyIdAndId(1L, 2L)).thenReturn(Optional.of(product));
        UnitOfMeasure base = mock(UnitOfMeasure.class);
        when(product.getBaseUnit()).thenReturn(base);
        when(product.getVatStatus()).thenReturn(VatStatus.STANDARD);
        when(vat.registered(1L)).thenReturn(true);
        when(vat.standardRate(1L)).thenReturn(new BigDecimal("0.18"));
        price(true);
    }

    private void price(boolean vatInclusive) {
        when(prices.findSellingPriceQuote(any())).thenReturn(UnitPriceQuoteResult.resolved(
                new UnitPriceQuoteDto(new BigDecimal("1180"), "TZS", vatInclusive, null, null, null)));
    }

    @Test
    void takesVatOutOfAnInclusivePrice_ofARegisteredCompany() {
        CostBasisDto basis = service.of(1L, 2L, null, null);

        assertThat(basis.sellingPriceNet()).isEqualByComparingTo("1000");
        assertThat(basis.belowCost(new BigDecimal("1100"), "TZS")).isTrue();
        assertThat(basis.belowCost(new BigDecimal("1000"), "TZS")).isFalse();
        assertThat(basis.belowCost(new BigDecimal("1100"), "USD")).isFalse();
    }

    @Test
    void leavesThePriceWhole_whenThereIsNoVatInIt() {
        when(vat.registered(1L)).thenReturn(false);
        assertThat(service.of(1L, 2L, null, null).sellingPriceNet()).isEqualByComparingTo("1180");
        when(vat.registered(1L)).thenReturn(true);
        price(false);
        assertThat(service.of(1L, 2L, null, null).sellingPriceNet()).isEqualByComparingTo("1180");
        price(true);
        when(product.getVatStatus()).thenReturn(VatStatus.EXEMPT);
        assertThat(service.of(1L, 2L, null, null).sellingPriceNet()).isEqualByComparingTo("1180");
    }

    @Test
    void aNewProduct_givesOnlyTheVatFacts() {
        CostBasisDto basis = service.of(1L, null, null, null);
        assertThat(basis.vatRegistered()).isTrue();
        assertThat(basis.sellingPriceNet()).isNull();
        assertThat(basis.belowCost(BigDecimal.TEN, null)).isFalse();
    }
}
