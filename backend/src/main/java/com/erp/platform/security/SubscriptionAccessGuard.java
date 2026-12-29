package com.erp.platform.security;

import com.erp.modules.subscription.domain.enums.AddOn;
import com.erp.modules.subscription.domain.enums.SubscriptionStage;
import com.erp.modules.subscription.service.SubscriptionGate;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Applies the non-payment ladder and the OrbixHQ add-on to every API request (ADR-0069 D-6, D-9;
 * ADR-0075 D-7, D-8, D-9).
 *
 * <ul>
 *   <li><b>READ_ONLY</b> — every write is refused, the POS's selling included. Still allowed: sign-in
 *       and session calls, rendering a document for a reprint, the offline-sync upload (sales made
 *       after read-only began are deferred on the till, not lost - {@code PosOfflineSyncServiceImpl}),
 *       closing a POS shift with its cash count and X/Z reports (ruling C), and asking for an upgrade.
 *   <li><b>SUSPENDED</b> — staff are refused everything but the session calls (their sign-in is
 *       refused by {@code AuthServiceImpl}). The tenant's administrators ({@code COMPANY.MANAGE})
 *       may read and export, render documents, and ask for an upgrade (ruling B).
 *   <li><b>OrbixHQ</b> — a request carrying {@code X-Client-App: orbixhq} from a tenant without the
 *       add-on is refused. Apps before 1.4.2 do not send the header and are not gated (D-9).
 *   <li><b>Client identity</b> (ruling H) — web, POS and OrbixHQ send {@code X-Client-App} and
 *       {@code X-Client-Version}. A tenant request without them is logged (once an hour per tenant).
 *       With {@code erp.subscriptions.require-client-id=true} (off by default) such requests are
 *       refused, and so is an OrbixHQ older than {@code erp.subscriptions.orbixhq-min-version}.
 * </ul>
 *
 * <p>The platform operator ({@code is_root}, also inside an entered tenant), system principals and
 * tenants without a plan are never affected. An interceptor, like
 * {@link PlatformOrganisationWriteGuard}, so the refusal comes before the body is read and is the
 * same for every endpoint.
 */
