package com.erp.modules.reporting.service;

import com.erp.modules.reporting.domain.dto.SetupCheckItemDto;
import com.erp.modules.reporting.domain.dto.TenantHealthDto;
import com.erp.modules.subscription.domain.enums.CapResource;
import com.erp.modules.subscription.service.SubscriptionGate;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.PermissionChecks;
import com.erp.platform.security.PlatformOrganisationRegistry;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SetupCheckServiceImpl implements SetupCheckService {

    static final String PLAN_LIMIT = "PLAN_LIMIT";
    private static final int EXAMPLES = 5;
    private static final Duration SETTLING_IN = Duration.ofDays(14);

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionChecks permissions;
    private final ScopeGuard scopeGuard;
    private final SubscriptionGate subscriptions;
    private final PlatformOrganisationRegistry platform;

    public SetupCheckServiceImpl(NamedParameterJdbcTemplate jdbc, PermissionChecks permissions,
                                 ScopeGuard scopeGuard, SubscriptionGate subscriptions,
                                 PlatformOrganisationRegistry platform) {
        this.jdbc          = jdbc;
        this.permissions   = permissions;
        this.scopeGuard    = scopeGuard;
        this.subscriptions = subscriptions;
        this.platform      = platform;
    }

    @Override
    public List<SetupCheckItemDto> check(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        List<SetupCheckItemDto> items = new ArrayList<>();
        for (SetupCheck check : SetupCheck.values()) {
            if (check.permissions().stream().allMatch(permissions::has)) {
                run(check, companyId).ifPresent(items::add);
            }
        }
        if (permissions.has("COMPANY.MANAGE")) {
            planLimits(companyId).ifPresent(items::add);
        }
        return items;
    }

    private Optional<SetupCheckItemDto> run(SetupCheck check, Long companyId) {
        List<String> found = jdbc.queryForList(check.sql(), Map.of("company", companyId), String.class);
        return item(check.name(), found, false);
    }

    private static Optional<SetupCheckItemDto> item(String code, List<String> found, boolean note) {
        return found.isEmpty() ? Optional.empty()
                : Optional.of(new SetupCheckItemDto(code, found.size(),
                        List.copyOf(found.subList(0, Math.min(EXAMPLES, found.size()))), note));
    }

    /** At nine tenths of a limit or more. A limit of one is left out: one shop on it is normal. */
    private Optional<SetupCheckItemDto> planLimits(Long companyId) {
        Long organisationId = jdbc.queryForObject(
                "SELECT organisation_id FROM companies WHERE id = :company",
                Map.of("company", companyId), Long.class);
        List<String> close = new ArrayList<>();
        subscriptions.entitlementOf(organisationId).ifPresent(plan -> {
            for (CapResource resource : CapResource.values()) {
                Integer cap = plan.cap(resource);
                if (cap == null || cap <= 1) {
                    continue;
                }
                long used = subscriptions.inUse(organisationId, resource);
                if (used * 10 >= cap * 9L) {
                    close.add(used + " of " + cap + " " + resource.noun());
                }
            }
        });
        return item(PLAN_LIMIT, close, true);
    }

    // ------------------------------------------------------------------ the platform operator

    private record Tenant(Long id, String uid, String name, Instant createdAt, Instant lastSaleAt,
                          Instant lastSignInAt, List<String> sameAs) {
    }

    @Override
    public List<TenantHealthDto> tenants() {
        // The same rule, and the same answer, as the tenant list itself.
        RequestContext.Principal caller = RequestContext.get();
        if (caller == null || !caller.root()) {
            throw new NotFoundException("Organisation not found.");
        }
        List<Tenant> tenants = jdbc.query("""
                SELECT o.id, o.uid, o.name, o.created_at,
                       (SELECT MAX(i.finalised_at) FROM sales_invoices i
                        JOIN companies c ON c.id = i.company_id
                        WHERE c.organisation_id = o.id AND i.status = 'FINALISED') AS last_sale,
                       (SELECT MAX(u.last_login_at) FROM app_users u
                        WHERE u.organisation_id = o.id AND NOT u.is_root) AS last_sign_in,
                       (SELECT STRING_AGG(REGEXP_REPLACE(c.tax_id, '[^0-9]', '', 'g'), ',')
                        FROM companies c WHERE c.organisation_id = o.id) AS tins
                FROM organisations o ORDER BY o.name
                """, (rs, n) -> new Tenant(rs.getLong("id"), rs.getString("uid"), rs.getString("name"),
                        instant(rs, "created_at"), instant(rs, "last_sale"),
                        instant(rs, "last_sign_in"), identities(rs.getString("name"), rs.getString("tins"))))
                .stream().filter(t -> !platform.isPlatform(t.id())).toList();
        Instant settled = Instant.now().minus(SETTLING_IN);
        return tenants.stream().map(t -> new TenantHealthDto(t.uid(), openItems(t.id()),
                t.lastSaleAt(), t.lastSignInAt(),
                t.lastSaleAt() == null && t.createdAt().isBefore(settled)
                        && (t.lastSignInAt() == null || t.lastSignInAt().isBefore(settled)),
                tenants.stream()
                        .filter(o -> !o.id().equals(t.id()) && o.sameAs().stream().anyMatch(t.sameAs()::contains))
                        .map(Tenant::name).toList())).toList();
    }

    /** Counts what the tenant's own page can show: nothing about a module outside its plan. */
    private int openItems(Long organisationId) {
        List<SetupCheck> inPlan = Arrays.stream(SetupCheck.values()).filter(c -> c.permissions().stream()
                .allMatch(code -> subscriptions.permits(organisationId, code))).toList();
        int open = 0;
        for (Long companyId : jdbc.queryForList("SELECT id FROM companies WHERE organisation_id = :org"
                + " AND status = 'ACTIVE'", Map.of("org", organisationId), Long.class)) {
            for (SetupCheck check : inPlan) {
                open += run(check, companyId).isPresent() ? 1 : 0;
            }
        }
        return open;
    }

    /** What makes two tenants look like one: the name without "Ltd" and the like, and each TIN. */
    static List<String> identities(String name, String tins) {
        List<String> ids = new ArrayList<>();
        String plain = name.toLowerCase(Locale.ROOT)
                .replaceAll("\\b(ltd|limited|company|co)\\b", "").replaceAll("[^\\p{L}\\p{N}]", "");
        if (!plain.isEmpty()) {
            ids.add(plain);
        }
        for (String tin : tins == null ? new String[0] : tins.split(",")) {
            // Nine digits is a real TIN; zeros are typed to get past the box.
            if (tin.length() >= 9 && !tin.matches("0+")) {
                ids.add("tin:" + tin);
            }
        }
        return ids;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp at = rs.getTimestamp(column);
        return at == null ? null : at.toInstant();
    }
}
