package com.erp.modules.products.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.products.domain.dto.PosScanMatchDto;
import com.erp.modules.products.domain.dto.ProductBarcodeDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.ResolveUnitPricesRequest;
import com.erp.modules.products.domain.dto.ResolvedUnitPriceDto;
import com.erp.modules.products.domain.dto.UnitOfMeasureDto;
import com.erp.modules.products.domain.enums.BarcodeType;
import com.erp.modules.products.domain.enums.UnitPriceStatus;
import com.erp.modules.products.repository.ProductBarcodeRepository;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.platform.common.api.NotFoundException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/** G-54 — the one-trip till scan resolves in the order the till's separate calls did. */
class PosLookupServiceImplTest {

    private static final long CO = 7L;

    private ProductService products;
    private UnitPriceLookupService prices;
    private ProductBarcodeRepository barcodes;
    private ProductBulkPackRepository packs;
    private PosLookupServiceImpl service;

    private ProductDto bread;

    @BeforeEach
    void setUp() {
        products = mock(ProductService.class);
        prices = mock(UnitPriceLookupService.class);
        barcodes = mock(ProductBarcodeRepository.class);
        packs = mock(ProductBulkPackRepository.class);
        ProductVariantService variants = mock(ProductVariantService.class);
        when(variants.withVariants(any(), any())).thenAnswer(inv -> inv.getArgument(1));
        service = new PosLookupServiceImpl(products, prices, barcodes, packs, variants);

        bread = mock(ProductDto.class);
        when(bread.id()).thenReturn(11L);
        when(bread.uid()).thenReturn("P-BREAD");
        when(bread.code()).thenReturn("BRD-01");
        when(bread.baseUnitUid()).thenReturn("U-PCS");
        when(products.getByUid("P-BREAD")).thenReturn(bread);
        when(products.listBulkPacks(anyString())).thenReturn(List.of());
        when(products.listSoldHere(eq(CO), anyString(), any(), any(Pageable.class)))
                .thenReturn(Page.empty());
        when(prices.resolve(any())).thenAnswer(inv -> {
            ResolveUnitPricesRequest r = inv.getArgument(0);
            return List.of(new ResolvedUnitPriceDto(r.productUids().get(0),
                    r.unitUid() == null ? "U-PCS" : r.unitUid(), new BigDecimal("1000"), "TZS",
                    false, UnitPriceStatus.RESOLVED));
        });
    }

    private static ProductBarcodeDto barcode(String value, Long uomId) {
        return new ProductBarcodeDto(1L, "BC-1", 11L, "P-BREAD", CO, value, BarcodeType.EAN,
                uomId, true, null, null, null);
    }

    private static UnitOfMeasureDto unit(long id, String uid) {
        UnitOfMeasureDto u = mock(UnitOfMeasureDto.class);
        when(u.id()).thenReturn(id);
        when(u.uid()).thenReturn(uid);
        return u;
    }

    @Test
    void barcode_resolvesProductAndPriceForTheBasketCustomer() {
        when(products.lookupBarcode(CO, "6001234567890", true)).thenReturn(barcode("6001234567890", null));

        PosScanMatchDto m = service.scan(CO, " 6001234567890 ", "C-1", "TZS");

        assertThat(m.found()).isTrue();
        assertThat(m.matchedBy()).isEqualTo(PosScanMatchDto.BY_BARCODE);
        assertThat(m.product()).isSameAs(bread);
        assertThat(m.unitUid()).isNull();
        assertThat(m.price().amount()).isEqualByComparingTo("1000");
        ArgumentCaptor<ResolveUnitPricesRequest> asked = ArgumentCaptor.forClass(ResolveUnitPricesRequest.class);
        verify(prices).resolve(asked.capture());
        assertThat(asked.getValue().customerUid()).isEqualTo("C-1");
        assertThat(asked.getValue().currency()).isEqualTo("TZS");
        verify(products, never()).listSoldHere(anyLong(), anyString(), any(), any(Pageable.class));
    }

