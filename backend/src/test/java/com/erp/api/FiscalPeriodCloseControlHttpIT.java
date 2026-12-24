package com.erp.api;

import static com.erp.support.TenantFixtures.inOrganisation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erp.modules.gl.domain.entity.FiscalPeriod;
import com.erp.modules.gl.domain.enums.PeriodStatus;
import com.erp.modules.gl.repository.FiscalPeriodRepository;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.iam.domain.dto.GrantRoleRequest;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.Permission;
import com.erp.modules.iam.domain.entity.Role;
import com.erp.modules.iam.domain.entity.UserBranch;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.PermissionRepository;
import com.erp.modules.iam.repository.RoleRepository;
import com.erp.modules.iam.repository.UserBranchRepository;
import com.erp.modules.iam.service.UserRoleService;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.jwt.JwtService;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * G-32 period-close controls, end to end through the real filter chain (owner ruling 2026-12-23):
 * <ol>
 *   <li>a period whose close-check has warnings is refused; "Close anyway" needs a reason; with
 *       one it closes, and the override, the reason and the warnings are audited;</li>
 *   <li>a closed period cannot be reopened by one person: the closer alone, the closer as the
 *       second person, and a second person without the reopen permission are all refused; a
 *       different authorised second person succeeds and both people are audited;</li>
 *   <li>root may reopen without a second person, audited as such.</li>
 * </ol>
 * The closers and approvers are non-root users holding GL.PERIOD.CLOSE through an ordinary role.
 */
