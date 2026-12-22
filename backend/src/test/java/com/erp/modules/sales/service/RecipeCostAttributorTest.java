package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.sales.service.RecipeCostAttributor.Cost;
import com.erp.modules.sales.service.RecipeCostAttributor.DocLine;
import com.erp.modules.sales.service.RecipeCostAttributor.DocMove;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * G-08 / RST-G03: a recipe dish sold at the till used to show cost 0 and 100% margin on the
 * Profitability Report, because its SALE_ISSUE movements are on the ingredients. The attribution
 * gives the ingredients' cost to the dish — exactly, or as unknown — never 0.
 */
class RecipeCostAttributorTest {

    private static final long INV = 1L;
    private static final long CHIPS_MAYAI = 100L;   // dish: 0.3 kg potato + 2 eggs
    private static final long OMELETTE = 101L;      // dish: 3 eggs
    private static final long SODA = 200L;          // sold as itself
    private static final long POTATO = 300L;
    private static final long EGG = 301L;

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    private static final Map<Long, Map<Long, BigDecimal>> RECIPES = Map.of(
            CHIPS_MAYAI, Map.of(POTATO, d("0.3"), EGG, d("2")),
            OMELETTE, Map.of(EGG, d("3")));

    @Test
    void aDishCarriesItsIngredientsCost_notZero() {
        Map<Long, Cost> out = RecipeCostAttributor.attribute(
                List.of(new DocLine(INV, CHIPS_MAYAI, d("2"), true),
                        new DocLine(INV, SODA, d("1"), false)),
                List.of(new DocMove(INV, POTATO, d("0.6"), d("1200"), 0),
                        new DocMove(INV, EGG, d("4"), d("1600"), 0),
                        new DocMove(INV, SODA, d("1"), d("700"), 0)),
                RECIPES);

        assertThat(out.get(CHIPS_MAYAI).value()).isEqualByComparingTo("2800");
        assertThat(out.get(CHIPS_MAYAI).unvalued()).isZero();
        assertThat(out.get(SODA).value()).isEqualByComparingTo("700");
        // The ingredients do not keep the cost as well — it would be counted twice.
        assertThat(out).doesNotContainKeys(POTATO, EGG);
    }

    @Test
    void aSharedIngredientIsSplitByRecipeQuantity_whenItReconciles() {
        // 1 chips mayai (2 eggs) + 1 omelette (3 eggs) = 5 eggs moved at 400 each.
        Map<Long, Cost> out = RecipeCostAttributor.attribute(
                List.of(new DocLine(INV, CHIPS_MAYAI, d("1"), true),
                        new DocLine(INV, OMELETTE, d("1"), true)),
                List.of(new DocMove(INV, POTATO, d("0.3"), d("600"), 0),
                        new DocMove(INV, EGG, d("5"), d("2000"), 0)),
                RECIPES);

        assertThat(out.get(CHIPS_MAYAI).value()).isEqualByComparingTo("1400"); // 600 + 800
        assertThat(out.get(OMELETTE).value()).isEqualByComparingTo("1200");
        assertThat(out.get(CHIPS_MAYAI).unvalued()).isZero();
        assertThat(out.get(OMELETTE).unvalued()).isZero();
    }

    @Test
    void aSharedIngredientThatDoesNotReconcile_makesTheCandidatesUnknown_notZero() {
        // The recipe changed since the sale: 7 eggs moved, today's recipes call for 5.
        Map<Long, Cost> out = RecipeCostAttributor.attribute(
                List.of(new DocLine(INV, CHIPS_MAYAI, d("1"), true),
                        new DocLine(INV, OMELETTE, d("1"), true)),
                List.of(new DocMove(INV, EGG, d("7"), d("2800"), 0)),
                RECIPES);

        assertThat(out.get(CHIPS_MAYAI).unvalued()).isPositive();
        assertThat(out.get(OMELETTE).unvalued()).isPositive();
    }

    @Test
    void anIngredientNoRecipeListsAnyMore_makesEveryDishOnTheBillUnknown() {
        long salt = 302L;
        Map<Long, Cost> out = RecipeCostAttributor.attribute(
                List.of(new DocLine(INV, CHIPS_MAYAI, d("1"), true),
                        new DocLine(INV, OMELETTE, d("1"), true)),
                List.of(new DocMove(INV, salt, d("0.01"), d("5"), 0)),
                RECIPES);

        assertThat(out.get(CHIPS_MAYAI).unvalued()).isPositive();
        assertThat(out.get(OMELETTE).unvalued()).isPositive();
    }

    @Test
    void aProductSoldAsItselfAndUsedInARecipeOnTheSameBill_isSplitByQuantity() {
        // 1 egg sold on its own + 1 chips mayai (2 eggs): 3 eggs moved at 400.
        Map<Long, Cost> out = RecipeCostAttributor.attribute(
                List.of(new DocLine(INV, EGG, d("1"), false),
                        new DocLine(INV, CHIPS_MAYAI, d("1"), true)),
                List.of(new DocMove(INV, EGG, d("3"), d("1200"), 0),
                        new DocMove(INV, POTATO, d("0.3"), d("600"), 0)),
                RECIPES);

        assertThat(out.get(EGG).value()).isEqualByComparingTo("400");
        assertThat(out.get(CHIPS_MAYAI).value()).isEqualByComparingTo("1400");
    }

    @Test
    void anUncostedIngredientMakesTheDishUnknown() {
        Map<Long, Cost> out = RecipeCostAttributor.attribute(
                List.of(new DocLine(INV, CHIPS_MAYAI, d("1"), true)),
                List.of(new DocMove(INV, POTATO, d("0.3"), d("0"), 1),
                        new DocMove(INV, EGG, d("2"), d("800"), 0)),
                RECIPES);

        assertThat(out.get(CHIPS_MAYAI).unvalued()).isPositive();
    }

    @Test
    void withNoRecipeLineOnTheDocument_costStaysOnTheMovedProduct() {
        Map<Long, Cost> out = RecipeCostAttributor.attribute(
                List.of(new DocLine(INV, SODA, d("1"), false)),
                List.of(new DocMove(INV, SODA, d("1"), d("700"), 0),
                        new DocMove(INV, EGG, d("1"), d("400"), 0)),
                RECIPES);

        assertThat(out.get(SODA).value()).isEqualByComparingTo("700");
        assertThat(out.get(EGG).value()).isEqualByComparingTo("400");
    }
}
