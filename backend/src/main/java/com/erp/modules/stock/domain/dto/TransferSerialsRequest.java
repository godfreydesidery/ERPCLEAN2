package com.erp.modules.stock.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;

/**
 * The IMEI / serial numbers leaving on a transfer, per line (ADR-0078). Only lines of products
 * tracked by serial number need an entry; the whole body may be omitted when there are none.
 */
public record TransferSerialsRequest(@Valid List<LineSerials> lines) {

    public record LineSerials(@NotBlank String lineUid, List<String> serialNumbers) {
    }

    /** The numbers given for one line; empty when none were. */
    public List<String> forLine(String lineUid) {
        if (lines == null) {
            return List.of();
        }
        return lines.stream()
                .filter(l -> l != null && lineUid.equals(l.lineUid()) && l.serialNumbers() != null)
                .flatMap(l -> l.serialNumbers().stream())
                .toList();
    }
}
