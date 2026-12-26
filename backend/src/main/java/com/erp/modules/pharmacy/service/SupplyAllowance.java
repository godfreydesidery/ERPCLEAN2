package com.erp.modules.pharmacy.service;

import com.erp.modules.pharmacy.domain.entity.MedicineDispense;
import com.erp.modules.pharmacy.domain.entity.Prescription;
import com.erp.modules.pharmacy.domain.entity.PrescriptionLine;
import com.erp.modules.pharmacy.domain.enums.DispenseKind;
import com.erp.modules.pharmacy.domain.enums.PrescriptionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * What is left of one prescription line, worked out from its dispense rows (ADR-0087). Allowed =
 * one supply x (1 + repeats); with a repeat interval, one sale stays inside the current supply.
 *
 * @param availableNow what may be supplied today
 * @param nextFrom     when the next repeat may be given; set only while it is being waited for
 */
record SupplyAllowance(BigDecimal allowed, BigDecimal dispensed, BigDecimal remaining,
                       BigDecimal availableNow, LocalDate nextFrom) {

    static SupplyAllowance of(Prescription rx, PrescriptionLine line, List<MedicineDispense> rows,
                              LocalDate today, Function<Instant, LocalDate> dateOf) {
        BigDecimal fill = line.getQtyInBase();
        BigDecimal allowed = fill.multiply(BigDecimal.valueOf(1L + rx.getRepeatsAllowed()));
        Map<Long, BigDecimal> reversed = new HashMap<>();
        BigDecimal dispensed = BigDecimal.ZERO;
        for (MedicineDispense d : rows) {
            if (!line.getId().equals(d.getPrescriptionLineId())) {
                continue;
            }
            dispensed = dispensed.add(d.getQtyInBase());
            if (d.getEntryKind() == DispenseKind.REVERSAL) {
                reversed.merge(d.getReversesId(), d.getQtyInBase(), BigDecimal::add);
            }
        }
        BigDecimal remaining = allowed.subtract(dispensed).max(BigDecimal.ZERO);
        BigDecimal available = remaining;
        LocalDate next = null;
        if (rx.getRepeatIntervalDays() != null && rx.getRepeatsAllowed() > 0) {
            BigDecimal inFill = dispensed.remainder(fill);
            available = remaining.min(fill.subtract(inFill));
            if (dispensed.signum() > 0 && inFill.signum() == 0 && remaining.signum() > 0) {
                LocalDate last = rows.stream()
                        .filter(d -> line.getId().equals(d.getPrescriptionLineId())
                                && d.getEntryKind() == DispenseKind.DISPENSE
                                && d.getQtyInBase().add(reversed.getOrDefault(d.getId(),
                                        BigDecimal.ZERO)).signum() > 0)
                        .map(MedicineDispense::getDispensedAt)
                        .max(Instant::compareTo)
                        .map(dateOf)
                        .orElse(null);
                if (last != null && last.plusDays(rx.getRepeatIntervalDays()).isAfter(today)) {
                    next = last.plusDays(rx.getRepeatIntervalDays());
                    available = BigDecimal.ZERO;
                }
            }
        }
        if (rx.getStatus() != PrescriptionStatus.ACTIVE
                || (rx.getValidUntil() != null && rx.getValidUntil().isBefore(today))) {
            available = BigDecimal.ZERO;
        }
        return new SupplyAllowance(allowed, dispensed, remaining, available, next);
    }
}
