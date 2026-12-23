package com.erp.modules.hr.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.hr.domain.dto.ContractDto;
import com.erp.modules.hr.domain.entity.Employee;
import com.erp.modules.hr.repository.EmployeeRepository;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.platform.bulk.BulkImportService;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportReport;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;

/** G-52 / P-37: employees import — core fields, statutory numbers, contract; all or nothing. */
class EmployeeImportIT extends PostgresIntegrationTest {

    private static final String HEADER = "First Name,Last Name,Hire Date,Gender,National ID,TIN,"
            + "NSSF Number,HESLB Number,Branch Code,Payment Method,Bank Name,Bank Account No,"
            + "Basic Salary,PAYE Resident,NSSF Member\n";

    @Autowired private BulkImportService bulk;
    @Autowired private EmployeeRepository employees;
    @Autowired private ContractServiceImpl contracts;
    @Autowired private HrGlSeeder hrGlSeeder;
    @Autowired private HrStatutorySeeder statutorySeeder;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;

    private Company company;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("EMP IT Org"));
        company = companies.save(new Company(org, "EMPI", "EMP IT Co"));
        Branch branch = branches.save(new Branch(company, "EMP1", "EMP Branch"));
        AppUser root = new AppUser("empi_root", passwordEncoder.encode("RootPass1!"), "EMP Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        RequestContext.set(new RequestContext.Principal(
                root.getId(), "empi_root", true, company.getId(), branch.getId(), null));
        hrGlSeeder.seedDefaults(company.getId());
        statutorySeeder.seedDefaults(company.getId());
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void importsEmployees_withStatutoryNumbers_andContracts() {
        ImportReport done = run(HEADER
                + "Asha,Mollel,2021-06-01,FEMALE,19900101-11111-00001-11,111-222-333,NSSF-1,,EMP1,"
                + "BANK_TRANSFER,CRDB,0150123456,1200000,Y,Y\n"
                + "Juma,Said,01/02/2023,MALE,19920202-22222-00002-22,,NSSF-2,,,CASH,,,,,\n");

        assertThat(done.errors()).as(done.toString()).isZero();
        assertThat(done.created()).isEqualTo(2);
        List<Employee> all = employees.findByCompanyId(company.getId(), Pageable.unpaged()).getContent();
        assertThat(all).hasSize(2);
        Employee asha = all.stream().filter(e -> e.getFirstName().equals("Asha")).findFirst().orElseThrow();
        assertThat(asha.getTin()).isEqualTo("111-222-333");
        assertThat(asha.getNssfNumber()).isEqualTo("NSSF-1");
        List<ContractDto> ashaContracts = contracts.listByEmployee(company.getId(), asha.getId());
        assertThat(ashaContracts).singleElement()
                .satisfies(c -> assertThat(c.baseSalaryAmount()).isEqualByComparingTo("1200000"));
        Employee juma = all.stream().filter(e -> e.getFirstName().equals("Juma")).findFirst().orElseThrow();
        assertThat(contracts.listByEmployee(company.getId(), juma.getId())).isEmpty();
    }

    @Test
    void aDuplicateStatutoryNumber_savesNobody() {
        run(HEADER + "Asha,Mollel,2021-06-01,FEMALE,NID-1,,,,,,,,,,\n");
        ImportReport refused = run(HEADER
                + "Neema,Kileo,2022-01-01,FEMALE,NID-2,,,,,,,,,,\n"
                + "Baraka,Mushi,2022-01-01,MALE,NID-1,,,,,,,,,,\n");
        assertThat(refused.errors()).isEqualTo(1);
        assertThat(refused.rows()).anyMatch(r -> r.message() != null && r.message().contains("NID-1"));
        assertThat(employees.findByCompanyId(company.getId(), Pageable.unpaged()).getContent()).hasSize(1);
    }

    private ImportReport run(String csv) {
        return bulk.run("employees", new MockMultipartFile("file", "employees.csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8)), ImportMode.COMMIT, Map.of());
    }
}
