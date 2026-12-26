package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.OfferLineDto;
import com.erp.modules.products.domain.dto.OfferResultDto;
import com.erp.modules.products.domain.dto.OfferRuleDto;
import com.erp.modules.products.domain.enums.PromotionEffect;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Picks the offer for each basket line (ADR-0086). Pure: no database, no clock.
 *
 * <p>One offer per line, the cheapest for the customer: each line first takes the better of its
 * quantity price and its best single-item offer; a multi-buy then replaces those only where it
 * saves strictly more over all the lines it matches.
 */
public final class OfferCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** Ties: higher priority, then lowest uid. */
    private static final Comparator<OfferRuleDto> PREFERENCE =
            Comparator.<OfferRuleDto>comparingInt(rule -> -rule.priority())
                    .thenComparing(OfferRuleDto::uid);

    private OfferCalculator() {
    }

    private static final class Choice {
        private final OfferLineDto line;
        private OfferRuleDto offer;
        private BigDecimal saving = BigDecimal.ZERO;
        private boolean quantityPrice;
        private boolean claimed;

        private Choice(OfferLineDto line) {
            this.line = line;
        }
    }

    /**
     * @param scale decimals of the document currency; savings round half-up to it
     * @return one result per line, in the order given
     */
    public static List<OfferResultDto> price(List<OfferLineDto> lines, List<OfferRuleDto> offers,
                                             int scale) {
        List<Choice> choices = lines.stream().map(Choice::new).toList();
        List<OfferRuleDto> ranked = offers.stream().sorted(PREFERENCE).toList();
        choices.forEach(choice -> bestSingle(choice, choices, ranked, scale));
        applyMultiBuys(choices, ranked.stream().filter(OfferRuleDto::multiBuy).toList(), scale);
        return choices.stream()
                .map(c -> new OfferResultDto(c.line.index(), c.quantityPrice, c.offer,
                        c.offer == null ? BigDecimal.ZERO : c.saving))
                .toList();
    }

    private static void bestSingle(Choice choice, List<Choice> all, List<OfferRuleDto> ranked,
                                   int scale) {
        for (OfferRuleDto offer : ranked) {
            if (offer.multiBuy() || !covers(offer, choice.line) || !reaches(offer, all)) {
                continue;
            }
            BigDecimal saving = singleSaving(offer, choice.line, scale);
            if (saving.compareTo(choice.saving) > 0) {
                choice.offer = offer;
                choice.saving = saving;
            }
        }
        BigDecimal tier = choice.line.tierUnitPrice();
        if (tier != null) {
            BigDecimal saving = choice.line.unitPrice().subtract(tier).multiply(choice.line.quantity());
            // On a tie the offer is kept: it is the thing the shop advertised.
            if (saving.compareTo(choice.saving) > 0) {
                choice.offer = null;
                choice.saving = saving;
                choice.quantityPrice = true;
            }
        }
    }

    private static boolean covers(OfferRuleDto offer, OfferLineDto line) {
        if (!offer.allProducts() && !offer.productIds().contains(line.productId())) {
            return false;
        }
        boolean unitMatches = offer.anyUnit()
                || (offer.unitId() == null ? line.baseUnit() : offer.unitId().equals(line.unitId()));
        return unitMatches && offer.openAt(line.orderedAt());
    }

    /** "Spend X": measured on the list value of the goods the offer covers. */
    private static boolean reaches(OfferRuleDto offer, List<Choice> all) {
        if (offer.minThreshold() == null) {
            return true;
        }
        BigDecimal spent = all.stream()
                .map(c -> c.line)
                .filter(line -> covers(offer, line))
                .map(OfferCalculator::value)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return spent.compareTo(offer.minThreshold()) >= 0;
    }

    private static BigDecimal value(OfferLineDto line) {
        return line.unitPrice().multiply(line.quantity());
    }

    private static BigDecimal singleSaving(OfferRuleDto offer, OfferLineDto line, int scale) {
        BigDecimal value = value(line);
        BigDecimal saving = switch (offer.effect()) {
            case PERCENT_DISCOUNT -> value.multiply(offer.effectValue()).divide(HUNDRED);
            case AMOUNT_DISCOUNT -> offer.effectValue().multiply(line.quantity());
            case OVERRIDE_PRICE -> line.unitPrice().subtract(offer.effectValue())
                    .multiply(line.quantity());
            case BUY_X_GET_Y, N_FOR_PRICE -> BigDecimal.ZERO;
        };
        return saving.max(BigDecimal.ZERO).setScale(scale, RoundingMode.HALF_UP).min(value);
    }

    private static void applyMultiBuys(List<Choice> choices, List<OfferRuleDto> multiBuys, int scale) {
        List<OfferRuleDto> left = new ArrayList<>(multiBuys);
        while (!left.isEmpty()) {
            OfferRuleDto winner = null;
            Map<Choice, BigDecimal> winnerShares = null;
            BigDecimal winnerGain = BigDecimal.ZERO;
            for (OfferRuleDto offer : left) {
                List<Choice> group = choices.stream()
                        .filter(c -> !c.claimed && !c.line.weighed() && covers(offer, c.line))
                        .toList();
                BigDecimal saving = multiSaving(offer, group).setScale(scale, RoundingMode.HALF_UP);
                BigDecimal current = group.stream().map(c -> c.saving)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal gain = saving.subtract(current);
                if (gain.compareTo(winnerGain) > 0) {
                    winner = offer;
                    winnerGain = gain;
                    winnerShares = spread(saving, group, scale);
                }
            }
            if (winner == null) {
                return;
            }
            OfferRuleDto applied = winner;
            winnerShares.forEach((choice, share) -> {
                choice.claimed = true;
                choice.quantityPrice = false;
                choice.saving = share;
                choice.offer = share.signum() > 0 ? applied : null;
            });
            left.remove(applied);
        }
    }

    /** Whole units only, at list price. */
    private static BigDecimal multiSaving(OfferRuleDto offer, List<Choice> group) {
        List<BigDecimal> units = new ArrayList<>();
        for (Choice choice : group) {
            int count = choice.line.quantity().setScale(0, RoundingMode.DOWN).intValue();
            for (int i = 0; i < count; i++) {
                units.add(choice.line.unitPrice());
            }
        }
        int buy = offer.buyQty().intValue();
        if (offer.effect() == PromotionEffect.BUY_X_GET_Y) {
            int get = offer.getQty().intValue();
            units.sort(Comparator.naturalOrder());
            int discounted = units.size() / (buy + get) * get;
            return units.subList(0, discounted).stream()
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .multiply(offer.effectValue())
                    .divide(HUNDRED);
        }
        units.sort(Comparator.reverseOrder());
        BigDecimal saving = BigDecimal.ZERO;
        for (int from = 0; from + buy <= units.size(); from += buy) {
            BigDecimal set = units.subList(from, from + buy).stream()
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .subtract(offer.effectValue());
            if (set.signum() <= 0) {
                break;
            }
            saving = saving.add(set);
        }
        return saving;
    }

    /** By value over every line of the group; the last line with value takes the remainder. */
    private static Map<Choice, BigDecimal> spread(BigDecimal saving, List<Choice> group, int scale) {
        List<Choice> valued = group.stream().filter(c -> value(c.line).signum() > 0).toList();
        BigDecimal total = valued.stream().map(c -> value(c.line))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<Choice, BigDecimal> shares = new HashMap<>();
        group.forEach(c -> shares.put(c, BigDecimal.ZERO));
        BigDecimal remaining = saving;
        for (int i = 0; i < valued.size(); i++) {
            Choice choice = valued.get(i);
            BigDecimal share = i == valued.size() - 1
                    ? remaining
                    : saving.multiply(value(choice.line)).divide(total, scale, RoundingMode.HALF_UP);
            share = share.min(remaining).min(value(choice.line));
            shares.put(choice, share);
            remaining = remaining.subtract(share);
        }
        return shares;
    }
}
