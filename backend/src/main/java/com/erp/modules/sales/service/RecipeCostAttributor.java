package com.erp.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Attributes the cost on a document's stock movements back to the products the customer bought
 * (G-08 / RST-G03).
 *
 * <p><b>Why this exists.</b> A dish or kit sold with a recipe ({@code product_components}, or a
 * non-stockable phantom with an ACTIVE BOM — ADR-0058) is exploded at sale: the stock ledger carries
 * one SALE_ISSUE per <em>ingredient</em>, and nothing for the dish itself. A movement row does not
 * name the line or the dish it was exploded from (no such column exists), only the document. Grouping
 * cost by the movement's own product therefore left every dish at cost 0 and 100% margin, while the
 * ingredients' cost either inflated the ingredient's own row (if it was also sold) or vanished.
 *
 * <p><b>The rule — exact, or unknown, never 0.</b> Per document:
 * <ol>
 *   <li>A movement for a product sold on the document as itself is that product's cost, up to the
 *       quantity sold. Anything moved beyond that quantity was exploded from a recipe line.</li>
 *   <li>The exploded part goes to the recipe line that could have produced it: the only recipe line
 *       on the document, or the only one whose recipe lists the ingredient.</li>
 *   <li>When several recipe lines list the ingredient, its cost is split by the quantity each recipe
 *       calls for — but only when those quantities add up to what actually moved, which proves the
 *       recipe is the one used at sale. Otherwise every candidate's cost is unknown.</li>
 *   <li>An ingredient no recipe line on the document lists (the recipe changed since) makes every
 *       recipe line's cost on that document unknown.</li>
 *   <li>A document with no recipe line keeps such cost on the moved product itself, so it is never
 *       silently dropped — it shows as that product's cost even when the product sold nothing.</li>
 * </ol>
 * An unknown cost is reported by bumping {@code unvalued}, the same path an uncosted SALE_ISSUE
 * already takes. A value moved at no cost ({@code unvalued > 0}) carries its unknown-ness into
 * whichever product receives it.
 *
 * <p>Since ADR-0085 a sale's movements name the dish that used them ({@code RecipeUse}). Such a
 * movement's cost goes to that dish and the rules above are not needed; they stay for older sales.
 *
 * <p>Pure and static so the rule is tested without a database.
 */
final class RecipeCostAttributor {

    /** Quantities are NUMERIC(19,6); allow for rounding in the explosion arithmetic. */
    private static final BigDecimal QTY_TOLERANCE = new BigDecimal("0.0001");
    private static final int VALUE_SCALE = 4;

    private RecipeCostAttributor() {}

    /** One product's quantity on a document, and whether that line was exploded into a recipe. */
    record DocLine(long docId, long productId, BigDecimal qty, boolean composed) {}

    /**
     * The movements of one product on one document, magnitudes.
     *
     * @param dishId the dish the movements name, or null when they name none
     */
    record DocMove(long docId, long productId, BigDecimal qty, BigDecimal value, long unvalued,
                   Long dishId) {
        DocMove(long docId, long productId, BigDecimal qty, BigDecimal value, long unvalued) {
            this(docId, productId, qty, value, unvalued, null);
        }
    }

    /** Attributed cost: value plus a count of reasons it cannot be known. */
    record Cost(BigDecimal value, long unvalued) {
        Cost plus(BigDecimal v, long u) {
            return new Cost(value.add(v), unvalued + u);
        }
    }

    /**
     * @param recipes composed product id → (component product id → quantity per one unit of the
     *                composed product, or {@code null} when that quantity cannot be checked)
     * @return product id → attributed cost (magnitudes; the caller applies the sign)
     */
    static Map<Long, Cost> attribute(List<DocLine> lines, List<DocMove> moves,
                                     Map<Long, Map<Long, BigDecimal>> recipes) {
        Map<Long, List<DocLine>> linesByDoc = new HashMap<>();
        for (DocLine l : lines) {
            linesByDoc.computeIfAbsent(l.docId(), k -> new ArrayList<>()).add(l);
        }
        Map<Long, List<DocMove>> movesByDoc = new LinkedHashMap<>();
        for (DocMove m : moves) {
            movesByDoc.computeIfAbsent(m.docId(), k -> new ArrayList<>()).add(m);
        }

        Map<Long, Cost> out = new HashMap<>();
        Set<Long> docs = new LinkedHashSet<>(linesByDoc.keySet());
        docs.addAll(movesByDoc.keySet());
        for (Long doc : docs) {
            attributeDoc(linesByDoc.getOrDefault(doc, List.of()),
                    movesByDoc.getOrDefault(doc, List.of()), recipes, out);
        }
        return out;
    }

