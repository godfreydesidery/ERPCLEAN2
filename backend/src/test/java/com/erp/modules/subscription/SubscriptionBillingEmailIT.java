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
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
    private static final String BUNDLES = "/api/v1/subscription-sms-bundles";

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
    @Autowired private com.erp.modules.notifications.events.SmsCreditHandler smsHandler;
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

    @Test
    @DisplayName("a one-off invoice is open beside the subscription's, and takes part payments")
    void oneOffInvoiceTakesPartPayments() throws Exception {
        String subscriptionInvoice = issue();
        JsonNode inv = oneOff(TODAY.plusDays(14));
        assertThat(inv.path("kind").asText()).isEqualTo("ONE_OFF");
        assertThat(inv.path("invoiceNo").asText()).startsWith("SUB-");
        assertThat(inv.path("planName").isNull()).isTrue();
        assertThat(inv.path("total").decimalValue()).isEqualByComparingTo("295000");
        assertThat(inv.path("lines").get(1).path("quantity").decimalValue())
                .isEqualByComparingTo("2");
        String uid = inv.path("uid").asText();
        String paidUntil = get(subscriptionUrl(), operator).path("paidUntil").asText();

        pay(uid, 295001, 400);
        pay(uid, 0, 400);
        JsonNode part = pay(uid, 100000, 200);
        assertThat(part.path("paidUntil").asText()).as("never moves the plan").isEqualTo(paidUntil);
        assertThat(balance(uid)).isEqualTo("OPEN 195000");
        assertThat(outstanding()).isEqualByComparingTo("254000");   // 195,000 + 59,000
        assertThat(get("/api/v1/subscription-invoices/unpaid-one-off", operator)).hasSize(1);
        post("/api/v1/subscription-invoices/uid/" + uid + "/void", Map.of("reason", "x"), operator,
                409);

        pay(uid, 195000, 200);
        assertThat(balance(uid)).isEqualTo("PAID 0");
        pay(uid, 1, 409);
        assertThat(get("/api/v1/subscription-invoices/unpaid-one-off", operator)).isEmpty();
        assertThat(balance(subscriptionInvoice)).isEqualTo("OPEN 59000");

        dispatchAll();
        awaitEmails(4);
        assertThat(String.join("\n", MAIL.messages())).contains("Amount to pay: TZS 295,000.00",
                "TZS 195,000.00 left to pay", "is now paid");
    }

    @Test
    @DisplayName("a cancelled payment stays on record, and its amount is owed again")
    void cancelPayment() throws Exception {
        String uid = oneOff(TODAY.plusDays(14)).path("uid").asText();
        String payment = pay(uid, 295000, 200).path("payments").get(0).path("uid").asText();
        String cancel = subscriptionUrl() + "/payments/uid/" + payment + "/cancel";
        assertThat(balance(uid)).isEqualTo("PAID 0");
        post(cancel, Map.of("reason", " "), operator, 400);
        post(cancel, Map.of("reason", "mine"), tenant, 403);

        JsonNode row = post(cancel, Map.of("reason", "wrong tenant"), operator, 200)
                .path("payments").get(0);
        assertThat(row.path("cancelledAt").isNull()).isFalse();
        assertThat(row.path("cancelReason").asText()).isEqualTo("wrong tenant");
        assertThat(balance(uid)).isEqualTo("OPEN 295000");
        post(cancel, Map.of("reason", "again"), operator, 409);
        post(subscriptionUrl() + "/payments/uid/" + payment + "/emails", null, operator, 409);
        JsonNode mine = get("/api/v1/my-subscription", tenant).path("payments").get(0);
        assertThat(mine.path("cancelledAt").isNull()).isFalse();
        assertThat(mine.path("cancelReason").isNull()).as("the operator's own words").isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = ?", Long.class,
                "ORG.SUBSCRIPTION.PAYMENT_CANCEL")).isEqualTo(1L);
        post("/api/v1/subscription-invoices/uid/" + uid + "/void", Map.of("reason", "wrong"),
                operator, 200);

        // A subscription payment moved the paid-until date, so it cannot be cancelled.
        post(subscriptionUrl() + "/payments", payment(issue(), 59000), operator, 200);
        String sub = jdbc.queryForObject("SELECT uid FROM subscription_payments WHERE paid_until "
                + "IS NOT NULL", String.class);
        post(subscriptionUrl() + "/payments/uid/" + sub + "/cancel", Map.of("reason", "x"), operator,
                409);
    }

    @Test
    @DisplayName("two payments at the same moment cannot pay more than the balance")
    void paymentsAtTheSameMoment() throws Exception {
        String uid = oneOff(TODAY.plusDays(14)).path("uid").asText();
        Callable<Integer> pay = () -> call(with(MockMvcRequestBuilders
                .post(subscriptionUrl() + "/payments"), payment(uid, 200000)), operator)
                .getResponse().getStatus();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Integer> statuses = new ArrayList<>();
            for (var f : pool.invokeAll(List.of(pay, pay))) {
                statuses.add(f.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 400);
        }
        assertThat(balance(uid)).isEqualTo("OPEN 95000");
    }

    @Test
    @DisplayName("an unpaid one-off invoice is reminded once per step and never limits access")
    void oneOffReminders() throws Exception {
        String uid = oneOff(TODAY.plusDays(10)).path("uid").asText();
        pay(uid, 95000, 200);
        billing.runLifecycle(TODAY.plusDays(6));
        assertThat(reminders()).isZero();
        billing.runLifecycle(TODAY.plusDays(7));
        billing.runLifecycle(TODAY.plusDays(8));
        assertThat(reminders()).isEqualTo(1L);
        billing.runLifecycle(TODAY.plusDays(11));
        billing.runLifecycle(TODAY.plusDays(12));
        assertThat(reminders()).isEqualTo(2L);
        assertThat(get(subscriptionUrl(), operator).path("stage").asText()).isEqualTo("ACTIVE");

        MAIL.clear();
        dispatchAll();
        awaitEmails(billingEvents().size());
        assertThat(String.join("\n", MAIL.messages())).contains("Already paid: TZS 95,000.00",
                "Amount to pay: TZS 200,000.00", "is overdue");
        pay(uid, 200000, 200);
        billing.runLifecycle(TODAY.plusDays(17));
        assertThat(reminders()).isEqualTo(2L);
    }

    @Test
    @DisplayName("changing the plan voids the subscription's invoice, not a one-off one")
    void planChangeKeepsOneOffInvoices() throws Exception {
        String sub = issue();
        String uid = oneOff(TODAY.plusDays(14)).path("uid").asText();
        put(subscriptionUrl(), Map.of("planCode", "STANDARD", "addOnRestaurant", false,
                "addOnOrbixHq", false, "billingCycle", "MONTHLY", "paidUntil",
                TODAY.plusDays(20).toString(), "graceDays", 7, "readOnlyDays", 7), operator, 200);
        assertThat(balance(sub)).isEqualTo("VOID 0");
        assertThat(balance(uid)).isEqualTo("OPEN 295000");
    }

    @Test
    @DisplayName("an SMS invoice is paid in full, adds its messages once, and a cancelled payment takes them back")
    void smsBundle() throws Exception {
        String bundle = post(BUNDLES, bundle("Small", 1000, 25000, true), operator, 201)
                .path("uid").asText();
        assertThat(get("/api/v1/my-subscription", tenant).path("smsBundles")).hasSize(1);
        JsonNode inv = post(subscriptionUrl() + "/sms-invoices", smsBody(bundle, TODAY.plusDays(14)),
                operator, 201);
        assertThat(inv.path("kind").asText()).isEqualTo("SMS");
        assertThat(inv.path("smsMessages").asInt()).isEqualTo(1000);
        assertThat(inv.path("total").decimalValue()).isEqualByComparingTo("29500");
        String uid = inv.path("uid").asText();

        // A new price or size applies to new invoices only.
        put(BUNDLES + "/uid/" + bundle, bundle("Small", 500, 30000, false), operator, 200);
        assertThat(get("/api/v1/my-subscription", tenant).path("smsBundles")).isEmpty();
        post(subscriptionUrl() + "/sms-invoices", smsBody(bundle, TODAY), operator, 409);

        pay(uid, 10000, 400);
        assertThat(smsEvents()).isEmpty();
        String payment = pay(uid, 29500, 200).path("payments").get(0).path("uid").asText();
        assertThat(balance(uid)).isEqualTo("PAID 0");
        smsEvents().forEach(dispatcher::dispatchOne);
        assertThat(smsBalance()).isEqualTo(1000);
        var event = events.findById(smsEvents().get(0)).orElseThrow();
        tx.executeWithoutResult(s -> smsHandler.handle(event));
        assertThat(smsBalance()).as("the same event twice").isEqualTo(1000);
        assertThat(jdbc.queryForObject("SELECT warn_at FROM notification_credits", Integer.class))
                .isEqualTo(200);
        dispatchAll();
        awaitEmails(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM subscription_billing_emails WHERE "
                + "status = 'SENT'", Long.class)).isEqualTo(2L);

        jdbc.update("UPDATE notification_credits SET balance = 900");   // 100 were sent
        post(subscriptionUrl() + "/payments/uid/" + payment + "/cancel",
                Map.of("reason", "wrong tenant"), operator, 200);
        smsEvents().forEach(dispatcher::dispatchOne);
        assertThat(smsBalance()).isEqualTo(-100);
        assertThat(balance(uid)).isEqualTo("OPEN 29500");

        JsonNode credit = get(credit(), operator);
        assertThat(credit.path("moves")).extracting(m -> m.path("kind").asText())
                .containsExactly("REVERSAL", "PURCHASE");
        assertThat(credit.path("low").asBoolean()).isTrue();
        assertThat(post(credit() + "/adjustments", Map.of("messages", 100, "reason", "Goodwill"),
                operator, 200).path("balance").asInt()).isZero();
        post(credit() + "/adjustments", Map.of("messages", 100, "reason", " "), operator, 400);
    }

    @Test
    @DisplayName("tenants cannot change bundles, sell themselves SMS or correct a balance")
    void smsIsTheOperatorsWork() throws Exception {
        String uid = post(BUNDLES, bundle("Small", 1000, 25000, true), operator, 201)
                .path("uid").asText();
        post(BUNDLES, bundle("Mine", 1000, 1, true), tenant, 403);
        put(BUNDLES + "/uid/" + uid, bundle("Mine", 1000, 1, true), tenant, 403);
        post(subscriptionUrl() + "/sms-invoices", smsBody(uid, TODAY), tenant, 403);
        post(credit() + "/adjustments", Map.of("messages", 9, "reason", "x"), tenant, 403);
        for (String path : List.of(BUNDLES, credit())) {
            assertThat(call(MockMvcRequestBuilders.get(path), tenant).getResponse().getStatus())
                    .as(path).isEqualTo(403);
        }
        assertThat(smsBalance()).isZero();
        post(BUNDLES, bundle("Bad", 0, 25000, true), operator, 400);
        post(BUNDLES, bundle("Bad", 10, 0, true), operator, 400);
        post(subscriptionUrl() + "/sms-invoices", smsBody(uid, TODAY.minusDays(1)), operator, 400);
        post(subscriptionUrl() + "/sms-invoices", smsBody("NOPE", TODAY), operator, 404);
        post(credit().replace("/SMS/", "/EMAIL/") + "/adjustments",
                Map.of("messages", 9, "reason", "x"), operator, 400);
    }

    @Test
    @DisplayName("a tenant without a plan can be invoiced and pay; bad lines are refused")
    void oneOffWithoutAPlan() throws Exception {
        T other = provision("E", false);
        jdbc.update("DELETE FROM organisation_subscriptions WHERE organisation_id = ?",
                other.orgId());
        String url = "/api/v1/organisations/uid/" + other.orgUid() + "/subscription";
        String uid = post(url + "/one-off-invoices", oneOffBody(TODAY), operator, 201)
                .path("uid").asText();
        JsonNode after = post(url + "/payments", payment(uid, 1000), operator, 200);
        assertThat(after.path("invoices")).hasSize(1);
        assertThat(after.path("payments")).hasSize(1);
        assertThat(get("/api/v1/my-subscription", other).path("invoices")).hasSize(1);
        // Another tenant's invoice cannot be paid through this one.
        post(subscriptionUrl() + "/payments", payment(uid, 1000), operator, 404);

        post(url + "/one-off-invoices", oneOffBody(TODAY.minusDays(1)), operator, 400);
        post(url + "/one-off-invoices", oneOffBody(TODAY), other, 403);
        for (List<?> lines : List.of(List.of(), List.of(line("SETUP", "Free", 1, 0)),
                List.of(line("SETUP", "", 1, 10)), List.of(line("BASIC", "Plan", 1, 10)),
                List.of(line("SETUP", "None", 0, 10)))) {
            post(url + "/one-off-invoices", Map.of("currencyCode", "TZS", "dueOn",
                    TODAY.toString(), "lines", lines), operator, 400);
        }
    }

    // -------------------------------------------------------------------------

    private static Map<String, Object> line(String item, String text, int quantity, int price) {
        return Map.of("item", item, "description", text, "quantity", quantity, "unitPrice", price);
    }

    private static Map<String, Object> oneOffBody(LocalDate dueOn) {
        return Map.of("currencyCode", "tzs", "dueOn", dueOn.toString(), "lines", List.of(
                line("SETUP", "Setup", 1, 100000), line("DEVICE", "Receipt printer", 2, 75000)));
    }

    private JsonNode oneOff(LocalDate dueOn) throws Exception {
        return post(subscriptionUrl() + "/one-off-invoices", oneOffBody(dueOn), operator, 201);
    }

    private static Map<String, Object> bundle(String name, int messages, int price, boolean on) {
        return Map.of("name", name, "messages", messages, "price", price, "currencyCode", "tzs",
                "active", on);
    }

    private static Map<String, Object> smsBody(String bundleUid, LocalDate dueOn) {
        return Map.of("bundleUid", bundleUid, "dueOn", dueOn.toString());
    }

    private String credit() {
        return "/api/v1/platform/notification-sending/SMS/tenants/uid/" + tenant.orgUid() + "/credit";
    }

    private int smsBalance() throws Exception {
        return get("/api/v1/my-subscription/sms-credit", tenant).path("balance").asInt();
    }

    private List<Long> smsEvents() {
        return jdbc.queryForList("SELECT id FROM domain_events WHERE event_type = "
                + "'SUBSCRIPTION.SMS_CREDIT' ORDER BY id", Long.class);
    }

    private static Map<String, Object> payment(String invoiceUid, int amount) {
        return Map.of("amount", amount, "currencyCode", "TZS", "paidOn", TODAY.toString(),
                "invoiceUid", invoiceUid);
    }

    private JsonNode pay(String invoiceUid, int amount, int status) throws Exception {
        return post(subscriptionUrl() + "/payments", payment(invoiceUid, amount), operator, status);
    }

    private String balance(String invoiceUid) throws Exception {
        JsonNode i = get("/api/v1/subscription-invoices/uid/" + invoiceUid, operator);
        return i.path("status").asText() + " " + i.path("balance").decimalValue().toBigInteger();
    }

    private BigDecimal outstanding() {
        RequestContext.set(new RequestContext.Principal(operator.adminId(), "root", true, null, null,
                null, operator.orgId()));
        try {
            return billing.overview().outstanding().get(0).amount();
        } finally {
            RequestContext.clear();
        }
    }

    private long reminders() {
        return jdbc.queryForObject("SELECT count(*) FROM domain_events WHERE event_type = "
                + "'SUBSCRIPTION.BILLING_EMAIL' AND payload ->> 'kind' = 'REMINDER'", Long.class);
    }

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
