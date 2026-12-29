package com.erp.modules.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.notifications.domain.dto.NotificationAccountDto;
import com.erp.modules.notifications.domain.dto.PlatformSendingDto.Count;
import com.erp.modules.notifications.domain.dto.PlatformSendingDto.TenantSending;
import com.erp.modules.notifications.domain.dto.SaveAlertSettingsRequest;
import com.erp.modules.notifications.domain.dto.SaveNotificationAccountRequest;
import com.erp.modules.notifications.domain.dto.SetPreferenceRequest;
import com.erp.modules.notifications.domain.enums.ChannelMode;
import com.erp.modules.notifications.domain.enums.NotificationAccountStatus;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.service.NotificationAccountService.Owner;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.tenant.TenantDataCatalog;
import com.erp.support.FakeBeem;
import com.erp.support.FakeSmtpServer;
import com.erp.support.FakeSmtpServer.Behaviour;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

/** Sending accounts, the channel choice, alert settings and real sending over SMTP and Beem. */
class NotificationAccountsIT extends PostgresIntegrationTest {

    private static final FakeSmtpServer MAIL = new FakeSmtpServer();
    private static final FakeSmtpServer BACKUP = new FakeSmtpServer();
    private static final FakeBeem BEEM = new FakeBeem();

    @DynamicPropertySource
    static void localMailServer(DynamicPropertyRegistry registry) {
        registry.add("erp.mail.allow-private-hosts", () -> "true");
        registry.add("erp.sms.beem-url", BEEM::url);
    }

    @Autowired NotificationAccountService accounts;
    @Autowired NotificationTypeService types;
    @Autowired NotificationPreferenceService preferences;
    @Autowired NotificationTypeSeeder seeder;
    @Autowired NotificationRaiser raiser;
    @Autowired PlatformMailer platformMailer;
    @Autowired PlatformSendingService sending;
    @Autowired com.erp.modules.notifications.service.channel.SendingLimits limits;
    @Autowired com.erp.modules.notifications.service.channel.SendingCredits credits;
    @Autowired SmsCreditService smsCredit;
    @Autowired TenantDataCatalog catalog;
    @Autowired OrganisationRepository organisations;
    @Autowired CompanyRepository companies;
    @Autowired com.erp.modules.iam.repository.BranchRepository branches;
    @Autowired AppUserRepository users;
    @Autowired IamTestData iam;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;

    private Organisation org;
    private Company first;
    private Company second;
    private AppUser admin;
    private int triggers;

    @BeforeEach
    void setup() {
        clean();
        MAIL.clear();
        BACKUP.clear();
        BEEM.clear();
        org = organisations.save(new Organisation("Tenant A"));
        first = companies.save(new Company(org, "A1", "First"));
        second = companies.save(new Company(org, "A2", "Second"));
        admin = user("admin", org, "admin@a.example");
        tx.executeWithoutResult(s -> seeder.seedDefaults(first.getId()));
        grant(admin, first);
        actAs(admin, first);
    }

    @AfterEach
    void clean() {
        RequestContext.clear();
        jdbc.execute("TRUNCATE notification_type_recipients, notification_deliveries, notification_scan_markers,"
                + " notification_preferences, notifications, notification_types RESTART IDENTITY CASCADE");
        iam.clearAll();
    }

    // ---- accounts and credentials ----

    @Test
    void theDatabaseNeverHoldsThePasswordAndTheScreenNeverShowsIt() {
        grant(admin, second);
        NotificationAccountDto added = accounts.add(Owner.TENANT,
                request("Gmail", false, 587, "user", "super-secret-password"));

        String stored = jdbc.queryForObject("SELECT secrets FROM notification_accounts", String.class);
        assertThat(stored).startsWith("v1:k1:").doesNotContain("super-secret");
        assertThat(jdbc.queryForObject("SELECT settings::text FROM notification_accounts", String.class))
                .doesNotContain("super-secret");
        assertThat(added.savedSecrets()).containsEntry("password", "••••word");
        assertThat(added.toString()).doesNotContain("super-secret");
        assertThat(jdbc.queryForList("SELECT detail::text FROM audit_logs WHERE action LIKE 'NOTIFICATION.ACCOUNT%'",
                String.class)).isNotEmpty().noneMatch(d -> d.contains("super-secret"));
        assertThat(catalog.planFor(org.getId()).tables()).filteredOn(t -> t.name().equals("notification_accounts"))
                .singleElement().satisfies(t -> assertThat(t.redactedColumns()).contains("secrets"));
    }

