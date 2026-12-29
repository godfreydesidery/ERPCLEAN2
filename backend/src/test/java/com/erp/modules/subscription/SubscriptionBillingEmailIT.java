package com.erp.modules.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.notifications.domain.dto.SaveNotificationAccountRequest;
import com.erp.modules.notifications.domain.enums.NotificationAccountStatus;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.events.SubscriptionBillingEmailHandler;
import com.erp.modules.notifications.service.NotificationAccountService;
import com.erp.modules.notifications.service.NotificationAccountService.Owner;
import com.erp.modules.subscription.service.SubscriptionBillingService;
import com.erp.platform.bootstrap.TenantProvisioningService;
import com.erp.platform.events.DomainEventDispatcher;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.jwt.JwtService;
import com.erp.support.FakeSmtpServer;
import com.erp.support.FakeSmtpServer.Behaviour;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.support.TransactionTemplate;

/** Invoice and payment emails, how to pay, and the billing email (ADR-0089), against Postgres. */
@AutoConfigureMockMvc
@DisplayName("Tenant invoice emails (ADR-0089)")
class SubscriptionBillingEmailIT extends PostgresIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Africa/Dar_es_Salaam"));
    private static final String METHODS = "/api/v1/subscription-payment-methods";

    private static final FakeSmtpServer MAIL = new FakeSmtpServer();

    @DynamicPropertySource
    static void localMailServer(DynamicPropertyRegistry registry) {
        registry.add("erp.mail.allow-private-hosts", () -> "true");
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private NotificationAccountService accounts;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private IamTestData testData;
    @Autowired private TenantProvisioningService provisioning;
    @Autowired private JwtService jwtService;
    @Autowired private AppUserRepository users;
    @Autowired private OrganisationRepository organisations;
    @Autowired private SubscriptionBillingService billing;
    @Autowired private DomainEventDispatcher dispatcher;
    @Autowired private DomainEventRepository events;
    @Autowired private SubscriptionBillingEmailHandler handler;
    @Autowired private TransactionTemplate tx;

    private record T(Long orgId, String orgUid, Long adminId, String token) {
    }

    private T operator;
    private T tenant;

    @BeforeEach
    void setUp() throws Exception {
        clear();
        operator = provision("O", true);
        tenant = provision("C", false);
        jdbc.update("UPDATE app_users SET email = 'Boss@Shop.example' WHERE id = ?", tenant.adminId());
        put("/api/v1/subscription-prices", Map.of("prices", List.of(Map.of("itemCode", "BASIC",
                "billingCycle", "MONTHLY", "currencyCode", "TZS", "amount", 50000))), operator, 200);
        assign(TODAY.plusDays(20));
        turnOnMail();
    }

    @AfterEach
    void clear() {
        RequestContext.clear();
        testData.clearAll();
        jdbc.update("DELETE FROM subscription_payment_methods");
        jdbc.update("DELETE FROM subscription_prices");
    }

    @Test
    @DisplayName("an issued invoice is emailed to the administrators, and can be sent again")
    void invoiceIsEmailed() throws Exception {
        String invoiceUid = issue();
        dispatchAll();

        JsonNode sent = awaitEmails(1).get(0);
        assertThat(sent.path("kind").asText()).isEqualTo("INVOICE");
        assertThat(sent.path("sentTo").asText()).isEqualTo("boss@shop.example");
        assertThat(sent.path("status").asText()).isEqualTo("SENT");
        assertThat(sent.path("invoiceNo").asText()).startsWith("SUB-");
        assertThat(sent.path("requestedBy").isNull()).as("automatic").isTrue();
        assertThat(MAIL.messages()).singleElement().asString()
                .contains("To: boss@shop.example", "Amount to pay: TZS 59,000.00",
                        "application/pdf", "JVBERi0");   // %PDF- in Base64

        post("/api/v1/subscription-invoices/uid/" + invoiceUid + "/emails", null, operator, 202);
        dispatchAll();
        assertThat(awaitEmails(2).get(0).path("requestedBy").asText()).startsWith("rootadmin");

        post("/api/v1/subscription-invoices/uid/" + invoiceUid + "/void", Map.of("reason", "wrong"),
                operator, 200);
        post("/api/v1/subscription-invoices/uid/" + invoiceUid + "/emails", null, operator, 409);
    }

    @Test
    @DisplayName("a payment is confirmed to the billing email the tenant chose")
    void paymentIsConfirmed() throws Exception {
        String invoiceUid = issue();
        put("/api/v1/my-subscription/billing-email", Map.of("billingEmail", " accounts@shop.example "),
                tenant, 204);
        assertThat(get("/api/v1/my-subscription", tenant).path("billingEmail").asText())
                .isEqualTo("accounts@shop.example");
        jdbc.update("DELETE FROM domain_events");

        JsonNode after = post(subscriptionUrl() + "/payments", Map.of("amount", 59000,
                "currencyCode", "TZS", "paidOn", TODAY.toString(), "invoiceUid", invoiceUid),
                operator, 200);
        dispatchAll();
        JsonNode sent = awaitEmails(1).get(0);
        assertThat(sent.path("kind").asText()).isEqualTo("PAYMENT");
        assertThat(sent.path("sentTo").asText()).isEqualTo("accounts@shop.example");
        assertThat(sent.path("status").asText()).isEqualTo("SENT");

        String paymentUid = after.path("payments").get(0).path("uid").asText();
        post(subscriptionUrl() + "/payments/uid/" + paymentUid + "/emails", null, operator, 202);
        dispatchAll();
        awaitEmails(2);

        // Blank goes back to the administrators; one bad address is refused.
        put(subscriptionUrl() + "/billing-email", Map.of("billingEmail", "a@b.example, c@d.example"),
                operator, 400);
        put(subscriptionUrl() + "/billing-email", Map.of("billingEmail", ""), operator, 204);
        assertThat(get(subscriptionUrl(), operator).path("billingEmail").isNull()).isTrue();
    }

    @Test
    @DisplayName("free time given (a zero payment) is not confirmed as money received")
    void zeroPaymentIsNotConfirmed() throws Exception {
        post(subscriptionUrl() + "/payments", Map.of("amount", 0, "currencyCode", "TZS",
                "paidOn", TODAY.toString(), "paidUntil", TODAY.plusDays(40).toString()), operator, 200);
        assertThat(billingEvents()).isEmpty();
    }

    @Test
    @DisplayName("with nobody to send to, the operator sees why")
    void nobodyToSendTo() throws Exception {
        jdbc.update("UPDATE app_users SET email = NULL WHERE id = ?", tenant.adminId());
        issue();
        dispatchAll();
        JsonNode row = awaitEmails(1).get(0);
        assertThat(row.path("status").asText()).isEqualTo("FAILED");
        assertThat(row.path("problem").asText()).contains("No billing email is set");
    }

    @Test
    @DisplayName("the same event handled twice cannot email the same address twice")
    void repeatedEventSendsNothing() throws Exception {
        issue();
        dispatchAll();
        awaitEmails(1);
        assertThat(MAIL.messages()).hasSize(1);
        var event = events.findById(billingEvents().get(0)).orElseThrow();
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> handler.handle(event)))
                .isInstanceOf(DataIntegrityViolationException.class);
        awaitEmails(1);
        assertThat(MAIL.messages()).hasSize(1);
    }

    @Test
    @DisplayName("no clear answer from the mail server is shown as unclear, a refusal as not sent")
    void unclearAndRefused() throws Exception {
        MAIL.behave(Behaviour.VANISH_AFTER_DATA);
        String invoiceUid = issue();
        dispatchAll();
        assertThat(awaitEmails(1).get(0).path("status").asText()).isEqualTo("UNKNOWN");

        MAIL.behave(Behaviour.REFUSE_RECIPIENT);
        post("/api/v1/subscription-invoices/uid/" + invoiceUid + "/emails", null, operator, 202);
        dispatchAll();
        JsonNode refused = awaitEmails(2).get(0);
        assertThat(refused.path("status").asText()).isEqualTo("FAILED");
        assertThat(refused.path("problem").asText()).isNotBlank().doesNotContain("Exception");
    }

    @Test
    @DisplayName("seven days before, the invoice email replaces the reminder; at three days both go")
    void invoiceReplacesTheFirstReminder() throws Exception {
        assign(TODAY.plusDays(7));
        billing.runLifecycle(TODAY);
        assertThat(billingEvents()).hasSize(1);
        assertThat(notices()).as("no reminder with the same news").isZero();
        billing.runLifecycle(TODAY.plusDays(1));
        assertThat(notices()).isZero();
        billing.runLifecycle(TODAY.plusDays(4));
        assertThat(notices()).isEqualTo(1L);
        assertThat(billingEvents()).as("one invoice, one email").hasSize(1);
    }

    @Test
    @DisplayName("payment details: the operator manages them, tenants see the active ones")
    void paymentMethods() throws Exception {
        JsonNode bank = post(METHODS, method("BANK", "CRDB Bank", "0150111222333", true), operator, 201);
        assertThat(bank.path("swiftBic").asText()).isEqualTo("CORUTZTZ");
        JsonNode mobile = post(METHODS, method("MOBILE_MONEY", "M-Pesa", "0712 000 111", true),
                operator, 201);
        assertThat(mobile.path("swiftBic").isNull()).as("only a bank has one").isTrue();

        assertThat(get("/api/v1/my-subscription", tenant).path("paymentMethods")).hasSize(2);
        put(METHODS + "/uid/" + bank.path("uid").asText(),
                method("BANK", "CRDB Bank", "0150999888777", false), operator, 200);
        assertThat(get("/api/v1/my-subscription", tenant).path("paymentMethods")).hasSize(1);
        assertThat(get(METHODS, operator)).hasSize(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = ?", Long.class,
                "ORG.SUBSCRIPTION.PAYMENT_METHOD_CHANGE")).isEqualTo(3L);

        Map<String, Object> bad = new HashMap<>(method("BANK", " ", "1", true));
        bad.put("currencyCode", "SHILLING");
        post(METHODS, bad, operator, 400);
        post(METHODS, method("BANK", "Mine", "1", true), tenant, 403);
        assertThat(call(MockMvcRequestBuilders.get(METHODS), tenant).getResponse().getStatus())
                .isEqualTo(403);
    }

    @Test
    @DisplayName("the PDF opens for the operator and the tenant it belongs to, and for nobody else")
    void pdf() throws Exception {
        String invoiceUid = issue();
        String mine = "/api/v1/my-subscription/invoices/uid/" + invoiceUid + "/pdf";
        for (MvcResult r : List.of(call(MockMvcRequestBuilders.get(mine), tenant),
                call(MockMvcRequestBuilders.get("/api/v1/subscription-invoices/uid/" + invoiceUid
                        + "/pdf"), operator))) {
            assertThat(r.getResponse().getStatus()).isEqualTo(200);
            assertThat(r.getResponse().getContentType()).isEqualTo("application/pdf");
            assertThat(new String(r.getResponse().getContentAsByteArray(), 0, 5,
                    StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        }
        T other = provision("D", false);
        assertThat(call(MockMvcRequestBuilders.get(mine), other).getResponse().getStatus())
                .isEqualTo(404);
        for (String path : List.of("/api/v1/subscription-invoices/uid/" + invoiceUid + "/pdf",
                subscriptionUrl() + "/emails")) {
            assertThat(call(MockMvcRequestBuilders.get(path), tenant).getResponse().getStatus())
                    .as(path).isEqualTo(403);
        }
    }

    // -------------------------------------------------------------------------

    /** The platform's mail account, on a small mail server that really receives the message. */
    private void turnOnMail() {
        RequestContext.set(new RequestContext.Principal(operator.adminId(), "root", true, null, null,
                null, operator.orgId()));
        var a = accounts.add(Owner.PLATFORM, new SaveNotificationAccountRequest(
                NotificationChannel.EMAIL, "smtp", "Orbix", 1, false, Map.of("host", "127.0.0.1",
                        "port", String.valueOf(MAIL.port()), "from", "billing@orbix.example"),
                Map.of()));
        MAIL.behave(Behaviour.ACCEPT);
        accounts.test(Owner.PLATFORM, a.uid(), "ops@orbix.example");
        accounts.changeStatus(Owner.PLATFORM, a.uid(), NotificationAccountStatus.ACTIVE);
        RequestContext.clear();
        MAIL.clear();
    }

    private static Map<String, Object> method(String kind, String provider, String no, boolean on) {
        return Map.of("kind", kind, "providerName", provider, "accountName", "Orbix Systems",
                "accountNo", no, "swiftBic", "corutztz", "currencyCode", "tzs", "sortOrder", 1,
                "active", on);
    }

    private void assign(LocalDate paidUntil) throws Exception {
        put(subscriptionUrl(), Map.of("planCode", "BASIC", "addOnRestaurant", false, "addOnOrbixHq",
                false, "billingCycle", "MONTHLY", "paidUntil", paidUntil.toString(), "graceDays", 7,
                "readOnlyDays", 7), operator, 200);
    }

    private String issue() throws Exception {
        return post(subscriptionUrl() + "/invoices", Map.of(), operator, 200).path("uid").asText();
    }

    private List<Long> billingEvents() {
        return jdbc.queryForList("SELECT id FROM domain_events WHERE event_type = "
                + "'SUBSCRIPTION.BILLING_EMAIL' ORDER BY id", Long.class);
    }

    private long notices() {
        return jdbc.queryForObject("SELECT count(*) FROM domain_events WHERE event_type = "
                + "'SUBSCRIPTION.NOTICE'", Long.class);
    }

    private void dispatchAll() {
        billingEvents().forEach(dispatcher::dispatchOne);
    }

    /** The tenant's emails, newest first, once {@code count} of them have been sent or failed. */
    private JsonNode awaitEmails(int count) throws Exception {
        Instant until = Instant.now().plus(Duration.ofSeconds(20));
        while (true) {
            JsonNode list = get(subscriptionUrl() + "/emails", operator);
            boolean done = list.size() == count;
            for (JsonNode e : list) {
                done &= !"PENDING".equals(e.path("status").asText());
            }
            if (done || Instant.now().isAfter(until)) {
                assertThat(done).as(list.toString()).isTrue();
                return list;
            }
            Thread.sleep(100);
        }
    }

    private String subscriptionUrl() {
        return "/api/v1/organisations/uid/" + tenant.orgUid() + "/subscription";
    }

    private T provision(String label, boolean root) {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        var p = provisioning.provision(new TenantProvisioningService.NewTenantRequest(
                "Bill " + label + " " + tag, "Africa/Dar_es_Salaam", "BL" + label + tag,
                "Bill " + label + " Co", null, null, null, "BB" + label + tag,
                "Bill " + label + " Branch", (root ? "rootadmin" : "orgadmin") + tag, "OrgPass12345",
                "Bill " + label + " Admin", "TZS", "TZS", List.of("TZS"), null, null, null,
                "Walk-in " + label, null, !root, root));
        AppUser admin = users.findById(p.adminUserId()).orElseThrow();
        return new T(p.organisationId(),
                organisations.findById(p.organisationId()).orElseThrow().getUid(), admin.getId(),
                jwtService.issueAccessToken(admin, p.companyId(), p.branchId()).value());
    }

    private JsonNode get(String path, T as) throws Exception {
        return data(call(MockMvcRequestBuilders.get(path), as), 200);
    }

    private JsonNode post(String path, Object body, T as, int status) throws Exception {
        return data(call(with(MockMvcRequestBuilders.post(path), body), as), status);
    }

    private JsonNode put(String path, Object body, T as, int status) throws Exception {
        return data(call(with(MockMvcRequestBuilders.put(path), body), as), status);
    }

    private MockHttpServletRequestBuilder with(MockHttpServletRequestBuilder rb, Object body)
            throws Exception {
        return body == null ? rb : rb.contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body));
    }

    private MvcResult call(MockHttpServletRequestBuilder rb, T as) throws Exception {
        return mockMvc.perform(rb.header("Authorization", "Bearer " + as.token())).andReturn();
    }

    private JsonNode data(MvcResult r, int status) throws Exception {
        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(r.getResponse().getStatus()).as(body).isEqualTo(status);
        return body.isBlank() ? json.nullNode() : json.readTree(body).path("data");
    }
}
