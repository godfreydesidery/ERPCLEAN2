package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.products.domain.dto.ProductComponentDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.service.BomExplosionService;
import com.erp.modules.products.service.ProductService;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * ADR-0058: what explodes into components at issue time (sale / delivery) vs what is issued as
 * itself. The reported defect was a stockable, make-to-stock finished good with an ACTIVE
 * manufacturing BOM being re-exploded at sale (double-consuming components, never relieving the
 * finished good). {@link RecipeExplosionResolver#shouldExplodeAtIssue} is the single decision point.
 */
class RecipeExplosionResolverTest {

    private static final String UID = "PROD-UID-1";

    private ProductService products;
    private BomExplosionService boms;
    private RecipeExplosionResolver resolver;

    @BeforeEach
    void setUp() {
        products = mock(ProductService.class);
        boms = mock(BomExplosionService.class);
        resolver = new RecipeExplosionResolver(products, boms);
    }

    private void withKitRecipe(boolean present) {
        when(products.listComponents(UID)).thenReturn(present
                ? List.of(new ProductComponentDto(1L, 1L, 2L, "C-UID", "C", "Comp", BigDecimal.ONE))
                : List.of());
    }

    @Test
    void stockableFinishedGoodWithOnlyManufacturingBom_isNotExploded() {
        withKitRecipe(false);
        when(boms.hasActiveBom(UID)).thenReturn(true);
        // ADR-0058: make-to-stock finished good is issued as itself, NOT exploded.
        assertThat(resolver.shouldExplodeAtIssue(UID, true)).isFalse();
    }

    @Test
    void nonStockableBomPhantom_isExploded() {
        withKitRecipe(false);
        when(boms.hasActiveBom(UID)).thenReturn(true);
        // ADR-0026 D-7: a non-stockable phantom assembled via a BOM still explodes.
        assertThat(resolver.shouldExplodeAtIssue(UID, false)).isTrue();
    }

    @Test
    void stockableKitWithProductComponents_isExploded() {
        withKitRecipe(true);
        // ADR-0010 D-8: a point-of-sale kit recipe always explodes (stockable or not).
        assertThat(resolver.shouldExplodeAtIssue(UID, true)).isTrue();
    }

    @Test
    void plainStockableProductWithNoRecipe_isNotExploded() {
        withKitRecipe(false);
        when(boms.hasActiveBom(UID)).thenReturn(false);
        assertThat(resolver.shouldExplodeAtIssue(UID, true)).isFalse();
    }

    @Test
    void nonStockableProductWithNoRecipe_isNotExploded() {
        withKitRecipe(false);
        when(boms.hasActiveBom(UID)).thenReturn(false);
        assertThat(resolver.shouldExplodeAtIssue(UID, false)).isFalse();
    }

    // ---- ADR-0085 B-3: yield and items made in batches -----------------------------------------

    private void oneComponent(ProductComponentDto component) {
        when(products.listComponents(UID)).thenReturn(List.of(component));
        ProductDto part = mock(ProductDto.class);
        when(part.stockable()).thenReturn(true);
        when(part.id()).thenReturn(2L);
        when(products.getByUid("C-UID")).thenReturn(part);
    }

    @Test
    void aFullYieldChangesNothing_notEvenTheScale() {
        oneComponent(new ProductComponentDto(1L, 1L, 2L, "C-UID", "C", "Comp", new BigDecimal("0.30"),
                new BigDecimal("100.00")));

        // equals(), not compareTo(): the very number a sale posted before the feature.
        assertThat(resolver.explode(UID, new BigDecimal("3.0"))).containsExactly(
                new RecipeExplosionResolver.ExplosionLine(2L, new BigDecimal("-0.900")));
        assertThat(resolver.explodeWithoutYield(UID, new BigDecimal("3.0")))
                .isEqualTo(resolver.explode(UID, new BigDecimal("3.0")));
    }

    @Test
    void aLowerYieldTakesMore() {
        oneComponent(new ProductComponentDto(1L, 1L, 2L, "C-UID", "C", "Comp", new BigDecimal("0.2"),
                new BigDecimal("80")));

        assertThat(resolver.explode(UID, new BigDecimal("4"))).singleElement()
                .satisfies(l -> assertThat(l.quantity()).isEqualByComparingTo("-1"));
        assertThat(resolver.explodeWithoutYield(UID, new BigDecimal("4"))).singleElement()
                .satisfies(l -> assertThat(l.quantity()).isEqualByComparingTo("-0.8"));
        assertThat(RecipeExplosionResolver.usedQuantity(BigDecimal.ONE, new BigDecimal("30")))
                .isEqualByComparingTo("3.333333");
    }

    @Test
    void anItemMadeInBatchesIsIssuedAsItself_butStillHasItsRecipe() {
        withKitRecipe(true);
        ProductDto item = mock(ProductDto.class);
        when(item.madeInBatches()).thenReturn(true);
        when(products.getByUid(UID)).thenReturn(item);

        assertThat(resolver.shouldExplodeAtIssue(UID, true)).isFalse();
        assertThat(resolver.hasIssueRecipe(UID, true)).isTrue();
        // Not kept in stock, there is nothing to issue it from.
        assertThat(resolver.shouldExplodeAtIssue(UID, false)).isTrue();
    }

    @Test
    void theNoteOnAMovementNamesTheDish_whateverTheDishIsCalled() {
        RecipeUse use = new RecipeUse(7L, 2, new BigDecimal("1.500"));
        assertThat(use.note("Stew [#9.9]")).isEqualTo("Used in 1.5 x Stew [#9.9] [#7.2]");
        assertThat(RecipeUse.parse(use.note("Stew [#9.9]")))
                .contains(new RecipeUse(7L, 2, new BigDecimal("1.5")));
        assertThat(RecipeUse.parse(use.itselfNote(null)))
                .contains(new RecipeUse(7L, 2, new BigDecimal("1.5")));
        assertThat(RecipeUse.parse(null)).isEmpty();
        assertThat(RecipeUse.parse("Used in the shop")).isEmpty();
    }
}