    @Test
    void anAccountIsTestedBeforeItIsTurnedOnAndAgainAfterItsDetailsChange() {
        NotificationAccountDto a = accounts.add(Owner.TENANT, plain("Office", true, MAIL));
        assertThatThrownBy(() -> status(a, NotificationAccountStatus.ACTIVE))
                .isInstanceOf(ConflictException.class);

        assertThat(accounts.test(Owner.TENANT, a.uid(), "me@a.example").accepted()).isTrue();
        assertThat(MAIL.messages()).hasSize(1);
        assertThat(status(a, NotificationAccountStatus.ACTIVE).status())
                .isEqualTo(NotificationAccountStatus.ACTIVE);

        assertThat(accounts.change(Owner.TENANT, a.uid(), plain("New name", true, MAIL)).status())
                .as("a new name keeps it on").isEqualTo(NotificationAccountStatus.ACTIVE);
        assertThat(accounts.change(Owner.TENANT, a.uid(), plain("New name", true, BACKUP)).status())
                .as("a new server needs a new test").isEqualTo(NotificationAccountStatus.DRAFT);
    }

    @Test
    void aFailedTestSaysWhyAndLeavesTheAccountOff() {
        MAIL.behave(Behaviour.REFUSE_RECIPIENT);
        NotificationAccountDto a = accounts.add(Owner.TENANT, plain("Office", true, MAIL));
        var result = accounts.test(Owner.TENANT, a.uid(), "me@a.example");
        assertThat(result.accepted()).isFalse();
        assertThat(result.error()).contains("refused");
        assertThatThrownBy(() -> status(a, NotificationAccountStatus.ACTIVE))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void archivingErasesTheCredentials() {
        grant(admin, second);
        NotificationAccountDto a = accounts.add(Owner.TENANT,
                request("Gmail", false, 587, "user", "super-secret-password"));
        status(a, NotificationAccountStatus.ARCHIVED);
        assertThat(jdbc.queryForObject("SELECT secrets FROM notification_accounts", String.class)).isNull();
        assertThat(accounts.list(Owner.TENANT).accounts()).isEmpty();
    }

    // ---- who may do what ----

    @Test
    void onlySomeoneWhoManagesEveryCompanyChangesTheSharedAccounts() {
        assertThatThrownBy(() -> accounts.add(Owner.TENANT, plain("Shared", false, MAIL)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> accounts.chooseChannel(NotificationChannel.EMAIL, ChannelMode.OFF))
                .isInstanceOf(ForbiddenException.class);

        grant(admin, second);
        NotificationAccountDto shared = accounts.add(Owner.TENANT, plain("Shared", false, MAIL));

        AppUser oneCompany = user("one", org, "one@a.example");
        grant(oneCompany, first);
        actAs(oneCompany, first);
        assertThat(accounts.list(Owner.TENANT).accounts()).singleElement()
                .satisfies(a -> assertThat(a.editable()).isFalse());
        assertThatThrownBy(() -> accounts.test(Owner.TENANT, shared.uid(), "x@a.example"))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aRoleHeldAtOneBranchCountsForItsCompany() {
        com.erp.modules.iam.domain.entity.Branch shop =
                branches.save(new com.erp.modules.iam.domain.entity.Branch(second, "S1", "Shop"));
        grant(admin, second);
        jdbc.update("UPDATE user_role SET branch_id=? WHERE user_id=? AND company_id=?",
                shop.getId(), admin.getId(), second.getId());
        assertThat(accounts.list(Owner.TENANT).canManageTenant()).isTrue();
    }

    @Test
    void anotherTenantOrCompanyCannotSeeOrTouchAnAccount() {
        grant(admin, second);
        NotificationAccountDto shared = accounts.add(Owner.TENANT, plain("Shared", false, MAIL));
        NotificationAccountDto ofFirst = accounts.add(Owner.TENANT, plain("First only", true, MAIL));

        actAs(admin, second);
        assertThat(accounts.list(Owner.TENANT).accounts()).extracting(NotificationAccountDto::uid)
                .containsExactly(shared.uid());
        assertThatThrownBy(() -> status(ofFirst, NotificationAccountStatus.ARCHIVED))
                .isInstanceOf(NotFoundException.class);

        Organisation other = organisations.save(new Organisation("Tenant B"));
        Company otherCompany = companies.save(new Company(other, "B1", "Other"));
        AppUser stranger = user("stranger", other, "s@b.example");
        grant(stranger, otherCompany);
        actAs(stranger, otherCompany);
        assertThat(accounts.list(Owner.TENANT).accounts()).isEmpty();
        assertThatThrownBy(() -> accounts.test(Owner.TENANT, shared.uid(), "s@b.example"))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> accounts.list(Owner.PLATFORM)).isInstanceOf(ForbiddenException.class);
    }

    // ---- sending ----

    @Test
    void anApprovalAlertIsEmailedThroughThePlatformAccountByDefault() {
        emailApprovals(false, List.of());
        turnOnPlatform(MAIL);
        raise("APPROVAL_PENDING");

        await(() -> outcomes("EMAIL").equals(List.of("SENT")));
        assertThat(MAIL.messages()).last().asString()
                .contains("From: Tenant A <alerts@orbix.example>").contains("To: admin@a.example");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_deliveries WHERE channel='EMAIL'"
                + " AND account_id IS NOT NULL", Integer.class)).isOne();
    }

