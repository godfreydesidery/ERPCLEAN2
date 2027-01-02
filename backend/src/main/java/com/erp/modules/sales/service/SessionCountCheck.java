package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.SessionCountWarningDto;
import com.erp.modules.sales.domain.dto.SessionCountWarningDto.Code;
import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Spots a cash count that holds money which is not this shift's cash (ADR-0092): mobile money or
 * card takings added in, or the cash left from the shift before.
 *
 * <p><b>Blind counting.</b> A cashier who may not see the expected cash must not learn it here, so
 * with {@code variance} null every rule uses only what the cashier typed or already knows. Never
 * make a blind rule depend on whether the count is right.
 */
final class SessionCountCheck {

    /** Money that is counted at close but is never in the drawer. */
    private static final List<TenderType> OTHER_MONEY =
            List.of(TenderType.MOBILE_MONEY, TenderType.CARD, TenderType.CHEQUE);

    private SessionCountCheck() {}

    /**
     * @param variance     counted less expected; null for a caller who may not see it
     * @param openingFloat the float the shift was opened with
     * @param takings      what the shift took per payment type
     * @param counted      what was counted per payment type; null = the client does not count them
     * @param lastCount    what the shift before counted on this till; null when there is none
     */
    static List<SessionCountWarningDto> check(BigDecimal countedCash, BigDecimal variance,
                                              BigDecimal openingFloat,
                                              Map<TenderType, BigDecimal> takings,
                                              Map<TenderType, BigDecimal> counted,
                                              BigDecimal lastCount) {
        List<SessionCountWarningDto> warnings = new ArrayList<>();
        // A drawer that agrees needs no warning. Blind callers never get here with a zero.
        if (countedCash.signum() > 0 && (variance == null || variance.signum() != 0)) {
            addOtherMoney(warnings, countedCash, variance, takings, counted);
            addLastCount(warnings, countedCash, variance, openingFloat, lastCount);
        }
        if (counted != null) {
            List<TenderType> missing = OTHER_MONEY.stream()
                    .filter(t -> amount(takings, t).signum() > 0 && counted.get(t) == null).toList();
            if (!missing.isEmpty()) {
                warnings.add(new SessionCountWarningDto(Code.OTHER_MONEY_NOT_COUNTED, missing, null,
                        "This shift took " + names(missing) + ", but no total was entered for it."));
            }
        }
        return warnings;
    }

    private static void addOtherMoney(List<SessionCountWarningDto> warnings, BigDecimal countedCash,
                                      BigDecimal variance, Map<TenderType, BigDecimal> takings,
                                      Map<TenderType, BigDecimal> counted) {
        List<TenderType> taken = OTHER_MONEY.stream()
                .filter(t -> amount(takings, t).signum() > 0).toList();
        if (variance != null) {
            List<TenderType> matched = taken.stream()
                    .filter(t -> same(variance, amount(takings, t))).limit(1).toList();
            if (matched.isEmpty() && taken.size() > 1 && same(variance, taken.stream()
                    .map(t -> amount(takings, t)).reduce(BigDecimal.ZERO, BigDecimal::add))) {
                matched = taken;
            }
            if (!matched.isEmpty()) {
                warnings.add(new SessionCountWarningDto(Code.OTHER_MONEY_IN_CASH, matched, variance,
                        "The cash is over by exactly the " + names(matched) + " sales of this shift."
                                + " Count only the cash in the drawer."));
                return;
            }
        }
        if (counted == null) {
            return;
        }
        OTHER_MONEY.stream().filter(t -> same(countedCash, counted.get(t))).findFirst()
                .ifPresent(t -> warnings.add(new SessionCountWarningDto(Code.SAME_AS_OTHER_COUNT,
                        List.of(t), countedCash, "The cash and the " + names(List.of(t))
                                + " are the same amount. Count only the cash in the drawer.")));
    }

    private static void addLastCount(List<SessionCountWarningDto> warnings, BigDecimal countedCash,
                                     BigDecimal variance, BigDecimal openingFloat,
                                     BigDecimal lastCount) {
        if (lastCount == null || lastCount.signum() <= 0
                || openingFloat.compareTo(lastCount) >= 0) {
            return;
        }
        if (same(countedCash, lastCount) || same(variance, lastCount)) {
            warnings.add(new SessionCountWarningDto(Code.LAST_COUNT_IN_CASH, List.of(), lastCount,
                    "The shift before this one counted the same amount on this till. Cash left from"
                            + " that shift belongs in the opening float, not in this shift's sales."));
        }
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a != null && b != null && a.compareTo(b) == 0;
    }

    private static BigDecimal amount(Map<TenderType, BigDecimal> amounts, TenderType tender) {
        return amounts.getOrDefault(tender, BigDecimal.ZERO);
    }

    private static String names(List<TenderType> tenders) {
        return tenders.stream().map(t -> t.name().replace('_', ' ').toLowerCase(java.util.Locale.ROOT))
                .collect(Collectors.joining(" and "));
    }
}