    private static void attributeDoc(List<DocLine> lines, List<DocMove> moves,
                                     Map<Long, Map<Long, BigDecimal>> recipes,
                                     Map<Long, Cost> out) {
        Map<Long, BigDecimal> soldAsItself = new HashMap<>();
        Map<Long, BigDecimal> composed = new LinkedHashMap<>();
        for (DocLine l : lines) {
            Map<Long, BigDecimal> target = l.composed() ? composed : soldAsItself;
            target.merge(l.productId(), nz(l.qty()), BigDecimal::add);
        }

        for (DocMove m : moves) {
            BigDecimal moved = nz(m.qty());
            BigDecimal value = nz(m.value());
            if (m.dishId() != null && (composed.containsKey(m.dishId())
                    || soldAsItself.containsKey(m.dishId()))) {
                add(out, m.dishId(), value, m.unvalued());
                continue;
            }
            BigDecimal direct = soldAsItself.get(m.productId());

            if (direct != null && (composed.isEmpty()
                    || direct.compareTo(moved.subtract(QTY_TOLERANCE)) >= 0)) {
                add(out, m.productId(), value, m.unvalued());
                continue;
            }

            BigDecimal ingredientValue = value;
            BigDecimal ingredientQty = moved;
            if (direct != null && direct.signum() > 0 && moved.signum() > 0) {
                BigDecimal directValue = value.multiply(direct)
                        .divide(moved, VALUE_SCALE, RoundingMode.HALF_UP);
                add(out, m.productId(), directValue, m.unvalued());
                ingredientValue = value.subtract(directValue);
                ingredientQty = moved.subtract(direct);
            }

            if (composed.isEmpty()) {
                // No recipe line on the document to give it to: keep it on the moved product.
                add(out, m.productId(), ingredientValue, m.unvalued());
                continue;
            }
            if (composed.size() == 1) {
                add(out, composed.keySet().iterator().next(), ingredientValue, m.unvalued());
                continue;
            }

            List<Long> candidates = new ArrayList<>();
            for (Long dish : composed.keySet()) {
                Map<Long, BigDecimal> recipe = recipes.get(dish);
                if (recipe != null && recipe.containsKey(m.productId())) {
                    candidates.add(dish);
                }
            }
            if (candidates.size() == 1) {
                add(out, candidates.get(0), ingredientValue, m.unvalued());
            } else if (candidates.isEmpty()) {
                // The recipe changed since the sale: which dish used it cannot be told.
                for (Long dish : composed.keySet()) {
                    add(out, dish, BigDecimal.ZERO, 1);
                }
            } else {
                split(out, candidates, composed, recipes, m, ingredientQty, ingredientValue);
            }
        }
    }

    /** Several recipe lines list the ingredient: split by recipe quantity if it reconciles. */
    private static void split(Map<Long, Cost> out, List<Long> candidates,
                              Map<Long, BigDecimal> composedQty,
                              Map<Long, Map<Long, BigDecimal>> recipes, DocMove m,
                              BigDecimal ingredientQty, BigDecimal ingredientValue) {
        List<BigDecimal> expected = new ArrayList<>(candidates.size());
        BigDecimal total = BigDecimal.ZERO;
        for (Long dish : candidates) {
            BigDecimal perUnit = recipes.get(dish).get(m.productId());
            if (perUnit == null) {
                expected = null;
                break;
            }
            BigDecimal e = composedQty.get(dish).multiply(perUnit);
            expected.add(e);
            total = total.add(e);
        }
        boolean reconciles = expected != null && total.signum() > 0
                && total.subtract(ingredientQty).abs().compareTo(QTY_TOLERANCE) <= 0;
        if (!reconciles) {
            for (Long dish : candidates) {
                add(out, dish, BigDecimal.ZERO, 1);
            }
            return;
        }
        BigDecimal given = BigDecimal.ZERO;
        for (int i = 0; i < candidates.size(); i++) {
            BigDecimal share = i == candidates.size() - 1
                    ? ingredientValue.subtract(given)
                    : ingredientValue.multiply(expected.get(i))
                            .divide(total, VALUE_SCALE, RoundingMode.HALF_UP);
            given = given.add(share);
            add(out, candidates.get(i), share, m.unvalued());
        }
    }

    private static void add(Map<Long, Cost> out, Long productId, BigDecimal value, long unvalued) {
        out.merge(productId, new Cost(value, unvalued), (a, b) -> a.plus(b.value(), b.unvalued()));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}
