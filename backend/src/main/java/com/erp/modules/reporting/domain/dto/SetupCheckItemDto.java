package com.erp.modules.reporting.domain.dto;

import java.util.List;

/**
 * One line of the Set-up check (ADR-0094).
 *
 * @param code     which check; the screen holds the wording and the link
 * @param count    how many things it found
 * @param examples the first few of them, by name
 * @param note     good to know, not something to put right; never counted as an open item
 */
public record SetupCheckItemDto(String code, long count, List<String> examples, boolean note) {
}
