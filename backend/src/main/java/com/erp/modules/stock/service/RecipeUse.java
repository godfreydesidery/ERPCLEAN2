package com.erp.modules.stock.service;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which dish used an ingredient, and how many of the dish (ADR-0085 B-3), written in the note of the
 * sale's stock movements. A movement has no column for it, and without it a return could only work
 * its quantities out again from today's recipe, which may have changed since the sale.
 *
 * <p>Read by {@code PosSaleReturnStockHandler} (a return puts back the same share of what the sale
 * took) and, in SQL, by the profitability report (whose cost it is). Both read the part in square
 * brackets, {@code [#dish.line]}: keep {@link #SQL_DISH_ID} in step with {@link #note}.
 *
 * @param dishId product id of what was sold
 * @param line   the document line, from 1: two lines of one dish are two uses
 * @param sold   how many base units of the dish the line sold
 */
public record RecipeUse(long dishId, int line, BigDecimal sold) {

    /** The dish's product id out of a note, as SQL. The note column must be named {@code sm.note}. */
    public static final String SQL_DISH_ID =
            "CAST(substring(sm.note from '\\[#([0-9]+)\\.[0-9]+\\]$') AS BIGINT)";

    private static final String USED = "Used in ";
    private static final String ITSELF = "Made in batches: ";
    private static final int NAME_MAX = 200;
    private static final Pattern NOTE = Pattern.compile(
            "^(?:Used in|Made in batches:) ([0-9]+(?:\\.[0-9]+)?) x .*\\[#([0-9]+)\\.([0-9]+)]$",
            Pattern.DOTALL);

    /** The note for an ingredient the dish used. */
    public String note(String dishName) {
        return text(USED, dishName);
    }

    /** The note for a dish made in batches, which leaves stock as itself. */
    public String itselfNote(String dishName) {
        return text(ITSELF, dishName);
    }

    private String text(String lead, String dishName) {
        String name = dishName == null ? "" : dishName.trim();
        if (name.length() > NAME_MAX) {
            name = name.substring(0, NAME_MAX);
        }
        return lead + sold.stripTrailingZeros().toPlainString() + " x " + name
                + " [#" + dishId + "." + line + "]";
    }

    /** Empty for a movement that names no dish: an ordinary item, or a sale from before the feature. */
    public static Optional<RecipeUse> parse(String note) {
        if (note == null) {
            return Optional.empty();
        }
        Matcher m = NOTE.matcher(note);
        if (!m.matches()) {
            return Optional.empty();
        }
        return Optional.of(new RecipeUse(Long.parseLong(m.group(2)), Integer.parseInt(m.group(3)),
                new BigDecimal(m.group(1))));
    }
}
