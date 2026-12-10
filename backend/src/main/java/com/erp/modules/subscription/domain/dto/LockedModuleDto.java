package com.erp.modules.subscription.domain.dto;

import java.util.List;

/**
 * A module the tenant's plan does not include (ADR-0075 D-3), so a client can say "not in your
 * plan" instead of "no permission". A permission code belongs to the module when it starts with one
 * of {@code prefixes} or equals one of {@code codes}, and is not one of {@code exceptions} - the same
 * rule the server applies ({@code PlanModule.of}).
 *
 * @param availableOn the lowest plan that includes it, or the add-on that unlocks it
 */
public record LockedModuleDto(String code, String name, String availableOn,
                              List<String> prefixes, List<String> codes,
                              List<String> exceptions) {
}