@Component
public class SubscriptionAccessGuard implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionAccessGuard.class);

    static final String CLIENT_APP_HEADER = "X-Client-App";
    static final String CLIENT_VERSION_HEADER = "X-Client-Version";
    static final String ORBIXHQ_CLIENT = "orbixhq";

    static final String READ_ONLY_MESSAGE = "Your subscription is overdue, so the system is "
            + "read-only. Payment restores full access.";
    static final String SUSPENDED_MESSAGE = "Your subscription has lapsed and access is suspended. "
            + "Please contact your provider to restore it.";
    static final String ORBIXHQ_MESSAGE = "The OrbixHQ app is not part of your plan. Please "
            + "contact your provider to add it.";
    static final String UPDATE_APP_MESSAGE = "This app is out of date. Please install the latest "
            + "version to continue.";

    /** Session calls: always allowed, so a user can still sign out or see why they are blocked. */
    static final String AUTH_PREFIX = "/api/v1/auth";
    static final String RENDER_PREFIX = "/api/v1/documents/render";
    static final String UPGRADE_REQUESTS = "/api/v1/my-subscription/upgrade-requests";
    /** ADR-0089: a tenant that owes must still be able to say where its invoices go. */
    static final String BILLING_EMAIL = "/api/v1/my-subscription/billing-email";

    /** Writes still allowed while read-only. */
    static final List<String> READ_ONLY_ALLOWED_WRITES = List.of(
            AUTH_PREFIX,
            RENDER_PREFIX,
            "/api/v1/pos/offline-sync",
            UPGRADE_REQUESTS,
            BILLING_EMAIL);

    /** Ruling C: ending the shift - its cash count, close and X/Z reports - is not selling. */
    static final Pattern SHIFT_CLOSE = Pattern.compile(
            "/api/v1/pos/sessions/uid/[^/]+/(close|reconcile|x-read/authorised|z-read/authorised)");

    /** Ruling B: what a suspended tenant's administrators may still write. */
    static final List<String> SUSPENDED_ADMIN_WRITES = List.of(AUTH_PREFIX, RENDER_PREFIX,
            UPGRADE_REQUESTS, BILLING_EMAIL);

    static final String ADMIN_PERMISSION = "COMPANY.MANAGE";

    private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");
    private static final long LOG_EVERY_MS = 3_600_000L;

    /** Optional so web-layer test slices without the subscription module still start. */
    private final ObjectProvider<SubscriptionGate> gate;
    private final ObjectProvider<PermissionResolver> permissions;
    private final boolean requireClientId;
    private final int[] orbixHqMinVersion;
    private final Map<Long, Long> lastUnidentifiedLog = new ConcurrentHashMap<>();

    @Autowired
    public SubscriptionAccessGuard(ObjectProvider<SubscriptionGate> gate,
                                   ObjectProvider<PermissionResolver> permissions,
                                   @Value("${erp.subscriptions.require-client-id:false}")
                                   boolean requireClientId,
                                   @Value("${erp.subscriptions.orbixhq-min-version:1.4.2}")
                                   String orbixHqMinVersion) {
        this.gate = gate;
        this.permissions = permissions;
        this.requireClientId = requireClientId;
        this.orbixHqMinVersion = parseVersion(orbixHqMinVersion);
    }

    /** Tests: no admin lookup, client identity not required. */
    SubscriptionAccessGuard(ObjectProvider<SubscriptionGate> gate) {
        this(gate, null, false, "1.4.2");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) {
        RequestContext.Principal principal = RequestContext.get();
        SubscriptionGate g = gate.getIfAvailable();
        if (g == null || principal == null || principal.root() || principal.system()
                || principal.organisationId() == null) {
            return true;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        Long org = principal.organisationId();
        String clientApp = request.getHeader(CLIENT_APP_HEADER);

        checkClientIdentity(clientApp, request.getHeader(CLIENT_VERSION_HEADER), org, path);

        if (ORBIXHQ_CLIENT.equalsIgnoreCase(clientApp)
                && g.entitlementOf(org).map(e -> !e.has(AddOn.ORBIXHQ)).orElse(false)) {
            throw new ForbiddenException(ORBIXHQ_MESSAGE);
        }

        SubscriptionStage stage = g.stageOf(org);
        boolean read = READS.contains(request.getMethod());
        if (stage == SubscriptionStage.SUSPENDED && !matches(path, List.of(AUTH_PREFIX))) {
            boolean adminMayPass = (read || matches(path, SUSPENDED_ADMIN_WRITES))
                    && isTenantAdmin(principal);
            if (!adminMayPass) {
                throw new ForbiddenException(SUSPENDED_MESSAGE);
            }
        }
        if (stage == SubscriptionStage.READ_ONLY && !read
                && !matches(path, READ_ONLY_ALLOWED_WRITES)
                && !SHIFT_CLOSE.matcher(path).matches()) {
            throw new ConflictException(READ_ONLY_MESSAGE);
        }
        return true;
    }

    private boolean isTenantAdmin(RequestContext.Principal p) {
        PermissionResolver resolver = permissions == null ? null : permissions.getIfAvailable();
        if (resolver == null || p.userId() == null || p.companyId() == null) {
            return false;
        }
        return resolver.resolve(p.userId(), p.companyId(), p.branchId(),
                System.currentTimeMillis()).contains(ADMIN_PERMISSION);
    }

    private void checkClientIdentity(String clientApp, String clientVersion, Long org,
                                     String path) {
        if (clientApp == null || clientApp.isBlank()) {
            if (requireClientId) {
                throw new ForbiddenException(UPDATE_APP_MESSAGE);
            }
            long now = System.currentTimeMillis();
            Long last = lastUnidentifiedLog.get(org);
            if (last == null || now - last > LOG_EVERY_MS) {
                lastUnidentifiedLog.put(org, now);
                log.info("Unidentified client: a request without {} for organisation {} ({}).",
                        CLIENT_APP_HEADER, org, path);
            }
            return;
        }
        if (requireClientId && ORBIXHQ_CLIENT.equalsIgnoreCase(clientApp)
                && compare(parseVersion(clientVersion), orbixHqMinVersion) < 0) {
            throw new ForbiddenException(UPDATE_APP_MESSAGE);
        }
    }

    /** "1.6.0+14" -> {1, 6, 0}; anything unreadable is {0} (older than every release). */
    static int[] parseVersion(String v) {
        if (v == null || v.isBlank()) {
            return new int[] {0};
        }
        String core = v.trim().split("[+\\-\\s]", 2)[0];
        String[] parts = core.split("\\.");
        int[] out = new int[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) {
                out[i] = Integer.parseInt(parts[i]);
            }
        } catch (NumberFormatException bad) {
            return new int[] {0};
        }
        return out;
    }

    static int compare(int[] a, int[] b) {
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return 0;
    }

    static boolean matches(String path, List<String> prefixes) {
        for (String p : prefixes) {
            if (path.equals(p) || path.startsWith(p + "/")) {
                return true;
            }
        }
        return false;
    }
}
