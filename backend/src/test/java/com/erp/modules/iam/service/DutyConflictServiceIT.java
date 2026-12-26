package com.erp.modules.iam.service;

import static com.erp.support.TenantFixtures.inOrganisation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.api.DutyConflictReportController;
import com.erp.modules.iam.domain.dto.DutyConflictDto;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.Role;
import com.erp.modules.iam.domain.enums.DutyConflict;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.RoleRepository;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** ADR-0084 B-4: who holds both sides of a conflict, through which roles, and who is left out. */
class DutyConflictServiceIT extends PostgresIntegrationTest {

    @Autowired private DutyConflictService service;
    @Autowired private DutyConflictReportController controller;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private RoleRepository roles;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private IamTestData testData;

    private Organisation org;
    private Company company;
    private Branch first;
    private Branch second;
    private Role enters;
    private Role pays;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        org     = organisations.save(new Organisation("Duty Org"));
        company = companies.save(new Company(org, "DUTY", "Duty Co"));
        first   = branches.save(new Branch(company, "DUTY1", "First"));
        second  = branches.save(new Branch(company, "DUTY2", "Second"));
        enters  = role("ENTERS", "Enters bills", "AP.BILL.ENTER");
        pays    = role("PAYS", "Pays bills", "AP.PAYMENT.RUN");
        AppUser auditor = user("auditor");
        grant(auditor, role("AUDITS", "Audits", "AUDIT.VIEW"), first);
        RequestContext.set(new RequestContext.Principal(auditor.getId(), "auditor", false,
                company.getId(), first.getId(), null, org.getId()));
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void everyCodeInAConflictIsARealPermission() {
        Set<String> used = Arrays.stream(DutyConflict.values())
                .flatMap(c -> Stream.of(c.getPermissionA(), c.getPermissionB())).collect(Collectors.toSet());
        assertThat(jdbc.queryForList("SELECT code FROM permissions", String.class)).containsAll(used);
    }

    @Test
    void twoRolesInTwoBranches_areOneConflict_namingBoth() {
        AppUser user = user("both");
        grant(user, enters, first);
        grant(user, pays, second);
        AppUser harmless = user("payer");
        grant(harmless, pays, first);

        assertThat(service.find(company.getId())).singleElement().satisfies(c -> {
            assertThat(c.userUid()).isEqualTo(user.getUid());
            assertThat(c.conflictCode()).isEqualTo("BILL_PAY");
            assertThat(c.permissionA()).isEqualTo("AP.BILL.ENTER");
            assertThat(c.permissionB()).isEqualTo("AP.PAYMENT.RUN");
            assertThat(c.viaRoles()).containsExactly("Enters bills", "Pays bills");
        });
        String csv = new String(controller.export(company.getId()).getBody(), StandardCharsets.UTF_8);
        assertThat(csv).contains("both", "AP.BILL.ENTER", "Enters bills, Pays bills").doesNotContain("payer");
    }

    @Test
    void revokedGrants_inactiveUsers_andRoot_areLeftOut() {
        AppUser revoked = user("revoked");
        grant(revoked, enters, first);
        grant(revoked, pays, first);
        jdbc.update("UPDATE user_role SET revoked_at = now() WHERE user_id = ? AND role_id = ?",
                revoked.getId(), pays.getId());
        AppUser gone = user("gone");
        grant(gone, enters, first);
        grant(gone, pays, first);
        jdbc.update("UPDATE app_users SET status = 'INACTIVE' WHERE id = ?", gone.getId());
        AppUser root = user("root");
        grant(root, enters, first);
        grant(root, pays, first);
        jdbc.update("UPDATE app_users SET is_root = true WHERE id = ?", root.getId());

        assertThat(service.find(company.getId())).isEmpty();
    }

    @Test
    void anotherCompanysPeople_areNeverShown() {
        Organisation otherOrg = organisations.save(new Organisation("Duty Other"));
        Company other = companies.save(new Company(otherOrg, "DUTX", "Duty Other Co"));
        Branch otherBranch = branches.save(new Branch(other, "DUTX1", "Other"));
        AppUser stranger = users.save(inOrganisation(new AppUser("stranger", "x", "stranger"), otherOrg.getId()));
        grant(stranger, enters, otherBranch);
        grant(stranger, pays, otherBranch);

        assertThat(service.find(company.getId())).extracting(DutyConflictDto::username).isEmpty();
        assertThatThrownBy(() -> service.find(other.getId())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> controller.export(other.getId())).isInstanceOf(RuntimeException.class);
    }

    private Role role(String code, String name, String permission) {
        Role role = roles.save(new Role(code, name));
        assertThat(jdbc.update("INSERT INTO role_permission (role_id, permission_id)"
                + " SELECT ?, id FROM permissions WHERE code = ?", role.getId(), permission)).isEqualTo(1);
        return role;
    }

    private AppUser user(String name) {
        return users.save(inOrganisation(new AppUser(name, "x", name), org.getId()));
    }

    private void grant(AppUser user, Role role, Branch branch) {
        jdbc.update("INSERT INTO user_role (uid, granted_by, user_id, role_id, company_id, branch_id)"
                        + " VALUES (?, 1, ?, ?, ?, ?)",
                "G" + System.nanoTime(), user.getId(), role.getId(), branch.getCompany().getId(), branch.getId());
    }
}
