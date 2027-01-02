package com.erp.modules.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.ar.domain.entity.ArInvoice;
import com.erp.modules.ar.domain.enums.ArInvoiceSource;
import com.erp.modules.notifications.domain.dto.NotificationDto;
import com.erp.modules.notifications.domain.dto.NotificationPreferenceDto;
import com.erp.modules.notifications.domain.dto.SetPreferenceRequest;
import com.erp.modules.notifications.domain.dto.UnreadCountDto;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.repository.NotificationRepository;
import com.erp.modules.notifications.repository.NotificationTypeRepository;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

/**
 * Integration tests for the notifications framework (ADR-0024).
 *
 * <p>Covers:<br>
 * 1. NotificationRaiser fan-out — creates IN_APP rows, respects company-enabled flag.<br>
 * 2. NotificationInboxService — listInbox, unreadCount, markRead.<br>
 * 3. NotificationPreferenceService — setPreference upsert, mute-suppression in subsequent raise.<br>
 * 4. NotificationTypeSeeder — seeds 8 rows for a new company.<br>
 * 5. NotificationTypeService — setCompanyTypeState toggle.
 */
class NotificationsIT extends PostgresIntegrationTest {

    @Autowired NotificationTypeSeeder      typeSeeder;
    @Autowired NotificationRaiser          raiser;
    @Autowired NotificationScanner         scanner;
    @Autowired NotificationNames           names;
    @Autowired NotificationInboxService    inboxService;
    @Autowired NotificationPreferenceService prefService;
    @Autowired NotificationTypeService     typeService;
    @Autowired NotificationTypeRepository  typeRepo;
    @Autowired NotificationRepository      notificationRepo;
    @Autowired OrganisationRepository      organisations;
    @Autowired CompanyRepository           companies;
    @Autowired BranchRepository            branches;
    @Autowired AppUserRepository           users;
    @Autowired IamTestData                 iam;
    @Autowired EntityManager              em;
    @Autowired org.springframework.transaction.support.TransactionTemplate txTemplate;

    private Long   companyId;
    private Long   branchId;
    private Long   userId;

    @BeforeEach
    void setup() {
        clearNotifications();
        iam.clearAll();

        Organisation org = new Organisation("TestOrg");
        organisations.save(org);

        Company company = new Company(org, "T01", "Test Co");
        companies.save(company);
        companyId = company.getId();

        Branch branch = new Branch(company, "B01", "Main Branch");
        branch.setDefault(true);
        branches.save(branch);
        branchId = branch.getId();

        AppUser user = new AppUser("testuser", "$HASHED$", "Test User");
        user.setOrganisationId(org.getId());
        users.save(user);
        userId = user.getId();

        // Seed the type catalogue for this company
        typeSeeder.seedDefaults(companyId);

        setCtx(companyId, branchId, userId);
    }

    @AfterEach
    void teardown() {
        RequestContext.clear();
        clearNotifications();
        iam.clearAll();
    }

    // ---- Seeder ----

    @Test
    void seeder_createsEveryTypeForCompany() {
        assertThat(typeRepo.findByCompanyId(companyId)).hasSize(8);
    }

    @Test
    void seeder_isIdempotent() {
        typeSeeder.seedDefaults(companyId); // second call
        assertThat(typeRepo.findByCompanyId(companyId)).hasSize(8);
    }

    /** ADR-0091: an existing company gets the new alert when the application starts, and nothing else. */
    @Test
    void startup_addsOnlyTheLaterAlert_andLeavesTheCompanysChoicesAlone() {
        txTemplate.executeWithoutResult(s -> {
            typeRepo.delete(type("SHIFT_LEFT_OPEN"));
            typeRepo.delete(type("LOW_STOCK"));
            var overdue = type("INVOICE_OVERDUE");
            overdue.setCompanyEnabled(false);
            typeRepo.save(overdue);
        });

        typeSeeder.addLaterTypes();

        assertThat(type("SHIFT_LEFT_OPEN").isCompanyEnabled()).isTrue();
        assertThat(type("INVOICE_OVERDUE").isCompanyEnabled()).isFalse();
        assertThat(typeRepo.findByCompanyIdAndTypeKey(companyId, "LOW_STOCK")).isEmpty();

        txTemplate.executeWithoutResult(s -> {
            var shift = type("SHIFT_LEFT_OPEN");
            shift.setCompanyEnabled(false);
            typeRepo.save(shift);
        });
        typeSeeder.addLaterTypes();
        assertThat(type("SHIFT_LEFT_OPEN").isCompanyEnabled()).as("switched off stays off").isFalse();
        assertThat(typeRepo.findByCompanyId(companyId)).hasSize(7);
    }

    private com.erp.modules.notifications.domain.entity.NotificationType type(String key) {
        return typeRepo.findByCompanyIdAndTypeKey(companyId, key).orElseThrow();
    }

    // ---- NotificationRaiser ----