@AutoConfigureMockMvc
class FiscalPeriodCloseControlHttpIT extends PostgresIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private IamTestData testData;
    @Autowired private PermissionResolver permissionResolver;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private RoleRepository roles;
    @Autowired private PermissionRepository permissions;
    @Autowired private UserBranchRepository userBranches;
    @Autowired private UserRoleService userRoleService;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private FiscalCalendarService fiscalCalendarService;
    @Autowired private FiscalPeriodRepository fiscalPeriods;
    @Autowired private JdbcTemplate jdbc;

    private static final String PASS = "G32CloseH1!z";

    private Company company;
    private Branch branch;
    private AppUser root;
    private AppUser closer;
    private AppUser approver;
    private AppUser clerk;
    private String periodUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        permissionResolver.invalidate();

        Organisation org = organisations.save(new Organisation("G32 Close Org"));
        company = companies.save(new Company(org, "G32CL", "G32 Close Co"));
        branch = new Branch(company, "G32CL1", "G32 HQ");
        branch.setDefault(true);
        branch = branches.save(branch);

        root = new AppUser("g32_root", passwordEncoder.encode(PASS), "G32 Root");
        root.setRoot(true);
        root = users.save(inOrganisation(root, org.getId()));
        assignBranch(root);
        closer = user(org, "g32_closer", "Carol Closer");
        approver = user(org, "g32_approver", "Abel Approver");
        clerk = user(org, "g32_clerk", "Clara Clerk");

        Role periodCloser = role("G32_PERIOD_CLOSER", "GL.PERIOD.CLOSE", "GL.VIEW");
        Role viewer = role("G32_GL_VIEWER", "GL.VIEW");
        grant(closer, periodCloser);
        grant(approver, periodCloser);
        grant(clerk, viewer);

        fiscalCalendarService.seedCurrentYear(company.getId());
        periodUid = fiscalPeriods.findByCompanyIdOrderByStartDateAsc(company.getId()).get(0).getUid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // -------------------------------------------------------------------------
    // 1. Close is blocked by warnings unless "Close anyway" + reason
    // -------------------------------------------------------------------------

    @Test
    void closeWithWarnings_isRefused_closeAnywayNeedsAReason_andTheOverrideIsAudited() throws Exception {
        failedBackgroundUpdate();

        close(closer, "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0]", containsString("cannot be closed yet")))
                .andExpect(jsonPath("$.errors[0]", containsString("Close anyway")));
        close(closer, null).andExpect(status().isConflict());
        close(closer, "{\"closeAnyway\":true,\"reason\":\"  \"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0]", containsString("give a reason")));
        close(closer, "{\"closeAnyway\":true,\"reason\":\"" + "x".repeat(501) + "\"}")
                .andExpect(status().isBadRequest());
        assertThat(periodStatus(periodUid)).isEqualTo(PeriodStatus.OPEN);

        close(closer, "{\"closeAnyway\":true,\"reason\":\"Year-end audit sign-off; outbox fix tracked.\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"));

        FiscalPeriod closed = fiscalPeriods.findByUid(periodUid).orElseThrow();
        assertThat(closed.getClosedBy()).isEqualTo(closer.getId());
        String detail = jdbc.queryForObject("""
                SELECT detail::text FROM audit_logs
                WHERE action = 'GL.PERIOD.CLOSE' AND target_uid = ? AND actor_user_id = ?""",
                String.class, periodUid, closer.getId());
        assertThat(detail)
                .contains("\"closedDespiteWarnings\": true")
                .contains("Year-end audit sign-off")
                .contains("background update");
    }

    @Test
    void aCleanPeriod_closesWithoutAnOverride() throws Exception {
        close(closer, null).andExpect(status().isOk());
        assertThat(periodStatus(periodUid)).isEqualTo(PeriodStatus.CLOSED);
    }

    // -------------------------------------------------------------------------
    // 2. Reopen needs a second person who did not close the period
    // -------------------------------------------------------------------------

    @Test
    void theCloserAlone_cannotReopen_norWithTheirOwnPassword() throws Exception {
        close(closer, null).andExpect(status().isOk());

        reopen(closer, "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0]", containsString("needs a second person")));
        reopen(closer, null).andExpect(status().isConflict());
        reopen(closer, approverBody("g32_closer"))
                .andExpect(status().isConflict());
        assertThat(periodStatus(periodUid)).isEqualTo(PeriodStatus.CLOSED);

        Integer refusals = jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs
                WHERE action = 'GL.PERIOD.REOPEN_REFUSED' AND target_uid = ?""",
                Integer.class, periodUid);
        assertThat(refusals).as("refusals survive the rolled-back reopen").isEqualTo(3);
    }

    @Test
    void theCloser_cannotBeTheSecondPerson_forSomeoneElsesReopen() throws Exception {
        close(closer, null).andExpect(status().isOk());

        reopen(approver, approverBody("g32_closer"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0]",
                        containsString("person who closed this period cannot be the second person")));
        assertThat(periodStatus(periodUid)).isEqualTo(PeriodStatus.CLOSED);
    }

    @Test
    void aSecondPersonWithoutTheReopenPermission_orAWrongPassword_isRefused() throws Exception {
        close(closer, null).andExpect(status().isOk());

        reopen(closer, approverBody("g32_clerk"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0]", containsString("not allowed to approve")));
        reopen(closer, "{\"approverUsername\":\"g32_approver\",\"approverPassword\":\"wrong-pass\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0]", containsString("were not accepted")));
        assertThat(periodStatus(periodUid)).isEqualTo(PeriodStatus.CLOSED);
    }

    @Test
    void theCloser_withADifferentAuthorisedSecondPerson_reopens_andBothAreAudited() throws Exception {
        close(closer, null).andExpect(status().isOk());

        reopen(closer, approverBody("g32_approver"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("OPEN"));

        FiscalPeriod reopened = fiscalPeriods.findByUid(periodUid).orElseThrow();
        assertThat(reopened.getStatus()).isEqualTo(PeriodStatus.OPEN);
        assertThat(reopened.getReopenedBy()).isEqualTo(closer.getId());

        String detail = jdbc.queryForObject("""
                SELECT detail::text FROM audit_logs
                WHERE action = 'GL.PERIOD.OPEN' AND target_uid = ? AND actor_user_id = ?""",
                String.class, periodUid, closer.getId());
        assertThat(detail)
                .contains("\"secondPerson\": \"g32_approver\"")
                .contains("\"requestedBy\": \"g32_closer\"")
                .contains("\"closedBy\": \"" + closer.getId() + "\"")
                .contains("\"rootReopenWithoutSecondPerson\": false");
        Integer stepUps = jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs
                WHERE action = 'AUTH.STEP_UP.SUCCESS' AND target_id = ? AND actor_user_id = ?""",
                Integer.class, approver.getId(), closer.getId());
        assertThat(stepUps).as("the second person's approval is its own audit row").isEqualTo(1);
    }

    @Test
    void anotherUser_withAnAuthorisedSecondPersonWhoIsNotTheCloser_reopens() throws Exception {
        close(closer, null).andExpect(status().isOk());
        // Requester: the approver (not the closer). Second person: root (holds everything).
        reopen(approver, approverBody("g32_root")).andExpect(status().isOk());
        assertThat(periodStatus(periodUid)).isEqualTo(PeriodStatus.OPEN);
    }

    // -------------------------------------------------------------------------
    // 3. Root may reopen alone — audited as such
    // -------------------------------------------------------------------------

    @Test
    void root_mayReopenWithoutASecondPerson_andItIsAuditedAsARootReopen() throws Exception {
        close(closer, null).andExpect(status().isOk());

        reopen(root, null).andExpect(status().isOk());

        assertThat(periodStatus(periodUid)).isEqualTo(PeriodStatus.OPEN);
        String detail = jdbc.queryForObject("""
                SELECT detail::text FROM audit_logs
                WHERE action = 'GL.PERIOD.OPEN' AND target_uid = ? AND actor_user_id = ?""",
                String.class, periodUid, root.getId());
        assertThat(detail).contains("\"rootReopenWithoutSecondPerson\": true");
    }

    // -------------------------------------------------------------------------

    private ResultActions close(AppUser as, String body) throws Exception {
        return send(as, "/close", body);
    }

    private ResultActions reopen(AppUser as, String body) throws Exception {
        return send(as, "/reopen", body);
    }

    private ResultActions send(AppUser as, String action, String body) throws Exception {
        var req = MockMvcRequestBuilders.post("/api/v1/gl/periods/uid/" + periodUid + action)
                .header("Authorization", "Bearer " + token(as));
        if (body != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(req);
    }

    private static String approverBody(String username) {
        return "{\"approverUsername\":\"" + username + "\",\"approverPassword\":\"" + PASS + "\"}";
    }

    private String token(AppUser u) {
        return jwtService.issueAccessToken(u, company.getId(), branch.getId()).value();
    }

    private PeriodStatus periodStatus(String uid) {
        return fiscalPeriods.findByUid(uid).orElseThrow().getStatus();
    }

    /** One FAILED outbox row for the company: the close-check's FAILED_EVENTS warning. */
    private void failedBackgroundUpdate() {
        jdbc.update("""
                INSERT INTO domain_events (uid, event_type, aggregate_type, aggregate_id,
                    aggregate_uid, company_id, payload, status, attempt_count)
                VALUES ('G32FAILEDEVENT000000000001', 'TEST.G32', 'TEST_AGG', 1,
                    'G32FAILEDEVENT000000000001', ?, '{}'::jsonb, 'FAILED', 5)""",
                company.getId());
    }

    private AppUser user(Organisation org, String username, String name) {
        AppUser u = users.save(inOrganisation(
                new AppUser(username, passwordEncoder.encode(PASS), name), org.getId()));
        assignBranch(u);
        return u;
    }

    private void assignBranch(AppUser u) {
        UserBranch ub = new UserBranch(u.getId(), branch, u.getId());
        ub.markDefault();
        userBranches.save(ub);
    }

    private Role role(String code, String... permissionCodes) {
        Set<Permission> perms = List.of(permissionCodes).stream()
                .map(c -> permissions.findByCode(c).orElseThrow())
                .collect(Collectors.toSet());
        Role r = new Role(code, code);
        r.setPermissions(perms);
        return roles.save(r);
    }

    private void grant(AppUser user, Role role) {
        testData.seedMembership(user.getUid(), company.getUid());
        RequestContext.set(new RequestContext.Principal(
                root.getId(), root.getUsername(), true, company.getId(), branch.getId(), null));
        try {
            userRoleService.grant(new GrantRoleRequest(
                    user.getUid(), role.getUid(), company.getUid(), null));
            permissionResolver.invalidate();
        } finally {
            RequestContext.clear();
        }
    }
}
