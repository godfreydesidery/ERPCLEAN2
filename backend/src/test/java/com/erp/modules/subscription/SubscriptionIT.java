package com.erp.modules.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.notifications.events.SubscriptionOperatorSummaryHandler;
import com.erp.modules.notifications.service.PlatformMailer;
import com.erp.modules.subscription.domain.enums.CapResource;
import com.erp.modules.subscription.service.SubscriptionBillingService;
import com.erp.modules.subscription.service.SubscriptionGate;
import com.erp.platform.bootstrap.TenantProvisioningService;
import com.erp.platform.common.api.ConflictException;
import com.erp.support.IamTestData;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.security.PlatformOrganisationRegistry;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.jwt.JwtService;
import com.erp.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * ADR-0069 end to end against Postgres: V115 applies and maps, the operator assigns a plan, the
 * tenant's permissions, caps and ladder follow it, and a payment restores access.
 */
@AutoConfigureMockMvc
@DisplayName("Tenant subscription plans (ADR-0069)")
class SubscriptionIT extends PostgresIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Africa/Dar_es_Salaam"));

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private IamTestData testData;
    @Autowired private TenantProvisioningService provisioning;
    @Autowired private JwtService jwtService;
    @Autowired private AppUserRepository users;
    @Autowired private OrganisationRepository organisations;
    @Autowired private BranchRepository branches;
    @Autowired private CompanyRepository companies;
    @Autowired private SubscriptionBillingService billing;
    @Autowired private SubscriptionGate gate;
    @Autowired private PlatformOrganisationRegistry platformRegistry;
    @Autowired private DomainEventRepository events;

    private record T(Long orgId, String orgUid, Long companyId, String companyUid,
                     String branchUid, String token) {
    }

    private T operator;   // root, in its own organisation
    private T tenant;     // a customer; its admin holds ORG_ADMIN, not root

    @BeforeEach
    void setUp() {
        testData.clearAll();
        RequestContext.clear();
        operator = provision("O", true);
        tenant = provision("C", false);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
        testData.clearAll();
        platformRegistry.reload();   // cached for the whole context: forget this test's platform
    }

    @Test
    @DisplayName("without a plan a tenant is unrestricted: no summary, every granted code")
    void noPlanIsUnrestricted() throws Exception {
        JsonNode me = data(call(MockMvcRequestBuilders.get("/api/v1/auth/me"), tenant.token()));
        assertThat(me.path("subscription").isNull()).isTrue();
        assertThat(codes(me)).contains("GL.VIEW", "POS.SALE.CREATE");

        JsonNode sub = data(call(MockMvcRequestBuilders.get(subscriptionUrl()), operator.token()));
        assertThat(sub.path("assigned").asBoolean()).isFalse();
        assertThat(sub.path("stage").asText()).isEqualTo("UNRESTRICTED");
    }

    @Test
    @DisplayName("on Basic the tenant loses the ledger, keeps the POS, and sees its plan")
    void basicFiltersPermissions() throws Exception {
        assign(terms("BASIC", null, null));

        JsonNode me = data(call(MockMvcRequestBuilders.get("/api/v1/auth/me"), tenant.token()));
        assertThat(codes(me)).contains("POS.SALE.CREATE", "PURCHASE.RECEIVE.DIRECT")
                .doesNotContain("GL.VIEW", "AR.VIEW", "RESTAURANT.ORDER.MANAGE", "HR.PAYROLL.RUN");
        assertThat(me.path("subscription").path("planCode").asText()).isEqualTo("BASIC");
        assertThat(me.path("subscription").path("stage").asText()).isEqualTo("ACTIVE");

        MvcResult accounts = call(MockMvcRequestBuilders.get("/api/v1/gl/periods/fiscal-years/uid/01ARZ3NDEKTSV4RRFFQ69G5FAV"), tenant.token());
        assertThat(accounts.getResponse().getStatus()).as("a Premium screen").isEqualTo(403);
    }

    @Test
    @DisplayName("on Basic the tenant's admin can still grant the shipped bundles to staff")
    void basicAdminCanGrantBundles() throws Exception {
        // Cashier and Waiter both carry a restaurant code, which Basic locks. The grant is measured
        // by what the admin was granted, so the plan must not make the bundles ungrantable.
        assign(terms("BASIC", null, null));
        String userUid = data(call(MockMvcRequestBuilders.post("/api/v1/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", "till1",
                        "displayName", "Till One", "password", "TillPass12345"))),
                tenant.token())).path("uid").asText();
        assertThat(userUid).isNotBlank();

        for (String role : List.of("CASHIER", "WAITER")) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM role_permission rp"
                    + " JOIN roles r ON r.id = rp.role_id JOIN permissions p ON p.id = rp.permission_id"
                    + " WHERE r.code = ? AND p.code LIKE 'RESTAURANT.%'", Long.class, role))
                    .as(role + " carries a code Basic locks").isPositive();
            String roleUid = jdbc.queryForObject(
                    "SELECT uid FROM roles WHERE code = ? AND organisation_id IS NULL", String.class, role);
            MvcResult grant = call(MockMvcRequestBuilders.post("/api/v1/user-roles")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("userUid", userUid, "roleUid", roleUid,
                            "companyUid", tenant.companyUid()))), tenant.token());
            assertThat(grant.getResponse().getStatus()).as(role + ": " + body(grant)).isIn(200, 201);
        }
    }

    @Test
    @DisplayName("Basic allows one branch: the second is refused with the plan's name")
    void branchCapIsEnforced() throws Exception {
        assign(terms("BASIC", null, null));
        MvcResult second = call(MockMvcRequestBuilders.post("/api/v1/branches")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("companyUid", tenant.companyUid(),
                        "code", "B2", "name", "Second shop", "makeDefault", false))),
                tenant.token());
        assertThat(second.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(second)).contains("Basic plan allows 1 branch");

        // The operator raises the cap for this tenant only; the same request then succeeds.
        Map<String, Object> raised = terms("BASIC", null, null);
        raised.put("maxBranchesOverride", 2);
        assign(raised);
        MvcResult retried = call(MockMvcRequestBuilders.post("/api/v1/branches")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("companyUid", tenant.companyUid(),
                        "code", "B2", "name", "Second shop", "makeDefault", false))),
                tenant.token());
        assertThat(retried.getResponse().getStatus()).as(body(retried)).isIn(200, 201);

        JsonNode sub = data(call(MockMvcRequestBuilders.get(subscriptionUrl()), operator.token()));
        JsonNode branchCap = null;
        for (JsonNode c : sub.path("caps")) {
            if ("BRANCHES".equals(c.path("resource").asText())) {
                branchCap = c;
            }
        }
        assertThat(branchCap).isNotNull();
        assertThat(branchCap.path("planLimit").asInt()).isEqualTo(1);
        assertThat(branchCap.path("effectiveLimit").asInt()).isEqualTo(2);
        assertThat(branchCap.path("inUse").asLong()).isEqualTo(2);
    }

    @Test
    @DisplayName("overdue past grace: reads work, writes are refused; a payment restores access")
    void readOnlyThenPaymentRestores() throws Exception {
        assign(terms("ENTERPRISE", null, TODAY.minusDays(10)));   // 7 grace, then read-only

        JsonNode me = data(call(MockMvcRequestBuilders.get("/api/v1/auth/me"), tenant.token()));
        assertThat(me.path("subscription").path("stage").asText()).isEqualTo("READ_ONLY");

        MvcResult read = call(MockMvcRequestBuilders.get("/api/v1/customers")
                .param("companyId", String.valueOf(tenant.companyId())), tenant.token());
        assertThat(read.getResponse().getStatus()).isEqualTo(200);

        MvcResult write = createCustomer("Blocked Ltd");
        assertThat(write.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(write)).contains("read-only");

        MvcResult paid = call(MockMvcRequestBuilders.post(subscriptionUrl() + "/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("amount", 150000, "currencyCode", "TZS",
                        "paidOn", TODAY.toString(), "paidUntil", TODAY.plusMonths(1).toString(),
                        "reference", "MPESA-123"))), operator.token());
        assertThat(paid.getResponse().getStatus()).as(body(paid)).isEqualTo(200);
        assertThat(data(paid).path("stage").asText()).isEqualTo("ACTIVE");
        assertThat(data(paid).path("payments").get(0).path("reference").asText())
                .isEqualTo("MPESA-123");

        assertThat(createCustomer("Paid Up Ltd").getResponse().getStatus()).isIn(200, 201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = ?",
                Long.class, "ORG.SUBSCRIPTION.PAYMENT")).isEqualTo(1L);
    }

    @Test
    @DisplayName("suspended: staff are out; the tenant's administrators may sign in and read (D-7)")
    void suspendedLetsAdministratorsRead() throws Exception {
        assign(terms("BASIC", null, TODAY.minusDays(30)));
        // The provisioned admin holds ORG_ADMIN (COMPANY.MANAGE): reads pass, writes do not.
        MvcResult read = call(MockMvcRequestBuilders.get("/api/v1/customers")
                .param("companyId", String.valueOf(tenant.companyId())), tenant.token());
        assertThat(read.getResponse().getStatus()).as(body(read)).isEqualTo(200);
        MvcResult write = createCustomer("Blocked Ltd");
        assertThat(write.getResponse().getStatus()).isEqualTo(403);
        assertThat(body(write)).contains("suspended");

        JsonNode mine = data(call(MockMvcRequestBuilders.get("/api/v1/my-subscription"),
                tenant.token()));
        assertThat(mine.path("stage").asText()).isEqualTo("SUSPENDED");

        AppUser admin = users.findAll().stream()
                .filter(u -> tenant.orgId().equals(u.getOrganisationId())).findFirst().orElseThrow();
        MvcResult login = login(admin.getUsername(), "OrgPass12345");
        assertThat(login.getResponse().getStatus()).as(body(login)).isEqualTo(200);
        // A wrong password says nothing about the subscription.
        MvcResult wrong = login(admin.getUsername(), "WrongPass12345");
        assertThat(wrong.getResponse().getStatus()).isEqualTo(401);
        assertThat(body(wrong)).doesNotContain("subscription");
    }

    @Test
    @DisplayName("suspended: a user without COMPANY.MANAGE cannot sign in")
    void suspendedKeepsStaffOut() throws Exception {
        // The add-ons too: the tenant admin may only confer a bundle whose permissions it holds,
        // and the plan filter drops the restaurant ones without the Restaurant add-on.
        assign(withAddOns(terms("ENTERPRISE", null, null)));
        String staffUid = createUser("cashier1");
        assertThat(grant(staffUid, CASHIER_ROLE_UID).getResponse().getStatus()).isIn(200, 201);
        String staffName = users.findByUid(staffUid).orElseThrow().getUsername();

        assign(withAddOns(terms("ENTERPRISE", null, TODAY.minusDays(30))));
        MvcResult login = login(staffName, "StaffPass12345");
        assertThat(login.getResponse().getStatus()).isEqualTo(401);
        assertThat(body(login)).contains("subscription has lapsed");
    }

    @Test
    @DisplayName("seats: users without roles and waiters take none; a cashier past the cap is refused")
    void seatsCountOnlyBeyondWaiters() throws Exception {
        Map<String, Object> oneSeat = withAddOns(terms("ENTERPRISE", null, null));
        oneSeat.put("maxUsersOverride", 1);   // the admin already holds it
        assign(oneSeat);

        String waiter = createUser("waiter1");
        assertThat(grant(waiter, WAITER_ROLE_UID).getResponse().getStatus()).isIn(200, 201);
        assertThat(gate.inUse(tenant.orgId(), CapResource.USERS)).isEqualTo(1);

        String cashier = createUser("cashier2");
        MvcResult refused = grant(cashier, CASHIER_ROLE_UID);
        assertThat(refused.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(refused)).contains("allows 1 user");
        assertThat(gate.inUse(tenant.orgId(), CapResource.USERS)).isEqualTo(1);
    }

    @Test
    @DisplayName("invoices: issued from the price list with VAT on top; paying one moves paid-until")
    void invoiceThenPay() throws Exception {
        savePrices(List.of(price("BASIC", "MONTHLY", 50000), price("RESTAURANT", "MONTHLY", 20000)));
        Map<String, Object> t = terms("BASIC", null, TODAY.plusDays(3));
        t.put("addOnRestaurant", true);
        assign(t);

        MvcResult issued = call(MockMvcRequestBuilders.post(subscriptionUrl() + "/invoices")
                .contentType(MediaType.APPLICATION_JSON).content("{}"), operator.token());
        assertThat(issued.getResponse().getStatus()).as(body(issued)).isEqualTo(200);
        JsonNode inv = data(issued);
        assertThat(inv.path("invoiceNo").asText()).startsWith("SUB-");
        assertThat(inv.path("subtotal").decimalValue()).isEqualByComparingTo("70000");
        assertThat(inv.path("vatAmount").decimalValue()).isEqualByComparingTo("12600");
        assertThat(inv.path("total").decimalValue()).isEqualByComparingTo("82600");
        assertThat(inv.path("lines").size()).isEqualTo(2);
        assertThat(inv.path("periodStart").asText()).isEqualTo(TODAY.plusDays(4).toString());
        LocalDate periodEnd = LocalDate.parse(inv.path("periodEnd").asText());

        // A second one is refused while this one is open.
        assertThat(call(MockMvcRequestBuilders.post(subscriptionUrl() + "/invoices")
                .contentType(MediaType.APPLICATION_JSON).content("{}"), operator.token())
                .getResponse().getStatus()).isEqualTo(409);

        // The banner shows it to the tenant.
        JsonNode me = data(call(MockMvcRequestBuilders.get("/api/v1/auth/me"), tenant.token()));
        assertThat(me.path("subscription").path("openInvoiceNo").asText())
                .isEqualTo(inv.path("invoiceNo").asText());

        MvcResult short_ = pay(Map.of("amount", 70000, "currencyCode", "TZS",
                "paidOn", TODAY.toString(), "invoiceUid", inv.path("uid").asText()));
        assertThat(short_.getResponse().getStatus()).isEqualTo(400);

        MvcResult paid = pay(Map.of("amount", 82600, "currencyCode", "TZS",
                "paidOn", TODAY.toString(), "invoiceUid", inv.path("uid").asText()));
        assertThat(paid.getResponse().getStatus()).as(body(paid)).isEqualTo(200);
        assertThat(data(paid).path("paidUntil").asText()).isEqualTo(periodEnd.toString());
        assertThat(data(paid).path("invoices").get(0).path("status").asText()).isEqualTo("PAID");
    }

    @Test
    @DisplayName("paid-until never moves back by accident, and a payment cannot be dated ahead")
    void paidUntilGuards() throws Exception {
        assign(terms("BASIC", null, TODAY.plusMonths(2)));
        MvcResult back = pay(Map.of("amount", 1000, "currencyCode", "TZS",
                "paidOn", TODAY.toString(), "paidUntil", TODAY.plusMonths(1).toString()));
        assertThat(back.getResponse().getStatus()).isEqualTo(409);
        MvcResult confirmed = pay(Map.of("amount", 1000, "currencyCode", "TZS",
                "paidOn", TODAY.toString(), "paidUntil", TODAY.plusMonths(1).toString(),
                "allowEarlierPaidUntil", true));
        assertThat(confirmed.getResponse().getStatus()).as(body(confirmed)).isEqualTo(200);
        MvcResult future = pay(Map.of("amount", 1000, "currencyCode", "TZS",
                "paidOn", TODAY.plusDays(2).toString(),
                "paidUntil", TODAY.plusMonths(3).toString()));
        assertThat(future.getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("the nightly run issues the invoice due soon and queues the reminder once per day")
    void nightlyRun() throws Exception {
        savePrices(List.of(price("BASIC", "MONTHLY", 50000)));
        assign(terms("BASIC", null, TODAY.plusDays(3)));

        billing.runLifecycle(TODAY);
        billing.runLifecycle(TODAY);   // idempotent: no second invoice

        assertThat(jdbc.queryForObject("SELECT count(*) FROM subscription_invoices "
                + "WHERE organisation_id = ?", Long.class, tenant.orgId())).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM domain_events WHERE event_type = ? "
                + "AND payload ->> 'noticeKey' LIKE ?", Long.class, "SUBSCRIPTION.NOTICE",
                "%:due-3:%")).as("one reminder, however often the run goes").isEqualTo(1L);
    }

    @Test
    @DisplayName("the nightly run queues the operator's summary, and it is emailed to the operator")
    void nightlyOperatorSummary() throws Exception {
        // The summary is raised under the platform organisation, so one has to exist.
        jdbc.update("UPDATE organisations SET alias = ? WHERE id = ?",
                PlatformOrganisationRegistry.PLATFORM_ALIAS, operator.orgId());
        platformRegistry.reload();
        assign(terms("BASIC", null, TODAY.plusDays(3)));

        billing.runLifecycle(TODAY);

        List<DomainEvent> raised = events.findAll().stream()
                .filter(e -> DomainEventType.SUBSCRIPTION_OPERATOR_SUMMARY.equals(e.getEventType()))
                .toList();
        assertThat(raised).hasSize(1);
        DomainEvent summary = raised.get(0);
        assertThat(summary.getAggregateId()).isEqualTo(operator.orgId());
        assertThat(summary.getAggregateUid()).isEqualTo(operator.orgUid());
        assertThat(summary.getCompanyId()).isEqualTo(operator.companyId());

        PlatformMailer mailer = mock(PlatformMailer.class);
        when(mailer.available()).thenReturn(true);
        new SubscriptionOperatorSummaryHandler(mailer, json, "operator@example.com").handle(summary);
        String tenantName = organisations.findById(tenant.orgId()).orElseThrow().getName();
        verify(mailer).send(eq(List.of("operator@example.com")), contains("(1)"),
                contains(tenantName));
    }

    @Test
    @DisplayName("Basic caps products; the operator's override changes the cap")
    void productsCap() throws Exception {
        Map<String, Object> none = terms("BASIC", null, null);
        none.put("maxProductsOverride", 0);
        assign(none);
        assertThatThrownBy(() -> gate.assertCanAddInCompany(tenant.companyId(),
                CapResource.PRODUCTS)).isInstanceOf(ConflictException.class)
                .hasMessageContaining("products");

        assign(terms("BASIC", null, null));
        gate.assertCanAddInCompany(tenant.companyId(), CapResource.PRODUCTS);   // 500, none used
        JsonNode sub = data(call(MockMvcRequestBuilders.get(subscriptionUrl()), operator.token()));
        boolean found = false;
        for (JsonNode c : sub.path("caps")) {
            if ("PRODUCTS".equals(c.path("resource").asText())) {
                assertThat(c.path("planLimit").asInt()).isEqualTo(500);
                found = true;
            }
        }
        assertThat(found).isTrue();
    }

    @Test
    @DisplayName("a tenant admin asks for an upgrade; the operator sees and closes it")
    void upgradeRequest() throws Exception {
        assign(terms("BASIC", null, null));
        MvcResult asked = call(MockMvcRequestBuilders.post("/api/v1/my-subscription/upgrade-requests")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"moduleCode\":\"GENERAL_LEDGER\",\"note\":\"We need the ledger\"}"),
                tenant.token());
        assertThat(asked.getResponse().getStatus()).as(body(asked)).isEqualTo(204);
        assertThat(call(MockMvcRequestBuilders.post("/api/v1/my-subscription/upgrade-requests")
                .contentType(MediaType.APPLICATION_JSON).content("{}"), tenant.token())
                .getResponse().getStatus()).as("one open request at a time").isEqualTo(409);

        JsonNode open = data(call(MockMvcRequestBuilders.get("/api/v1/subscriptions/upgrade-requests"),
                operator.token()));
        assertThat(open.size()).isEqualTo(1);
        assertThat(open.get(0).path("organisationUid").asText()).isEqualTo(tenant.orgUid());
        MvcResult done = call(MockMvcRequestBuilders.put("/api/v1/subscriptions/upgrade-requests/uid/"
                        + open.get(0).path("uid").asText())
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DONE\"}"),
                operator.token());
        assertThat(done.getResponse().getStatus()).as(body(done)).isEqualTo(200);

        // The tenant cannot reach the operator's desk.
        assertThat(call(MockMvcRequestBuilders.get("/api/v1/subscriptions/upgrade-requests"),
                tenant.token()).getResponse().getStatus()).isIn(403, 404);
    }

    @Test
    @DisplayName("the OrbixHQ app is refused without the add-on and allowed with it")
    void orbixHqAddOn() throws Exception {
        assign(terms("BASIC", null, null));
        MvcResult fromApp = mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/auth/me")
                .header("Authorization", "Bearer " + tenant.token())
                .header("X-Client-App", "orbixhq")).andReturn();
        assertThat(fromApp.getResponse().getStatus()).isEqualTo(403);

        Map<String, Object> withApp = terms("BASIC", null, null);
        withApp.put("addOnOrbixHq", true);
        assign(withApp);
        MvcResult allowed = mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/auth/me")
                .header("Authorization", "Bearer " + tenant.token())
                .header("X-Client-App", "orbixhq")).andReturn();
        assertThat(allowed.getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("a tenant cannot read or change its own subscription")
    void tenantCannotManageItsSubscription() throws Exception {
        assertThat(call(MockMvcRequestBuilders.get(subscriptionUrl()), tenant.token())
                .getResponse().getStatus()).isIn(403, 404);
        MvcResult put = call(MockMvcRequestBuilders.put(subscriptionUrl())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(terms("ENTERPRISE", null, null))), tenant.token());
        assertThat(put.getResponse().getStatus()).isIn(403, 404);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_subscriptions",
                Long.class)).isZero();
    }

    // -------------------------------------------------------------------------

    private void assign(Map<String, Object> terms) throws Exception {
        MvcResult r = call(MockMvcRequestBuilders.put(subscriptionUrl())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(terms)), operator.token());
        assertThat(r.getResponse().getStatus()).as(body(r)).isEqualTo(200);
    }

    private static Map<String, Object> terms(String plan, LocalDate trialEndsOn,
                                             LocalDate paidUntil) {
        Map<String, Object> m = new HashMap<>();
        m.put("planCode", plan);
        m.put("addOnRestaurant", false);
        m.put("addOnOrbixHq", false);
        m.put("billingCycle", "MONTHLY");
        m.put("trialEndsOn", trialEndsOn == null ? null : trialEndsOn.toString());
        m.put("paidUntil", paidUntil == null ? null : paidUntil.toString());
        m.put("graceDays", 7);
        m.put("readOnlyDays", 7);
        return m;
    }

    private static Map<String, Object> withAddOns(Map<String, Object> m) {
        m.put("addOnRestaurant", true);
        m.put("addOnOrbixHq", true);
        return m;
    }

    private static final String CASHIER_ROLE_UID = "00000000000000000000000002";
    private static final String WAITER_ROLE_UID = "0000000000000000000000000D";

    private MvcResult login(String username, String password) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", username,
                        "password", password)))).andReturn();
    }

    /** A new user of the tenant, a member of its company, with no roles. */
    private String createUser(String name) throws Exception {
        MvcResult r = call(MockMvcRequestBuilders.post("/api/v1/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", name,
                        "displayName", name, "password", "StaffPass12345"))), tenant.token());
        assertThat(r.getResponse().getStatus()).as(body(r)).isIn(200, 201);
        String uid = data(r).path("uid").asText();
        testData.seedMembership(uid, tenant.companyUid());
        jdbc.update("INSERT INTO user_branch (uid, user_id, branch_id, is_default, assigned_by) "
                + "SELECT ?, u.id, b.id, true, u.id FROM app_users u, branches b "
                + "WHERE u.uid = ? AND b.uid = ? ON CONFLICT DO NOTHING",
                com.erp.platform.common.domain.Ulid.next(), uid, tenant.branchUid());
        return uid;
    }

    private MvcResult grant(String userUid, String roleUid) throws Exception {
        return call(MockMvcRequestBuilders.post("/api/v1/user-roles")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("userUid", userUid, "roleUid", roleUid,
                        "companyUid", tenant.companyUid()))), tenant.token());
    }

    private MvcResult pay(Map<String, Object> body) throws Exception {
        return call(MockMvcRequestBuilders.post(subscriptionUrl() + "/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)), operator.token());
    }

    private static Map<String, Object> price(String item, String cycle, long amount) {
        return Map.of("itemCode", item, "billingCycle", cycle, "currencyCode", "TZS",
                "amount", amount);
    }

    private void savePrices(List<Map<String, Object>> rows) throws Exception {
        MvcResult r = call(MockMvcRequestBuilders.put("/api/v1/subscription-prices")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("prices", rows))), operator.token());
        assertThat(r.getResponse().getStatus()).as(body(r)).isEqualTo(200);
    }

    private MvcResult createCustomer(String name) throws Exception {
        return call(MockMvcRequestBuilders.post("/api/v1/customers")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("companyId", tenant.companyId(),
                        "partyType", "BUSINESS", "displayName", name, "tin", "111-222-333",
                        "customerKind", "CREDIT_ACCOUNT"))), tenant.token());
    }

    private String subscriptionUrl() {
        return "/api/v1/organisations/uid/" + tenant.orgUid() + "/subscription";
    }

    private T provision(String label, boolean root) {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        var p = provisioning.provision(new TenantProvisioningService.NewTenantRequest(
                "Plan " + label + " " + tag, "Africa/Dar_es_Salaam", "PL" + label + tag,
                "Plan " + label + " Co", null, null, null, "PB" + label + tag,
                "Plan " + label + " Branch", root ? "rootadmin" + tag : "orgadmin", "OrgPass12345",
                "Plan " + label + " Admin", "TZS", "TZS", List.of("TZS"), null, null, null,
                "Walk-in " + label, null, !root, root));
        AppUser admin = users.findById(p.adminUserId()).orElseThrow();
        return new T(p.organisationId(),
                organisations.findById(p.organisationId()).orElseThrow().getUid(),
                p.companyId(), companies.findById(p.companyId()).orElseThrow().getUid(),
                branches.findById(p.branchId()).orElseThrow().getUid(),
                jwtService.issueAccessToken(admin, p.companyId(), p.branchId()).value());
    }

    private MvcResult call(MockHttpServletRequestBuilder rb, String token) throws Exception {
        return mockMvc.perform(rb.header("Authorization", "Bearer " + token)).andReturn();
    }

    private JsonNode data(MvcResult r) throws Exception {
        return json.readTree(body(r)).path("data");
    }

    private static String body(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static List<String> codes(JsonNode me) {
        List<String> out = new java.util.ArrayList<>();
        me.path("permissions").forEach(n -> out.add(n.asText()));
        return out;
    }
}