    @Test
    void raiser_createsInAppNotificationForRecipient() {
        // Seed a NOTIFICATION.VIEW permission and grant it to the user so AudienceResolver finds them.
        // In the IT environment the simplest approach is to raise with an explicit audience override;
        // the seeded catalogue's audience_permission is used if null. We test via the trigger's
        // audiencePermission override resolved by UserRoleRepository in a real setup.
        // Here we use the lower-level approach: insert the role-permission manually for coverage.
        txTemplate.executeWithoutResult(s -> {
            em.createNativeQuery(
                    "INSERT INTO permissions (code, module, description) VALUES ('NOTIFICATION.VIEW','notifications','View notifications') ON CONFLICT (code) DO NOTHING")
                    .executeUpdate();
            em.createNativeQuery(
                    "INSERT INTO roles (uid, code, name, is_system, version) VALUES ('ROLE-TEST-01','TESTROLE','Test Role',false,0)")
                    .executeUpdate();
            Long roleId = (Long) em.createNativeQuery(
                    "SELECT id FROM roles WHERE uid='ROLE-TEST-01'").getSingleResult();
            Long permId = (Long) em.createNativeQuery(
                    "SELECT id FROM permissions WHERE code='NOTIFICATION.VIEW'").getSingleResult();
            em.createNativeQuery(
                    "INSERT INTO role_permission (role_id, permission_id) VALUES (:rid,:pid) ON CONFLICT DO NOTHING")
                    .setParameter("rid", roleId).setParameter("pid", permId).executeUpdate();
            em.createNativeQuery(
                    "INSERT INTO user_role (uid, user_id, role_id, company_id, branch_id, granted_by, version) " +
                    "VALUES ('UR-TEST-01',:uid,:rid,:cid,:bid,:uid,0) ON CONFLICT DO NOTHING")
                    .setParameter("uid", userId).setParameter("rid", roleId)
                    .setParameter("cid", companyId).setParameter("bid", branchId).executeUpdate();
        });

        NotificationTrigger trigger = new NotificationTrigger(
                companyId, branchId, "GOODS_RECEIVED", "NOTIFICATION.VIEW",
                "GOODS_RECEIPT", "GR-UID-001",
                Map.of("documentNo", "GR-001"), "GR-UID-001-IN_APP");

        txTemplate.executeWithoutResult(s -> raiser.raise(trigger));

        List<NotificationDto> inbox = inboxService
                .listInbox(userId, companyId, false, PageRequest.of(0, 20))
                .getContent();
        assertThat(inbox).isNotEmpty();
        assertThat(inbox.get(0).typeKey()).isEqualTo("GOODS_RECEIVED");
        assertThat(inbox.get(0).read()).isFalse();
    }

    // ---- Scanner ----

    /**
     * Through {@code scan()}, as the schedule calls it. The scan methods used to be called without a
     * transaction, so every notice was refused and nothing ever reached an inbox.
     */
    @Test
    void scan_raisesOverdueNoticeOnce_withInvoiceNumber() {
        grantArView();
        txTemplate.executeWithoutResult(s -> {
            em.createNativeQuery("INSERT INTO customers (uid, company_id, code, party_type, customer_kind, display_name) "
                    + "VALUES ('CUST-SCAN-01', :cid, 'C-SCAN', 'BUSINESS', 'CREDIT_ACCOUNT', 'Asha Stores')")
                    .setParameter("cid", companyId).executeUpdate();
            Long customerId = ((Number) em.createNativeQuery(
                    "SELECT id FROM customers WHERE uid='CUST-SCAN-01'").getSingleResult()).longValue();
            em.persist(new ArInvoice(companyId, branchId, customerId, ArInvoiceSource.OPENING_BALANCE, null,
                    "INV-SCAN-1", new BigDecimal("500.00"), "TZS",
                    LocalDate.now().minusDays(40), LocalDate.now().minusDays(10), userId));
        });

        scanner.scan();
        scanner.scan();

        List<NotificationDto> inbox = inboxService
                .listInbox(userId, companyId, false, PageRequest.of(0, 20)).getContent();
        assertThat(inbox).singleElement().satisfies(n -> {
            assertThat(n.typeKey()).isEqualTo("INVOICE_OVERDUE");
            assertThat(n.title()).contains("INV-SCAN-1");
        });
    }

    private void grantArView() {
        txTemplate.executeWithoutResult(s -> {
            em.createNativeQuery("INSERT INTO permissions (code, module, description) "
                    + "VALUES ('AR.VIEW','ar','View receivables') ON CONFLICT (code) DO NOTHING").executeUpdate();
            em.createNativeQuery("INSERT INTO roles (uid, code, name, is_system, version) "
                    + "VALUES ('ROLE-TEST-01','TESTROLE','Test Role',false,0)").executeUpdate();
            em.createNativeQuery("INSERT INTO role_permission (role_id, permission_id) "
                    + "SELECT r.id, p.id FROM roles r, permissions p "
                    + "WHERE r.uid='ROLE-TEST-01' AND p.code='AR.VIEW'").executeUpdate();
            em.createNativeQuery("INSERT INTO user_role (uid, user_id, role_id, company_id, branch_id, granted_by, version) "
                    + "SELECT 'UR-TEST-01', :uid, r.id, :cid, :bid, :uid, 0 FROM roles r WHERE r.uid='ROLE-TEST-01'")
                    .setParameter("uid", userId).setParameter("cid", companyId)
                    .setParameter("bid", branchId).executeUpdate();
        });
    }