    @Test
    void nothingIsEmailedWhenTheBusinessTransactionRollsBack() throws Exception {
        emailApprovals(false, List.of());
        turnOnPlatform(MAIL);
        MAIL.clear();
        tx.executeWithoutResult(s -> {
            raiser.raise(trigger("APPROVAL_PENDING"));
            s.setRollbackOnly();
        });
        Thread.sleep(500);
        assertThat(MAIL.messages()).isEmpty();
    }

    @Test
    void theNextAccountIsTriedOnlyAfterAClearRefusal() {
        emailApprovals(false, List.of());
        turnOn(plain("Main", true, MAIL));
        turnOn(new SaveNotificationAccountRequest(NotificationChannel.EMAIL, "smtp", "Backup", 2, true,
                settings(BACKUP.port(), null), Map.of()));
        useOwn();
        MAIL.clear();
        BACKUP.clear();

        MAIL.behave(Behaviour.REFUSE_RECIPIENT);
        raise("APPROVAL_PENDING");
        await(() -> outcomes("EMAIL").equals(List.of("SENT")));
        assertThat(BACKUP.messages()).hasSize(1);

        MAIL.behave(Behaviour.VANISH_AFTER_DATA);
        raise("APPROVAL_PENDING");
        await(() -> outcomes("EMAIL").equals(List.of("SENT", "FAILED")));
        assertThat(BACKUP.messages()).as("not sent twice").hasSize(1);
    }

    @Test
    void anOwnAccountThatStopsNeverMovesToThePlatformsAccount() {
        emailApprovals(false, List.of());
        turnOnPlatform(BACKUP);
        NotificationAccountDto own = turnOn(plain("Own", true, MAIL));
        useOwn();
        status(own, NotificationAccountStatus.INACTIVE);
        MAIL.clear();
        BACKUP.clear();

        raise("APPROVAL_PENDING");
        assertThat(reasons()).contains("NO_ACCOUNT");
        assertThat(BACKUP.messages()).isEmpty();
        assertThat(outcomes("IN_APP")).containsExactly("SENT");
    }

    @Test
    void offStopsEmailButNotTheAppAndLowStockWaitsForItsSummary() {
        turnOnPlatform(MAIL);
        MAIL.clear();
        jdbc.update("UPDATE notification_types SET default_channels='IN_APP,EMAIL',"
                + " audience_permission='NOTIFICATION.PROVIDER.MANAGE'");
        raise("LOW_STOCK");
        assertThat(reasons()).containsExactly("AWAITING_SUMMARY");

        grant(admin, second);
        accounts.chooseChannel(NotificationChannel.EMAIL, ChannelMode.OFF);
        raise("APPROVAL_PENDING");
        assertThat(reasons()).containsExactly("AWAITING_SUMMARY", "CHANNEL_OFF");
        assertThat(outcomes("IN_APP")).containsExactly("SENT", "SENT");
        assertThat(MAIL.messages()).isEmpty();
    }

    // ---- alert settings ----

    @Test
    void emailGoesOnlyToTheChosenPeople() {
        AppUser asha = user("asha", org, "asha@a.example");
        grant(asha, first);
        emailApprovals(false, List.of(asha.getUid()));
        turnOnPlatform(MAIL);
        MAIL.clear();

        raise("APPROVAL_PENDING");
        await(() -> outcomes("EMAIL").equals(List.of("SENT")));
        assertThat(MAIL.messages()).singleElement().asString().contains("To: asha@a.example");
        assertThat(outcomes("IN_APP")).as("everyone still sees it in the app").hasSize(2);
    }

