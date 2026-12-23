package com.erp.modules.hr.service;

import com.erp.modules.hr.domain.dto.CreateContractRequest;
import com.erp.modules.hr.domain.dto.CreateEmployeeRequest;
import com.erp.modules.hr.domain.dto.EmployeeDto;
import com.erp.modules.hr.domain.entity.Department;
import com.erp.modules.hr.domain.entity.Employee;
import com.erp.modules.hr.domain.enums.ContractType;
import com.erp.modules.hr.domain.enums.PaymentMethod;
import com.erp.modules.hr.repository.DepartmentRepository;
import com.erp.modules.hr.repository.EmployeeRepository;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.platform.bulk.BulkImportHandler;
import com.erp.platform.bulk.ColumnSpec;
import com.erp.platform.bulk.ImportContext;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportParsers;
import com.erp.platform.bulk.ImportRow;
import com.erp.platform.bulk.RowOutcome;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Employees import (G-52 / P-37): the staff list at go-live — core details, statutory numbers,
 * pay-out details and, when a basic salary is given, the employee's active contract with its
 * statutory flags (PAYE resident, NSSF, HESLB, WCF, SDL), so the first payroll run can pick them up.
 *
 * <p>Every row goes through the same {@link EmployeeService#create} and
 * {@link ContractServiceImpl#createForEmployee} calls as the screens (number generation,
 * department/branch checks, payee checks, audit). Duplicates of a National ID, TIN or NSSF number —
 * in the file or already on file — are refused. All or nothing per file.
 */
@Component
@Transactional
public class EmployeeImportHandler implements BulkImportHandler {

    static final String COL_FIRST = "First Name";
    static final String COL_LAST = "Last Name";
    static final String COL_HIRE = "Hire Date";
    static final String COL_GENDER = "Gender";
    static final String COL_DOB = "Date of Birth";
    static final String COL_NID = "National ID";
    static final String COL_TIN = "TIN";
    static final String COL_NSSF = "NSSF Number";
    static final String COL_HESLB = "HESLB Number";
    static final String COL_DEPT = "Department Code";
    static final String COL_JOB = "Job Title";
    static final String COL_BRANCH = "Branch Code";
    static final String COL_PHONE = "Phone";
    static final String COL_EMAIL = "Email";
    static final String COL_PAY_METHOD = "Payment Method";
    static final String COL_BANK = "Bank Name";
    static final String COL_BANK_BRANCH = "Bank Branch";
    static final String COL_ACCOUNT = "Bank Account No";
    static final String COL_ACCOUNT_NAME = "Bank Account Name";
    static final String COL_MOBILE = "Mobile Money No";
    static final String COL_CONTRACT = "Contract Type";
    static final String COL_SALARY = "Basic Salary";
    static final String COL_START = "Contract Start";
    static final String COL_END = "Contract End";
    static final String COL_PAYE = "PAYE Resident";
    static final String COL_NSSF_MEMBER = "NSSF Member";
    static final String COL_HESLB_BORROWER = "HESLB Borrower";
    static final String COL_WCF = "WCF Covered";
    static final String COL_SDL = "SDL Counted";

    private final EmployeeService employees;
    private final ContractServiceImpl contracts;
    private final EmployeeRepository employeeRepo;
    private final DepartmentRepository departments;
    private final BranchRepository branches;

    public EmployeeImportHandler(EmployeeService employees, ContractServiceImpl contracts,
                                 EmployeeRepository employeeRepo, DepartmentRepository departments,
                                 BranchRepository branches) {
        this.employees = employees;
        this.contracts = contracts;
        this.employeeRepo = employeeRepo;
        this.departments = departments;
        this.branches = branches;
    }

    @Override
    public String key() {
        return "employees";
    }

    @Override
    public String displayName() {
        return "Employees";
    }

    @Override
    public String permissionCode() {
        return "HR.EMPLOYEE.MANAGE";
    }

    @Override
    public boolean atomic() {
        return true;
    }

    @Override
    public String guidance() {
        return "One row per employee. Fill Basic Salary to create the active contract too, with its "
                + "PAYE, NSSF, HESLB, WCF and SDL settings (blank flags: yes, except HESLB, which "
                + "follows the HESLB number). The whole file is imported, or nothing is.";
    }

    @Override
    public List<ColumnSpec> columns(Long companyId) {
        List<String> yesNo = List.of("Y", "N");
        return List.of(
                ColumnSpec.of(COL_FIRST, true, "First name."),
                ColumnSpec.of(COL_LAST, true, "Last name."),
                ColumnSpec.of(COL_HIRE, true, "Date employed, e.g. 2021-06-01 or 01/06/2021."),
                ColumnSpec.choice(COL_GENDER, false, "MALE or FEMALE.", List.of("MALE", "FEMALE")),
                ColumnSpec.of(COL_DOB, false, "Date of birth."),
                ColumnSpec.of(COL_NID, false, "National ID (NIDA) number. Must be unique."),
                ColumnSpec.of(COL_TIN, false, "TIN. Must be unique."),
                ColumnSpec.of(COL_NSSF, false, "NSSF membership number. Must be unique."),
                ColumnSpec.of(COL_HESLB, false, "HESLB loan number, if any."),
                ColumnSpec.of(COL_DEPT, false, "Existing department code."),
                ColumnSpec.of(COL_JOB, false, "Job title."),
                ColumnSpec.of(COL_BRANCH, false, "Branch code. Blank = no branch."),
                ColumnSpec.of(COL_PHONE, false, "Phone number."),
                ColumnSpec.of(COL_EMAIL, false, "Email address."),
                ColumnSpec.choice(COL_PAY_METHOD, false, "How salary is paid.",
                        Arrays.stream(PaymentMethod.values()).map(Enum::name).toList()),
                ColumnSpec.of(COL_BANK, false, "Bank name (bank transfer)."),
                ColumnSpec.of(COL_BANK_BRANCH, false, "Bank branch."),
                ColumnSpec.of(COL_ACCOUNT, false, "Bank account number."),
                ColumnSpec.of(COL_ACCOUNT_NAME, false, "Name on the bank account."),
                ColumnSpec.of(COL_MOBILE, false, "Mobile money number (mobile money)."),
                ColumnSpec.choice(COL_CONTRACT, false, "Blank = PERMANENT.",
                        Arrays.stream(ContractType.values()).map(Enum::name).toList()),
                ColumnSpec.number(COL_SALARY, false, "Monthly basic salary. Fill it to create the contract."),
                ColumnSpec.of(COL_START, false, "Contract start. Blank = the hire date."),
                ColumnSpec.of(COL_END, false, "Contract end (fixed-term)."),
                ColumnSpec.choice(COL_PAYE, false, "Resident for PAYE. Blank = Y.", yesNo),
                ColumnSpec.choice(COL_NSSF_MEMBER, false, "NSSF member. Blank = Y.", yesNo),
                ColumnSpec.choice(COL_HESLB_BORROWER, false,
                        "HESLB deduction. Blank = Y when a HESLB number is given.", yesNo),
                ColumnSpec.choice(COL_WCF, false, "Covered by WCF. Blank = Y.", yesNo),
                ColumnSpec.choice(COL_SDL, false, "Counted for SDL. Blank = Y.", yesNo));
    }

    @Override
    public RowOutcome process(Long companyId, ImportRow row, ImportMode mode, ImportContext ctx) {
        loadExistingIds(companyId, ctx);
        String first = ImportParsers.requireText(row, COL_FIRST).trim();
        String last = ImportParsers.requireText(row, COL_LAST).trim();
        LocalDate hire = ImportParsers.parseDate(row, COL_HIRE);
        if (hire == null) {
            throw new IllegalArgumentException("'" + COL_HIRE + "' is required.");
        }
        String gender = row.get(COL_GENDER).trim().toUpperCase(Locale.ROOT);
        if (!gender.isEmpty() && !gender.equals("MALE") && !gender.equals("FEMALE")) {
            throw new IllegalArgumentException("Gender must be MALE or FEMALE.");
        }
        String nid = blankToNull(row.get(COL_NID));
        String tin = blankToNull(row.get(COL_TIN));
        String nssf = blankToNull(row.get(COL_NSSF));
        String heslb = blankToNull(row.get(COL_HESLB));
        claimUnique(ctx, "nid", nid, "National ID");
        claimUnique(ctx, "tin", tin, "TIN");
        claimUnique(ctx, "nssf", nssf, "NSSF number");
        String email = blankToNull(row.get(COL_EMAIL));
        if (email != null && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new IllegalArgumentException("'" + email + "' is not a valid email address.");
        }

        CreateEmployeeRequest req = new CreateEmployeeRequest(first, last, nid, tin, nssf, heslb,
                ImportParsers.parseDate(row, COL_DOB), gender.isEmpty() ? null : gender, hire,
                department(companyId, row.get(COL_DEPT).trim()), blankToNull(row.get(COL_JOB)),
                branch(companyId, row.get(COL_BRANCH).trim()), null,
                blankToNull(row.get(COL_PHONE)), email, null, null, null, null,
                ImportParsers.parseEnum(PaymentMethod.class, row, COL_PAY_METHOD, null),
                blankToNull(row.get(COL_BANK)), blankToNull(row.get(COL_BANK_BRANCH)),
                blankToNull(row.get(COL_ACCOUNT)), blankToNull(row.get(COL_ACCOUNT_NAME)),
                blankToNull(row.get(COL_MOBILE)));

        BigDecimal salary = ImportParsers.parseDecimal(row, COL_SALARY);
        CreateContractRequest contract = null;
        if (salary != null) {
            if (salary.signum() <= 0) {
                throw new IllegalArgumentException("'" + COL_SALARY + "' must be more than zero.");
            }
            LocalDate start = ImportParsers.parseDate(row, COL_START);
            contract = new CreateContractRequest(
                    ImportParsers.parseEnum(ContractType.class, row, COL_CONTRACT, ContractType.PERMANENT),
                    salary, start != null ? start : hire, ImportParsers.parseDate(row, COL_END),
                    yes(row, COL_PAYE, true), yes(row, COL_NSSF_MEMBER, true),
                    yes(row, COL_HESLB_BORROWER, heslb != null), yes(row, COL_WCF, true),
                    yes(row, COL_SDL, true));
        }

        EmployeeDto created = employees.create(req);
        if (contract != null) {
            contracts.createForEmployee(created.uid(), contract);
        }
        return RowOutcome.create(row.rowNumber(), created.employeeNumber()).withMessage(
                first + " " + last + (contract != null ? " — with contract." : " — no contract (no salary given)."));
    }

    /** Once per run: every National ID / TIN / NSSF number already on file, so duplicates are refused. */
    private void loadExistingIds(Long companyId, ImportContext ctx) {
        if (!ctx.claimSet("loaded").add("yes")) {
            return;
        }
        for (Employee e : employeeRepo.findByCompanyId(companyId, Pageable.unpaged())) {
            addKey(ctx, "nid", e.getNationalId());
            addKey(ctx, "tin", e.getTin());
            addKey(ctx, "nssf", e.getNssfNumber());
        }
    }

    private static void addKey(ImportContext ctx, String ns, String value) {
        if (value != null && !value.isBlank()) {
            ctx.claimSet(ns).add(norm(value));
        }
    }

    private static void claimUnique(ImportContext ctx, String ns, String value, String label) {
        if (value != null && !ctx.claimSet(ns).add(norm(value))) {
            throw new IllegalArgumentException(label + " " + value
                    + " belongs to another employee (on file or earlier in this sheet).");
        }
    }

    private static String norm(String v) {
        return v.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    private Long department(Long companyId, String code) {
        if (code.isEmpty()) {
            return null;
        }
        return departments.findByCompanyIdAndActiveTrue(companyId).stream()
                .filter(d -> d.getCode() != null && d.getCode().equalsIgnoreCase(code))
                .map(Department::getId)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Department '" + code + "' was not found."));
    }

    private Long branch(Long companyId, String code) {
        if (code.isEmpty()) {
            return null;
        }
        return branches.findByCompanyIdOrderByName(companyId).stream()
                .filter(b -> b.getCode() != null && b.getCode().equalsIgnoreCase(code))
                .map(Branch::getId)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Branch '" + code + "' is not a branch of this company."));
    }

    private static boolean yes(ImportRow row, String header, boolean dflt) {
        String v = row.get(header).trim().toUpperCase(Locale.ROOT);
        if (v.isEmpty()) {
            return dflt;
        }
        if (Set.of("Y", "YES", "TRUE", "1").contains(v)) {
            return true;
        }
        if (Set.of("N", "NO", "FALSE", "0").contains(v)) {
            return false;
        }
        throw new IllegalArgumentException("'" + header + "' must be Y or N.");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