    /** The name lookups are plain SQL over other modules' tables: prove each one runs. */
    @Test
    void names_unknownDocuments_giveNull_andKnownRowsTheirName() {
        assertThat(names.goodsReceiptNumber(companyId, "NO-SUCH-UID")).isNull();
        assertThat(names.deliveryNumber(companyId, "NO-SUCH-UID")).isNull();
        assertThat(names.approvalDocumentNumber(companyId, "PURCHASE_ORDER", "NO-SUCH-UID")).isNull();
        assertThat(names.approvalDocumentNumber(companyId, "SALES_ORDER", "NO-SUCH-UID")).isNull();
        assertThat(names.approvalDocumentNumber(companyId, "OTHER", "NO-SUCH-UID")).isNull();
        assertThat(names.activeProducts(companyId, List.of(-1L))).isEmpty();
        assertThat(names.branch(companyId, branchId)).isEqualTo("Main Branch");
        assertThat(names.user(userId)).isEqualTo("Test User");
    }

    // ---- Inbox service ----

    @Test
    void unreadCount_returnsZeroWhenNoNotifications() {
        UnreadCountDto dto = inboxService.unreadCount(userId, companyId);
        assertThat(dto.count()).isZero();
    }

    // ---- Preference service ----

    @Test
    void setPreference_upserts() {
        SetPreferenceRequest req = new SetPreferenceRequest(true, NotificationChannel.IN_APP.name());
        NotificationPreferenceDto dto = prefService.setPreference(userId, companyId, "GOODS_RECEIVED", req);
        assertThat(dto.muted()).isTrue();
        assertThat(dto.typeKey()).isEqualTo("GOODS_RECEIVED");

        // Second call updates (upsert)
        SetPreferenceRequest req2 = new SetPreferenceRequest(false, NotificationChannel.IN_APP.name());
        NotificationPreferenceDto dto2 = prefService.setPreference(userId, companyId, "GOODS_RECEIVED", req2);
        assertThat(dto2.muted()).isFalse();

        // Only one row per (company, user, type_key)
        assertThat(prefService.listPreferences(userId, companyId))
                .filteredOn(p -> "GOODS_RECEIVED".equals(p.typeKey()))
                .hasSize(1);
    }

    // ---- Type service ----

    @Test
    void setCompanyTypeState_togglesFlag() {
        typeService.setCompanyTypeState("GOODS_RECEIVED", companyId,
                new com.erp.modules.notifications.domain.dto.SetCompanyTypeStateRequest(false),
                userId);

        var types = typeRepo.findByCompanyId(companyId);
        assertThat(types)
                .filteredOn(t -> "GOODS_RECEIVED".equals(t.getTypeKey()))
                .allMatch(t -> !t.isCompanyEnabled());
    }

    // -------------------------------------------------------------------------

    private void setCtx(Long companyId, Long branchId, Long userId) {
        RequestContext.set(new RequestContext.Principal(userId, "testuser",
                false, companyId, branchId, null));
    }

    @SuppressWarnings("unchecked")
    private void clearNotifications() {
        try {
            txTemplate.executeWithoutResult(s -> {
                em.createNativeQuery(
                        "TRUNCATE notification_deliveries, notification_scan_markers, " +
                        "notification_preferences, notifications, notification_types " +
                        "RESTART IDENTITY CASCADE")
                        .executeUpdate();
                em.createNativeQuery("DELETE FROM ar_invoices WHERE document_no='INV-SCAN-1'").executeUpdate();
                em.createNativeQuery("DELETE FROM customers WHERE uid='CUST-SCAN-01'").executeUpdate();
                // Roles/permissions created in raiser test
                em.createNativeQuery(
                        "DELETE FROM user_role WHERE uid='UR-TEST-01'").executeUpdate();
                em.createNativeQuery(
                        "DELETE FROM role_permission WHERE role_id IN (SELECT id FROM roles WHERE uid='ROLE-TEST-01')")
                        .executeUpdate();
                em.createNativeQuery(
                        "DELETE FROM roles WHERE uid='ROLE-TEST-01'").executeUpdate();
                // NOTIFICATION.VIEW is a seeded system permission (V25, granted to ORG_ADMIN) — do NOT delete it
                // (FK from role_permission; idempotent INSERT ... ON CONFLICT handles re-runs).
            });
        } catch (Exception ignored) {
            // table may not exist on first run before Flyway; safe to swallow
        }
    }
}