    @Test
    void aRequiredAlertCannotBeMutedAndIgnoresAnOlderMute() {
        preferences.setPreference(admin.getId(), first.getId(), "APPROVAL_PENDING",
                new SetPreferenceRequest(true, "IN_APP"));
        emailApprovals(true, List.of());
        raise("APPROVAL_PENDING");
        assertThat(outcomes("IN_APP")).containsExactly("SENT");
        assertThatThrownBy(() -> preferences.setPreference(admin.getId(), first.getId(),
                "APPROVAL_PENDING", new SetPreferenceRequest(true, "IN_APP")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void someoneWithoutThePermissionCannotBeChosenAndLowStockCannotBeEmailedYet() {
        AppUser outsider = user("outsider", org, "o@a.example");
        assertThatThrownBy(() -> emailApprovals(false, List.of(outsider.getUid())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> types.saveSettings("LOW_STOCK", first.getId(),
                new SaveAlertSettingsRequest(true, false, List.of(), List.of(), false, null, null), admin.getId()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void subscriptionEmailsUseThePlatformAccount() throws Exception {
        turnOnPlatform(MAIL);
        MAIL.clear();
        platformMailer.send(List.of("owner@a.example"), "Your subscription is due", "Pay soon.");
        assertThat(MAIL.messages()).singleElement().asString().contains("Your subscription is due");
    }

    // ---- SMS through the tenant's own Beem account ----

    @Test
    void anApprovalAlertGoesBySmsOnlyToTheChosenPeople() {
        AppUser asha = user("asha", org, "asha@a.example");
        AppUser noPhone = user("nophone", org, "n@a.example");
        grant(asha, first);
        grant(noPhone, first);
        phone(admin, "0755000111");
        phone(asha, "0712 345 678");
        smsApprovals(asha, noPhone);
        turnOnSms();

        raise("APPROVAL_PENDING");
        await(() -> outcomes("SMS").equals(List.of("SENT")));
        assertThat(BEEM.received()).singleElement().satisfies(r -> assertThat(r.body())
                .contains("255712345678").contains("MYSHOP"));
        assertThat(reasons()).containsExactly("NO_PHONE");
        assertThat(outcomes("IN_APP")).hasSize(3);
        assertThat(outcomes("EMAIL")).isEmpty();
        assertThat(jdbc.queryForObject("SELECT used FROM notification_daily_usage"
                + " WHERE channel='SMS' AND account_owner='OWN'", Integer.class)).isOne();
    }

    @Test
    void smsStaysOffUntilTheTenantTurnsOnItsOwnAccount() {
        phone(admin, "0712345678");
        smsApprovals(admin);
        raise("APPROVAL_PENDING");
        assertThat(reasons()).containsExactly("CHANNEL_OFF");
        grant(admin, second);
        assertThatThrownBy(() -> accounts.chooseChannel(NotificationChannel.SMS, ChannelMode.PLATFORM))
                .as("the platform has no SMS account").isInstanceOf(ConflictException.class);
        assertThat(smsChoice().platformOffered()).isFalse();
        assertThatThrownBy(() -> accounts.chooseChannel(NotificationChannel.SMS, ChannelMode.OWN))
                .isInstanceOf(ConflictException.class);
        assertThat(BEEM.received()).isEmpty();
    }

    @Test
    void ownSmsHasADailyLimitTheTenantCanChangeAndEmailHasNone() {
        phone(admin, "0712345678");
        smsApprovals(admin);
        assertThatThrownBy(() -> accounts.limitOwn(NotificationChannel.SMS, 5))
                .as("shared by every company").isInstanceOf(ForbiddenException.class);
        turnOnSms();
        assertThat(smsChoice().ownDailyLimit()).isEqualTo(200);
        accounts.limitOwn(NotificationChannel.SMS, 1);

        raise("APPROVAL_PENDING");
        await(() -> outcomes("SMS").equals(List.of("SENT")));
        raise("APPROVAL_PENDING");
        await(() -> reasons().equals(List.of("DAILY_LIMIT")));
        assertThat(BEEM.received()).hasSize(1);
        assertThat(outcomes("IN_APP")).containsExactly("SENT", "SENT");
        assertThat(smsChoice().ownSentToday()).isOne();
        List<TenantSending> seen = new java.util.ArrayList<>();
        asRoot(() -> seen.addAll(sending.view(NotificationChannel.SMS, null).tenants()));
        assertThat(seen).filteredOn(t -> t.organisationUid().equals(org.getUid())).singleElement()
                .satisfies(t -> {
                    assertThat(t.ownAccountLimit()).isOne();
                    assertThat(t.own()).isEqualTo(new Count(1, 0, 1));
                });

        accounts.chooseChannel(NotificationChannel.SMS, ChannelMode.OFF);
        accounts.chooseChannel(NotificationChannel.SMS, ChannelMode.OWN);
        assertThat(smsChoice().ownDailyLimit()).as("kept when SMS is turned off and on").isOne();
        accounts.limitOwn(NotificationChannel.SMS, null);
        assertThat(smsChoice().ownDailyLimit()).isEqualTo(200);
        raise("APPROVAL_PENDING");
        await(() -> outcomes("SMS").equals(List.of("SENT", "SENT")));
        assertThatThrownBy(() -> accounts.limitOwn(NotificationChannel.EMAIL, 5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aStopFromTheOperatorAlsoStopsSmsThroughTheTenantsOwnAccount() {
        phone(admin, "0712345678");
        smsApprovals(admin);
        turnOnSms();
        asRoot(() -> sending.stop(NotificationChannel.SMS, null, true, "Fault"));
        raise("APPROVAL_PENDING");
        await(() -> reasons().equals(List.of("PLATFORM_STOPPED")));
        assertThat(BEEM.received()).isEmpty();
    }

    @Test
    void smsNeedsSomebodyChosenAndAnUnclearAnswerIsNotSentAgain() {
        assertThatThrownBy(() -> smsApprovals()).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Choose who");
        phone(admin, "0712345678");
        smsApprovals(admin);
        turnOnSms();
        turnOnBeem("Backup");
        BEEM.clear();
        BEEM.answer(500, "oops");
        raise("APPROVAL_PENDING");
        await(() -> outcomes("SMS").equals(List.of("FAILED")));
        assertThat(BEEM.received()).hasSize(1);
    }

    @Test
    void aBeemTestNeedsAMobileNumberAndItsKeysStaySecret() {
        NotificationAccountDto a = accounts.add(Owner.TENANT, beem("Beem"));
        assertThat(a.toString()).doesNotContain("beem-api-key").doesNotContain("beem-secret-key");
        assertThat(jdbc.queryForObject("SELECT secrets||settings::text FROM notification_accounts",
                String.class)).doesNotContain("beem-api-key").doesNotContain("beem-secret-key");
        assertThatThrownBy(() -> accounts.test(Owner.TENANT, a.uid(), "me@a.example"))
                .isInstanceOf(IllegalArgumentException.class);
        BEEM.answer(400, "{\"code\":111}");
        assertThat(accounts.test(Owner.TENANT, a.uid(), "0712345678").error()).contains("sender name");
    }

    // ---- prepaid SMS through the platform's account (V153) ----

    @Test
    void platformSmsIsPrepaidAndTheTenantIsWarnedOnceWhenItIsLow() {
        phone(admin, "0712345678");
        smsApprovals(admin);
        turnOnPlatform(MAIL);
        usePlatformSms();
        assertThat(smsChoice().credit()).isZero();

        raise("APPROVAL_PENDING");
        await(() -> reasons().equals(List.of("NO_CREDIT")));
        assertThat(BEEM.received()).isEmpty();
        assertThat(tenantRow(NotificationChannel.SMS).platform())
                .as("the place in the day is not used").isEqualTo(new Count(0, 0, 1));

        adjust(3, "Welcome messages");
        jdbc.update("UPDATE notification_credits SET warn_at = 1");
        raise("APPROVAL_PENDING");
        await(() -> outcomes("SMS").equals(List.of("SENT")));
        assertThat(balance()).isEqualTo(2);
        assertThat(MAIL.messages()).isEmpty();
        raise("APPROVAL_PENDING");
        await(() -> MAIL.messages().size() == 1);
        assertThat(MAIL.messages()).singleElement().asString()
                .contains("Your SMS balance is low: 1 left").contains("To: admin@a.example");
        raise("APPROVAL_PENDING");
        await(() -> outcomes("SMS").equals(List.of("SENT", "SENT", "SENT")));
        raise("APPROVAL_PENDING");
        await(() -> reasons().equals(List.of("NO_CREDIT", "NO_CREDIT")));
        assertThat(BEEM.received()).hasSize(3);
        assertThat(balance()).isZero();
        assertThat(MAIL.messages()).as("warned once").hasSize(1);
        assertThat(outcomes("IN_APP")).as("alerts in the app continue").hasSize(5);
        assertThat(tenantRow(NotificationChannel.SMS).credit()).isZero();
    }

    @Test
    void aRefusedSmsIsGivenBackAnUnclearOneIsNotAndOwnAccountsAreNotCharged() {
        phone(admin, "0712345678");
        smsApprovals(admin);
        usePlatformSms();
        adjust(5, "Start");

        BEEM.answer(400, "{\"code\":111}");
        raise("APPROVAL_PENDING");
        await(() -> tenantRow(NotificationChannel.SMS).platform().equals(new Count(0, 1, 0)));
        assertThat(balance()).isEqualTo(5);
        BEEM.answer(500, "oops");
        raise("APPROVAL_PENDING");
        await(() -> outcomes("SMS").equals(List.of("FAILED", "FAILED")));
        assertThat(balance()).as("it may have been sent").isEqualTo(4);

        BEEM.clear();
        turnOnSms();
        raise("APPROVAL_PENDING");
        await(() -> outcomes("SMS").equals(List.of("FAILED", "FAILED", "SENT")));
        assertThat(balance()).isEqualTo(4);
    }

    @Test
    void manySendersAtOnceNeverSpendMoreThanTheBalanceAndTheDailyLimitCostsNothing() throws Exception {
        adjust(5, "Start");
        Long id = org.getId();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            for (int i = 0; i < 40; i++) {
                pool.submit(() -> limits.take(id, NotificationChannel.SMS, true));
            }
        }
        assertThat(balance()).isZero();
        assertThat(tenantRow(NotificationChannel.SMS).platform()).isEqualTo(new Count(5, 0, 35));

        adjust(5, "More");
        asRoot(() -> sending.limit(NotificationChannel.SMS, org.getUid(), 6));
        limits.take(id, NotificationChannel.SMS, true);
        assertThat(limits.take(id, NotificationChannel.SMS, true).blocked()).hasToString("DAILY_LIMIT");
        assertThat(balance()).isEqualTo(4);
    }

    @Test
    void onlyTheOperatorCorrectsABalanceAndNeverBelowZero() {
        var three = new com.erp.modules.notifications.domain.dto.AdjustSmsCreditRequest(3, "x");
        assertThatThrownBy(() -> smsCredit.adjust(org.getUid(), three))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> smsCredit.of(org.getUid())).isInstanceOf(ForbiddenException.class);
        adjust(3, "Goodwill");
        assertThatThrownBy(() -> adjust(-4, "Too many")).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> adjust(0, "Nothing")).isInstanceOf(IllegalArgumentException.class);
        adjust(-1, "Correction");
        assertThat(balance()).isEqualTo(2);
        assertThat(smsCredit.mine().moves()).as("the operator's own words").isEmpty();
        asRoot(() -> assertThat(smsCredit.of(org.getUid()).moves())
                .extracting(m -> m.messages() + " " + m.reason() + " " + m.createdBy())
                .containsExactly("-1 Correction admin", "3 Goodwill admin"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action="
                + "'NOTIFICATION.CREDIT.ADJUST'", Integer.class)).isEqualTo(2);
        assertThat(catalog.planFor(org.getId()).tables())
                .filteredOn(t -> t.name().equals("notification_credit_moves")).singleElement()
                .satisfies(t -> assertThat(t.redactedColumns()).containsExactly("reason"));
    }

    // ---- the platform operator's controls (V149) ----

    @Test
    void theDailyLimitHoldsBackTheNextEmailButNotTheAppAndOwnAccountsAreFree() {
        emailApprovals(false, List.of());
        turnOnPlatform(MAIL);
        asRoot(() -> sending.limit(NotificationChannel.EMAIL, null, 5));
        asRoot(() -> sending.limit(NotificationChannel.EMAIL, org.getUid(), 1));

        raise("APPROVAL_PENDING");
        await(() -> outcomes("EMAIL").equals(List.of("SENT")));
        raise("APPROVAL_PENDING");
        await(() -> reasons().equals(List.of("DAILY_LIMIT")));
        assertThat(MAIL.messages()).hasSize(1);
        assertThat(outcomes("IN_APP")).containsExactly("SENT", "SENT");
        var row = tenantRow();
        assertThat(row.platform()).isEqualTo(new Count(1, 0, 1));
        assertThat(row.dailyLimit()).isOne();
        assertThat(row.last30Days()).isOne();

        turnOn(plain("Own", true, BACKUP));
        useOwn();
        BACKUP.clear();
        raise("APPROVAL_PENDING");
        await(() -> BACKUP.messages().size() == 1);
        await(() -> tenantRow().own().equals(new Count(1, 0, 0)));

        asRoot(() -> sending.limit(NotificationChannel.EMAIL, org.getUid(), null));
        assertThat(tenantRow().dailyLimit()).as("back to the default").isEqualTo(5);
    }

    @Test
    void aClearRefusalGivesThePlaceBackButAnUnknownOutcomeDoesNot() {
        emailApprovals(false, List.of());
        turnOnPlatform(MAIL);
        MAIL.behave(Behaviour.REFUSE_RECIPIENT);
        raise("APPROVAL_PENDING");
        await(() -> tenantRow().platform().equals(new Count(0, 1, 0)));
        MAIL.behave(Behaviour.VANISH_AFTER_DATA);
        raise("APPROVAL_PENDING");
        await(() -> outcomes("EMAIL").equals(List.of("FAILED", "FAILED")));
        assertThat(tenantRow().platform()).isEqualTo(new Count(1, 1, 0));
    }

    @Test
    void stoppingATenantBlocksThePlatformsAccountsOnly() {
        emailApprovals(false, List.of());
        turnOnPlatform(MAIL);
        asRoot(() -> sending.stop(NotificationChannel.EMAIL, org.getUid(), true, "Too many bounces"));
        assertThat(accounts.list(Owner.TENANT).channels())
                .filteredOn(c -> c.channel() == NotificationChannel.EMAIL).singleElement()
                .satisfies(c -> assertThat(c.platformReady()).isFalse());
        raise("APPROVAL_PENDING");
        await(() -> reasons().equals(List.of("PLATFORM_STOPPED")));
        assertThat(MAIL.messages()).isEmpty();
        assertThat(platformMailer.available()).as("the operator's own notices go on").isTrue();

        turnOn(plain("Own", true, BACKUP));
        useOwn();
        raise("APPROVAL_PENDING");
        await(() -> outcomes("EMAIL").equals(List.of("SENT")));

        asRoot(() -> sending.limit(NotificationChannel.EMAIL, org.getUid(), 50));
        assertThat(tenantRow().stopped()).as("a new limit does not lift the stop").isTrue();
        assertThat(catalog.planFor(org.getId()).tables())
                .filteredOn(t -> t.name().equals("notification_platform_limits")).singleElement()
                .satisfies(t -> assertThat(t.redactedColumns()).containsExactly("stop_reason"));
    }

    @Test
    void stoppingEverythingAlsoStopsOwnAccountsAndSubscriptionNotices() {
        emailApprovals(false, List.of());
        turnOnPlatform(MAIL);
        NotificationAccountDto own = turnOn(plain("Own", true, BACKUP));
        useOwn();
        BACKUP.clear();
        asRoot(() -> sending.stop(NotificationChannel.EMAIL, null, true, "Runaway alerts"));

        raise("APPROVAL_PENDING");
        await(() -> reasons().equals(List.of("PLATFORM_STOPPED")));
        assertThat(platformMailer.available()).isFalse();
        assertThatThrownBy(() -> accounts.test(Owner.TENANT, own.uid(), "me@a.example"))
                .isInstanceOf(ConflictException.class);
        assertThat(MAIL.messages()).isEmpty();
        assertThat(BACKUP.messages()).isEmpty();
        assertThat(outcomes("IN_APP")).containsExactly("SENT");

        asRoot(() -> sending.stop(NotificationChannel.EMAIL, null, false, null));
        raise("APPROVAL_PENDING");
        await(() -> outcomes("EMAIL").equals(List.of("SENT")));
        assertThat(jdbc.queryForList("SELECT action FROM audit_logs WHERE action LIKE"
                + " 'NOTIFICATION.PLATFORM.%' ORDER BY id", String.class))
                .containsExactly("NOTIFICATION.PLATFORM.STOP", "NOTIFICATION.PLATFORM.RESUME");
    }

    @Test
    void manySendersAtOnceNeverPassTheLimit() throws Exception {
        asRoot(() -> sending.limit(NotificationChannel.EMAIL, null, 10));
        Long id = org.getId();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            for (int i = 0; i < 60; i++) {
                pool.submit(() -> limits.take(id, NotificationChannel.EMAIL, true));
            }
        }
        assertThat(tenantRow().platform()).isEqualTo(new Count(10, 0, 50));
    }

    @Test
    void onlyThePlatformOperatorMayUseTheControlsAndAStopNeedsAReason() {
        String uid = org.getUid();
        assertThatThrownBy(() -> sending.view(NotificationChannel.EMAIL, null))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> sending.stop(NotificationChannel.EMAIL, uid, false, null))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> sending.limit(NotificationChannel.EMAIL, uid, 9999))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> asRoot(() -> sending.stop(NotificationChannel.EMAIL, uid, true, " ")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> asRoot(() -> sending.view(NotificationChannel.WHATSAPP, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- helpers ----

    private void asRoot(Runnable action) {
        RequestContext.Principal before = RequestContext.get();
        RequestContext.set(new RequestContext.Principal(admin.getId(), "root", true, first.getId(),
                null, null, org.getId()));
        try {
            action.run();
        } finally {
            RequestContext.set(before);
        }
    }

    private int balance() {
        return smsCredit.mine().balance();
    }

    private void adjust(int messages, String reason) {
        asRoot(() -> smsCredit.adjust(org.getUid(),
                new com.erp.modules.notifications.domain.dto.AdjustSmsCreditRequest(messages, reason)));
    }

    /** The platform's own Beem account, chosen by the tenant. */
    private void usePlatformSms() {
        asRoot(() -> {
            NotificationAccountDto a = accounts.add(Owner.PLATFORM, new SaveNotificationAccountRequest(
                    NotificationChannel.SMS, "beem", "Orbix SMS", 1, false, Map.of("senderId", "ORBIX"),
                    Map.of("apiKey", "beem-api-key", "secretKey", "beem-secret-key")));
            assertThat(accounts.test(Owner.PLATFORM, a.uid(), "0712345678").accepted()).isTrue();
            accounts.changeStatus(Owner.PLATFORM, a.uid(), NotificationAccountStatus.ACTIVE);
        });
        grant(admin, second);
        assertThat(smsChoice().platformOffered()).isTrue();
        accounts.chooseChannel(NotificationChannel.SMS, ChannelMode.PLATFORM);
        BEEM.clear();
    }

    private TenantSending tenantRow() {
        return tenantRow(NotificationChannel.EMAIL);
    }

    private TenantSending tenantRow(NotificationChannel channel) {
        List<TenantSending> found = new java.util.ArrayList<>();
        asRoot(() -> sending.view(channel, null).tenants().stream()
                .filter(t -> t.organisationUid().equals(org.getUid())).forEach(found::add));
        return found.getFirst();
    }

    private static Map<String, String> settings(int port, String username) {
        Map<String, String> s = new java.util.HashMap<>(Map.of("host", "127.0.0.1",
                "port", String.valueOf(port), "from", "alerts@orbix.example"));
        if (username != null) {
            s.put("username", username);
        }
        return s;
    }

    private static SaveNotificationAccountRequest request(String name, boolean companyOnly, int port,
                                                          String username, String password) {
        return new SaveNotificationAccountRequest(NotificationChannel.EMAIL, "smtp", name, 1, companyOnly,
                settings(port, username), password == null ? Map.of() : Map.of("password", password));
    }

    private static SaveNotificationAccountRequest plain(String name, boolean companyOnly, FakeSmtpServer server) {
        return request(name, companyOnly, server.port(), null, null);
    }

    private NotificationAccountDto status(NotificationAccountDto a, NotificationAccountStatus status) {
        return accounts.changeStatus(Owner.TENANT, a.uid(), status);
    }

    private NotificationAccountDto turnOn(SaveNotificationAccountRequest request) {
        NotificationAccountDto a = accounts.add(Owner.TENANT, request);
        assertThat(accounts.test(Owner.TENANT, a.uid(), "me@a.example").accepted()).isTrue();
        return status(a, NotificationAccountStatus.ACTIVE);
    }

    private void turnOnPlatform(FakeSmtpServer server) {
        RequestContext.Principal before = RequestContext.get();
        RequestContext.set(new RequestContext.Principal(admin.getId(), "root", true, first.getId(), null, null,
                org.getId()));
        NotificationAccountDto a = accounts.add(Owner.PLATFORM, plain("Orbix", false, server));
        accounts.test(Owner.PLATFORM, a.uid(), "ops@orbix.example");
        accounts.changeStatus(Owner.PLATFORM, a.uid(), NotificationAccountStatus.ACTIVE);
        RequestContext.set(before);
        server.clear();
    }

    private void useOwn() {
        grant(admin, second);
        accounts.chooseChannel(NotificationChannel.EMAIL, ChannelMode.OWN);
    }

    private void emailApprovals(boolean required, List<String> userUids) {
        jdbc.update("UPDATE notification_types SET audience_permission='NOTIFICATION.PROVIDER.MANAGE'"
                + " WHERE type_key='APPROVAL_PENDING'");
        types.saveSettings("APPROVAL_PENDING", first.getId(),
                new SaveAlertSettingsRequest(true, required, List.of(), userUids, null, null, null), admin.getId());
    }

    private void phone(AppUser user, String phone) {
        jdbc.update("UPDATE app_users SET phone=? WHERE id=?", phone, user.getId());
    }

    private void smsApprovals(AppUser... people) {
        jdbc.update("UPDATE notification_types SET audience_permission='NOTIFICATION.PROVIDER.MANAGE'"
                + " WHERE type_key='APPROVAL_PENDING'");
        types.saveSettings("APPROVAL_PENDING", first.getId(), new SaveAlertSettingsRequest(false, false,
                null, null, true, List.of(), java.util.Arrays.stream(people).map(AppUser::getUid).toList()),
                admin.getId());
    }

    private static SaveNotificationAccountRequest beem(String name) {
        return new SaveNotificationAccountRequest(NotificationChannel.SMS, "beem", name, 1, true,
                Map.of("senderId", "MYSHOP"),
                Map.of("apiKey", "beem-api-key", "secretKey", "beem-secret-key"));
    }

    private void turnOnBeem(String name) {
        NotificationAccountDto a = accounts.add(Owner.TENANT, beem(name));
        assertThat(accounts.test(Owner.TENANT, a.uid(), "0712345678").accepted()).isTrue();
        status(a, NotificationAccountStatus.ACTIVE);
    }

    private com.erp.modules.notifications.domain.dto.NotificationAccountsDto.ChannelChoice smsChoice() {
        return accounts.list(Owner.TENANT).channels().stream()
                .filter(c -> c.channel() == NotificationChannel.SMS).findFirst().orElseThrow();
    }

    private void turnOnSms() {
        turnOnBeem("Beem");
        if (!accounts.list(Owner.TENANT).canManageTenant()) {
            grant(admin, second);
        }
        accounts.chooseChannel(NotificationChannel.SMS, ChannelMode.OWN);
        BEEM.clear();
    }

    private NotificationTrigger trigger(String typeKey) {
        return new NotificationTrigger(first.getId(), null, typeKey, null, "TEST", "SRC-1",
                Map.of("documentType", "Order", "documentUid", "PO-1"), "trigger-" + (++triggers));
    }

    private void raise(String typeKey) {
        tx.executeWithoutResult(s -> raiser.raise(trigger(typeKey)));
    }

    private List<String> outcomes(String channel) {
        return jdbc.queryForList("SELECT outcome FROM notification_deliveries WHERE channel=? AND"
                + " outcome<>'SUPPRESSED' ORDER BY id", String.class, channel);
    }

    private List<String> reasons() {
        return jdbc.queryForList("SELECT suppression_reason FROM notification_deliveries"
                + " WHERE outcome='SUPPRESSED' ORDER BY id", String.class);
    }

    private static void await(BooleanSupplier done) {
        Instant end = Instant.now().plus(Duration.ofSeconds(10));
        while (!done.getAsBoolean()) {
            assertThat(Instant.now()).as("timed out waiting for the email").isBefore(end);
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private AppUser user(String name, Organisation organisation, String email) {
        AppUser u = new AppUser(name, "$HASHED$", name);
        u.setOrganisationId(organisation.getId());
        u.setEmail(email);
        return users.save(u);
    }

    private void grant(AppUser user, Company company) {
        jdbc.update("INSERT INTO user_role (uid, user_id, role_id, company_id, granted_by, version)"
                        + " SELECT ?, ?, id, ?, ?, 0 FROM roles WHERE code='ORG_ADMIN'",
                "UR" + user.getId() + "-" + company.getId(), user.getId(), company.getId(), user.getId());
    }

    private static void actAs(AppUser user, Company company) {
        RequestContext.set(new RequestContext.Principal(user.getId(), user.getUsername(), false,
                company.getId(), null, null, user.getOrganisationId()));
    }
}
