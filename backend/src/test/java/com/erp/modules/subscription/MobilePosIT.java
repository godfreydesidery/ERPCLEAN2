package com.erp.modules.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.platform.bootstrap.TenantProvisioningService;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.jwt.JwtService;
import com.erp.support.IamTestData;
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
 * ADR-0074 end to end against Postgres: V119 applies and maps, the operator switches Mobile POS on
 * (only together with OrbixHQ), a tenant user (not root) gets a phone till and an open shift, and the
 * till stops taking sales when the add-on is switched off — while the shift can still be closed.
 */
@AutoConfigureMockMvc
@DisplayName("Mobile POS in the OrbixHQ app (ADR-0074)")
class MobilePosIT extends PostgresIntegrationTest {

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
    }

    @Test
    @DisplayName("without the add-on the app is told why, and no till is created")
    void notInPlan() throws Exception {
        assign(terms("BASIC", null, null));

        JsonNode s = data(call(MockMvcRequestBuilders.get("/api/v1/pos/mobile-till"),
                tenant.token()));
        assertThat(s.path("canSell").asBoolean()).isFalse();
        assertThat(s.path("reason").asText()).isEqualTo("NOT_IN_PLAN");

        MvcResult open = call(MockMvcRequestBuilders.post("/api/v1/pos/mobile-till/session"),
                tenant.token());
        assertThat(open.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(open)).contains("Mobile POS is not part of your plan");
        assertThat(mobileTills()).isZero();
    }

    @Test
    @DisplayName("Mobile POS cannot be switched on without the OrbixHQ app add-on")
    void needsOrbixHq() throws Exception {
        Map<String, Object> t = terms("BASIC", null, null);
        t.put("addOnMobilePos", true);
        MvcResult r = call(MockMvcRequestBuilders.put(subscriptionUrl())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(t)), operator.token());
        assertThat(r.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(r)).contains("needs the OrbixHQ app add-on");
    }

    @Test
    @DisplayName("a save that does not mention Mobile POS keeps it; only an explicit off, or OrbixHQ off, ends it")
    void absentFieldKeepsTheSetting() throws Exception {
        assign(withMobilePos());

        Map<String, Object> olderClient = withMobilePos();
        olderClient.remove("addOnMobilePos");
        olderClient.put("notes", "edited on an older screen");
        assign(olderClient);
        assertThat(mobilePosOn()).isTrue();

        Map<String, Object> explicitOff = withMobilePos();
        explicitOff.put("addOnMobilePos", false);
        assign(explicitOff);
        assertThat(mobilePosOn()).isFalse();

        assign(withMobilePos());
        Map<String, Object> appOff = withMobilePos();
        appOff.remove("addOnMobilePos");
        appOff.put("addOnOrbixHq", false);
        assign(appOff);
        assertThat(mobilePosOn()).isFalse();
    }

    private boolean mobilePosOn() throws Exception {
        return data(call(MockMvcRequestBuilders.get(subscriptionUrl()), operator.token()))
                .path("addOnMobilePos").asBoolean();
    }

    @Test
    @DisplayName("with the add-on: one phone till, an open shift, the defaults, idempotent")
    void opensAPhoneTill() throws Exception {
        assign(withMobilePos());

        JsonNode before = data(call(MockMvcRequestBuilders.get("/api/v1/pos/mobile-till"),
                tenant.token()));
        assertThat(before.path("canSell").asBoolean()).as(before.toString()).isTrue();
        assertThat(before.path("currency").asText()).isEqualTo("TZS");
        assertThat(before.path("walkInCustomerName").asText()).isEqualTo("Walk-in C");
        assertThat(before.path("tillUid").isNull()).isTrue();

        JsonNode opened = data(call(MockMvcRequestBuilders.post("/api/v1/pos/mobile-till/session")
                .contentType(MediaType.APPLICATION_JSON).content("{}"), tenant.token()));
        assertThat(opened.path("sessionUid").asText()).as(opened.toString()).isNotBlank();
        assertThat(opened.path("tillName").asText()).startsWith("Mobile — ");
        assertThat(opened.path("salesCount").asInt()).isZero();

        JsonNode again = data(call(MockMvcRequestBuilders.post("/api/v1/pos/mobile-till/session"),
                tenant.token()));
        assertThat(again.path("sessionUid").asText()).isEqualTo(opened.path("sessionUid").asText());
        assertThat(mobileTills()).isEqualTo(1);

        // Other clients can tell it apart (D-7).
        JsonNode list = data(call(MockMvcRequestBuilders.get("/api/v1/pos/tills")
                .param("companyId", String.valueOf(tenant.companyId()))
                .param("branchId", String.valueOf(branchId())), tenant.token()));
        boolean flagged = false;
        for (JsonNode till : list) {
            if (till.path("uid").asText().equals(opened.path("tillUid").asText())) {
                flagged = !till.path("mobileUserId").isNull();
            }
        }
        assertThat(flagged).as(list.toString()).isTrue();

        // The operator console shows the switch.
        JsonNode sub = data(call(MockMvcRequestBuilders.get(subscriptionUrl()), operator.token()));
        assertThat(sub.path("addOnMobilePos").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("switched off: the phone till refuses sales, but its shift can still be closed")
    void switchedOffRefusesSalesNotClosing() throws Exception {
        assign(withMobilePos());
        JsonNode opened = data(call(MockMvcRequestBuilders.post("/api/v1/pos/mobile-till/session"),
                tenant.token()));
        String sessionUid = opened.path("sessionUid").asText();

        Map<String, Object> off = withMobilePos();
        off.put("addOnMobilePos", false);
        assign(off);

        Long customerId = jdbc.queryForObject("SELECT id FROM customers WHERE company_id = ? "
                + "AND customer_kind = 'CASH_WALK_IN' ORDER BY id LIMIT 1", Long.class,
                tenant.companyId());
        MvcResult sale = call(MockMvcRequestBuilders.post("/api/v1/pos/sales")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "sessionUid", sessionUid,
                        "customerId", customerId,
                        "currency", "TZS",
                        "lines", List.of(Map.of("productId", 999999, "unitId", 999999,
                                "quantity", 1))))), tenant.token());
        assertThat(sale.getResponse().getStatus()).as(body(sale)).isGreaterThanOrEqualTo(400);
        assertThat(body(sale)).contains("Mobile POS is not part of your plan");

        MvcResult close = call(MockMvcRequestBuilders.post("/api/v1/pos/sessions/uid/"
                        + sessionUid + "/close")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("countedCashAmount", 0))), tenant.token());
        assertThat(close.getResponse().getStatus()).as(body(close)).isEqualTo(200);
    }

    @Test
    @DisplayName("till deactivated mid-shift: new sales are refused, the shift can still be closed")
    void deactivatedTillRefusesSalesNotClosing() throws Exception {
        assign(withMobilePos());
        JsonNode opened = data(call(MockMvcRequestBuilders.post("/api/v1/pos/mobile-till/session"),
                tenant.token()));
        String sessionUid = opened.path("sessionUid").asText();
        String tillUid = opened.path("tillUid").asText();

        MvcResult off = call(MockMvcRequestBuilders.delete("/api/v1/pos/tills/uid/" + tillUid),
                tenant.token());
        assertThat(off.getResponse().getStatus()).as(body(off)).isLessThan(300);

        Long customerId = jdbc.queryForObject("SELECT id FROM customers WHERE company_id = ? "
                + "AND customer_kind = 'CASH_WALK_IN' ORDER BY id LIMIT 1", Long.class,
                tenant.companyId());
        String saleBody = json.writeValueAsString(Map.of(
                "sessionUid", sessionUid,
                "customerId", customerId,
                "currency", "TZS",
                "lines", List.of(Map.of("productId", 999999, "unitId", 999999, "quantity", 1))));
        MvcResult sale = call(MockMvcRequestBuilders.post("/api/v1/pos/sales")
                .contentType(MediaType.APPLICATION_JSON).content(saleBody), tenant.token());
        // REJECTED (422): a business refusal, so the till must not hold it as a pending sale.
        assertThat(sale.getResponse().getStatus()).as(body(sale)).isEqualTo(422);
        assertThat(data(sale).path("errorCode").asText()).isEqualTo("TILL_INACTIVE");
        assertThat(body(sale)).contains("This till has been switched off");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sales_invoices WHERE company_id = ?",
                Long.class, tenant.companyId())).isZero();

        // Switched back on, the same shift sells again (here it gets as far as the unknown item).
        MvcResult on = call(MockMvcRequestBuilders.post("/api/v1/pos/tills/uid/" + tillUid
                + "/reactivate"), tenant.token());
        assertThat(on.getResponse().getStatus()).as(body(on)).isLessThan(300);
        MvcResult retry = call(MockMvcRequestBuilders.post("/api/v1/pos/sales")
                .contentType(MediaType.APPLICATION_JSON).content(saleBody), tenant.token());
        assertThat(body(retry)).doesNotContain("switched off");

        call(MockMvcRequestBuilders.delete("/api/v1/pos/tills/uid/" + tillUid), tenant.token());
        MvcResult close = call(MockMvcRequestBuilders.post("/api/v1/pos/sessions/uid/"
                        + sessionUid + "/close")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("countedCashAmount", 0))), tenant.token());
        assertThat(close.getResponse().getStatus()).as(body(close)).isEqualTo(200);
    }

    private Map<String, Object> withMobilePos() {
        Map<String, Object> t = terms("BASIC", null, null);
        t.put("addOnOrbixHq", true);
        t.put("addOnMobilePos", true);
        return t;
    }

    private long mobileTills() {
        return jdbc.queryForObject("SELECT count(*) FROM pos_tills WHERE company_id = ? "
                + "AND mobile_user_id IS NOT NULL", Long.class, tenant.companyId());
    }

    private Long branchId() {
        return branches.findByUid(tenant.branchUid()).orElseThrow().getId();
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