    @Test
    void packLabel_sellsAndPricesThePackUnit() {
        when(products.lookupBarcode(CO, "CTN-24", true)).thenReturn(barcode("CTN-24", 2L));
        List<UnitOfMeasureDto> units = List.of(unit(1, "U-PCS"), unit(2, "U-CTN"));
        when(products.listProductUnits("P-BREAD")).thenReturn(units);

        PosScanMatchDto m = service.scan(CO, "CTN-24", null, null);

        assertThat(m.unitUid()).isEqualTo("U-CTN");
        assertThat(m.price().unitUid()).isEqualTo("U-CTN");
    }

    @Test
    void labelOnTheBaseUnitOrAnUnknownUnit_sellsTheBaseUnit() {
        when(products.lookupBarcode(CO, "111111", true)).thenReturn(barcode("111111", 1L));
        when(products.lookupBarcode(CO, "222222", true)).thenReturn(barcode("222222", 99L));
        List<UnitOfMeasureDto> units = List.of(unit(1, "U-PCS"));
        when(products.listProductUnits("P-BREAD")).thenReturn(units);

        assertThat(service.scan(CO, "111111", null, null).unitUid()).isNull();
        assertThat(service.scan(CO, "222222", null, null).unitUid()).isNull();
    }

    @Test
    void noBarcode_fallsBackToAnExactCodeOnTheBranchMenu() {
        when(products.lookupBarcode(CO, "brd-01", true)).thenThrow(new NotFoundException("Barcode not found."));
        ProductDto other = mock(ProductDto.class);
        when(other.code()).thenReturn("BRD-010");
        when(products.listSoldHere(eq(CO), eq("brd-01"), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(other, bread)));

        PosScanMatchDto m = service.scan(CO, "brd-01", null, null);

        assertThat(m.found()).isTrue();
        assertThat(m.matchedBy()).isEqualTo(PosScanMatchDto.BY_CODE);
        assertThat(m.product()).isSameAs(bread);
        assertThat(m.barcode()).isNull();
    }

    @Test
    void noMatch_isNotFoundCarryingTheLookupsOwnWords() {
        when(products.lookupBarcode(CO, "6009999999999", true))
                .thenThrow(new NotFoundException("This item is not sold at this branch."));

        PosScanMatchDto m = service.scan(CO, "6009999999999", null, null);

        assertThat(m.found()).isFalse();
        assertThat(m.refusal()).isEqualTo("This item is not sold at this branch.");
        assertThat(m.product()).isNull();
    }

    @Test
    void aPricingFailure_neverBlocksTheScan() {
        when(products.lookupBarcode(CO, "6001234567890", true)).thenReturn(barcode("6001234567890", null));
        doThrow(new NotFoundException("Customer not found.")).when(prices).resolve(any());

        PosScanMatchDto m = service.scan(CO, "6001234567890", "C-GONE", "TZS");

        assertThat(m.found()).isTrue();
        assertThat(m.price()).as("the till prices the line itself").isNull();
    }

    @Test
    void blankOrOverlongInput_matchesNothingWithoutAsking() {
        assertThat(service.scan(CO, "  ", null, null).found()).isFalse();
        assertThat(service.scan(CO, "x".repeat(200), null, null).found()).isFalse();
        verify(products, never()).lookupBarcode(anyLong(), anyString(), eq(true));
    }

    @Test
    void cataloguePage_isCappedAndBatchesBarcodesAndPacks() {
        when(products.listSoldHere(eq(CO), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(bread)));
        when(barcodes.findByCompanyIdAndProductIdIn(eq(CO), anyCollection())).thenReturn(List.of());
        when(packs.findWithUnitByCompanyIdAndProductIdIn(eq(CO), anyCollection())).thenReturn(List.of());

        var page = service.cataloguePage(CO, 0, 10_000);

        assertThat(page.getContent()).singleElement().satisfies(i -> {
            assertThat(i.product()).isSameAs(bread);
            assertThat(i.barcodes()).isEmpty();
            assertThat(i.packs()).isEmpty();
        });
        ArgumentCaptor<Pageable> asked = ArgumentCaptor.forClass(Pageable.class);
        verify(products).listSoldHere(eq(CO), eq(null), eq(null), asked.capture());
        assertThat(asked.getValue().getPageSize()).isEqualTo(PosLookupService.MAX_CATALOGUE_PAGE);
        assertThat(asked.getValue().getSort().getOrderFor("id")).isNotNull();
    }
}
