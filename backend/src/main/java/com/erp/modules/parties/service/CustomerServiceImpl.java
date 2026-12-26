package com.erp.modules.parties.service;

import com.erp.modules.ar.domain.dto.ArBalanceDto;
import com.erp.modules.ar.service.ArBalanceService;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.domain.dto.AssignPartyBranchRequest;
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.dto.CustomerDto;
import com.erp.modules.parties.domain.dto.MoneyDto;
import com.erp.modules.parties.domain.dto.PartyBranchDto;
import com.erp.modules.parties.domain.dto.UpdateCustomerCreditRequest;
import com.erp.modules.parties.domain.dto.UpdateCustomerRequest;
import com.erp.modules.parties.domain.entity.Customer;
import com.erp.modules.parties.domain.entity.CustomerBranch;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.CustomerSegment;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.repository.AgentRepository;
import com.erp.modules.parties.repository.CustomerBranchRepository;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.parties.repository.PaymentTermsRepository;
import com.erp.modules.products.repository.PriceListRepository;
import com.erp.platform.common.money.CurrencyCode;
import com.erp.platform.common.money.Money;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.repository.Lookups;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer master administration (FR-PARTY-01, ADR-0006).
 * Validation split per ADR-0006 D-6: unconditional guards in the DB; conditional rules here.
 */
@Service
@Transactional
public class CustomerServiceImpl implements CustomerService {

    private final CustomerRepository customers;
    private final CustomerBranchRepository customerBranches;
    private final PaymentTermsRepository paymentTermsRepo;
    private final PriceListRepository priceListRepo;
    private final AgentRepository agentRepo;
    private final PartyCodeGenerator codeGen;
    private final PartyBranchGuard branchGuard;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;
    /** ARC-29: the archive guard reads the AR balance (cross-module via ArBalanceDto). */
    private final ArBalanceService arBalance;
    private final PermissionResolver permissions;
    private final CompanyRepository companies;

    /** ADR-0084 C-3: who may set a credit limit or a hold. */
    private static final String PERM_CREDIT = "CUSTOMER.CREDIT.MANAGE";

    public CustomerServiceImpl(CustomerRepository customers,
                               CustomerBranchRepository customerBranches,
                               PaymentTermsRepository paymentTermsRepo,
                               PriceListRepository priceListRepo,
                               AgentRepository agentRepo,
                               PartyCodeGenerator codeGen,
                               PartyBranchGuard branchGuard,
                               ScopeGuard scopeGuard,
                               AuditService audit,
                               ArBalanceService arBalance,
                               PermissionResolver permissions,
                               CompanyRepository companies) {
        this.arBalance = arBalance;
        this.permissions = permissions;
        this.companies = companies;
        this.customers = customers;
        this.customerBranches = customerBranches;
        this.paymentTermsRepo = paymentTermsRepo;
        this.priceListRepo = priceListRepo;
        this.agentRepo = agentRepo;
        this.codeGen = codeGen;
        this.branchGuard = branchGuard;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
    }

    @Override
    public CustomerDto create(CreateCustomerRequest req) {
        scopeGuard.assertCanActIn(RequestContext.get(), req.companyId());
        validateIdentifiers(req.partyType(), req.tin(), req.vrn(), req.vatRegistered(),
                req.customerKind(), req.displayName());
        validateFkOwnership(req.companyId(), req.paymentTermsId(),
                req.defaultPriceListId(), req.defaultAgentId());
        Money creditLimit = MoneyDto.toMoney(req.creditLimit());
        assertMayChangeLimit(null, creditLimit);

        String code = codeGen.next(req.companyId(), "CUSTOMER");
        Customer c = new Customer(req.companyId(), code, req.partyType(), req.displayName(),
                req.customerKind(), actorId());
        applyCommon(c, req.partyType(), req.displayName(), req.legalName(), req.tin(),
                req.vatRegistered(), req.vrn(), req.businessRegNo(), req.mobileMoneyNo(),
                req.phone(), req.email(), req.physicalAddress(), req.postalAddress(),
                req.region(), req.district());
        c.setCustomerKind(req.customerKind());
        c.setCreditLimit(creditLimit);
        c.setPaymentTermsDays(req.paymentTermsDays());
        c.setPaymentTermsId(req.paymentTermsId());
        applyDefaults(c, req.country(), req.defaultPriceListId(), req.defaultAgentId(),
                req.segment(), req.taxExempt(), req.taxExemptionRef(), req.defaultCurrency());

        Customer saved = customers.save(c);
        audit.record(AuditEvent.of(AuditActions.CUSTOMER_CREATE, "customers",
                        saved.getId(), saved.getUid())
                .detail(Map.of("code", saved.getCode(),
                        "partyType", saved.getPartyType().name(),
                        "customerKind", saved.getCustomerKind().name(),
                        "creditLimit", limitText(creditLimit))));
        return CustomerDto.from(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerDto getByUid(String uid) {
        // Security fix (finding 2): uid is not authorization — scope-check the loaded entity's company.
        Customer c = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), c.getCompanyId());
        return CustomerDto.from(c);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CustomerDto> list(Long companyId, String q, Pageable pageable) {
        // Security fix (finding 1): guard before querying — prevents cross-company list via
        // client-supplied companyId. Root is permitted for any company (audited by assertCanActIn).
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        if (q != null && !q.isBlank()) {
            return customers.search(companyId, q, pageable).map(CustomerDto::from);
        }
        return customers.findByCompanyId(companyId, pageable).map(CustomerDto::from);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CustomerDto> list(Long companyId, String q, CustomerKind kind, Pageable pageable) {
        if (kind == null) {
            return list(companyId, q, pageable);
        }
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        String query = (q == null || q.isBlank()) ? null : q.strip();
        return customers.searchByKind(companyId, kind, query, pageable).map(CustomerDto::from);
    }

    @Override
    public CustomerDto updateByUid(String uid, UpdateCustomerRequest req) {
        Customer c = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), c.getCompanyId());
        validateIdentifiers(req.partyType(), req.tin(), req.vrn(), req.vatRegistered(),
                req.customerKind(), req.displayName());
        validateFkOwnership(c.getCompanyId(), req.paymentTermsId(),
                req.defaultPriceListId(), req.defaultAgentId());
        Money oldLimit = c.getCreditLimit();
        Money newLimit = MoneyDto.toMoney(req.creditLimit());
        assertMayChangeLimit(oldLimit, newLimit);

        applyCommon(c, req.partyType(), req.displayName(), req.legalName(), req.tin(),
                req.vatRegistered(), req.vrn(), req.businessRegNo(), req.mobileMoneyNo(),
                req.phone(), req.email(), req.physicalAddress(), req.postalAddress(),
                req.region(), req.district());
        c.setCustomerKind(req.customerKind());
        c.setCreditLimit(newLimit);
        c.setPaymentTermsDays(req.paymentTermsDays());
        c.setPaymentTermsId(req.paymentTermsId());
        applyDefaults(c, req.country(), req.defaultPriceListId(), req.defaultAgentId(),
                req.segment(), req.taxExempt(), req.taxExemptionRef(), req.defaultCurrency());
        c.setUpdatedAt(Instant.now());
        c.setUpdatedBy(actorId());

        AuditEvent event = AuditEvent.of(AuditActions.CUSTOMER_UPDATE, "customers", c.getId(), c.getUid());
        audit.record(sameLimit(oldLimit, newLimit) ? event
                : event.detail(Map.of("oldCreditLimit", limitText(oldLimit),
                        "newCreditLimit", limitText(newLimit))));
        return CustomerDto.from(c);
    }

    @Override
    public CustomerDto updateCreditByUid(String uid, UpdateCustomerCreditRequest req) {
        Customer c = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), c.getCompanyId());
        boolean hold = Boolean.TRUE.equals(req.onHold());
        String reason = req.holdReason() == null || req.holdReason().isBlank()
                ? null : req.holdReason().strip();
        if (hold && reason == null) {
            throw new IllegalArgumentException("Enter why this customer is put on hold.");
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("oldCreditLimit", limitText(c.getCreditLimit()));
        detail.put("oldOnHold", String.valueOf(c.isOnCreditHold()));
        detail.put("oldHoldReason", c.getCreditHoldReason() != null ? c.getCreditHoldReason() : "");

        c.setCreditLimit(req.creditLimitAmount() == null ? null
                : new Money(req.creditLimitAmount(), limitCurrency(c, req.creditLimitCurrency())));
        c.changeCreditHold(hold, reason);
        c.setUpdatedAt(Instant.now());
        c.setUpdatedBy(actorId());

        detail.put("newCreditLimit", limitText(c.getCreditLimit()));
        detail.put("newOnHold", String.valueOf(hold));
        detail.put("newHoldReason", hold ? reason : "");
        audit.record(AuditEvent.of(AuditActions.CUSTOMER_CREDIT_UPDATE, "customers",
                c.getId(), c.getUid()).detail(detail));
        return CustomerDto.from(c);
    }

    private String limitCurrency(Customer c, String requested) {
        if (requested != null && !requested.isBlank()) {
            return requested.strip().toUpperCase(Locale.ROOT);
        }
        if (hasLimit(c.getCreditLimit())) {
            return c.getCreditLimit().getCurrency().value();
        }
        return companies.findScopedById(c.getCompanyId()).map(Company::getBaseCurrency)
                .orElseThrow(() -> new NotFoundException("Company not found."));
    }

    /** ADR-0084 C-3: an unchanged limit is accepted, so anyone may still edit the rest. */
    private void assertMayChangeLimit(Money stored, Money requested) {
        if (!sameLimit(stored, requested) && !permissions.hasPermission(RequestContext.get(),
                PERM_CREDIT, System.currentTimeMillis())) {
            throw new ForbiddenException("Only someone who manages customer credit can set or "
                    + "change a credit limit. Leave the limit as it was, or ask them to change it.");
        }
    }

    private static boolean sameLimit(Money a, Money b) {
        if (!hasLimit(a) || !hasLimit(b)) {
            return hasLimit(a) == hasLimit(b);
        }
        return a.getAmount().compareTo(b.getAmount()) == 0 && a.getCurrency().equals(b.getCurrency());
    }

    /** A limit of zero has always meant "no limit". */
    private static boolean hasLimit(Money m) {
        return m != null && m.isPresent() && m.getAmount().signum() > 0;
    }

    private static String limitText(Money m) {
        return hasLimit(m) ? m.getCurrency().value() + " " + m.getAmount().toPlainString() : "none";
    }

    @Override
    public void archiveByUid(String uid) {
        Customer c = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), c.getCompanyId());
        assertNoOpenBalance(c);
        MasterStatus prev = c.getStatus();
        c.setStatus(MasterStatus.ARCHIVED);
        c.setUpdatedAt(Instant.now());
        c.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.CUSTOMER_ARCHIVE, "customers", c.getId(), c.getUid())
                .detail(Map.of("previousStatus", prev.name(), "newStatus", MasterStatus.ARCHIVED.name())));
    }

    /**
     * ARC-29: an archived customer disappears from the pickers (Record Receipt only offers ACTIVE
     * customers) while the debt stays in ageing, so it could never be collected. Refuse while the
     * AR balance — base total or any foreign amount — is not zero, either way (owed, or money held
     * on account for them). Cross-module through the AR balance service's DTO, as sales does.
     */
    private void assertNoOpenBalance(Customer c) {
        ArBalanceDto b = arBalance.currentBalance(c.getCompanyId(), c.getId());
        if (b == null) {
            return;
        }
        boolean baseOpen = b.balance() != null && b.balance().signum() != 0;
        boolean foreignOpen = b.unconverted() != null && b.unconverted().stream()
                .anyMatch(u -> u.amount() != null && u.amount().signum() != 0);
        if (!baseOpen && !foreignOpen) {
            return;
        }
        String figure = baseOpen
                ? (b.currency() != null ? b.currency() + " " : "")
                        + new java.text.DecimalFormat("#,##0.00").format(b.balance())
                : "in a foreign currency";
        String what = baseOpen && b.balance().signum() < 0
                ? "money held on account of " + figure + ". Refund or apply it"
                : "an unpaid balance of " + figure + ". Collect it, credit it or write it off";
        throw new ConflictException("This customer cannot be archived while they have " + what
                + " first — an archived customer can no longer be picked to record a payment.");
    }

    @Override
    public void restoreByUid(String uid) {
        Customer c = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), c.getCompanyId());
        MasterStatus prev = c.getStatus();
        c.setStatus(MasterStatus.ACTIVE);
        c.setUpdatedAt(Instant.now());
        c.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.CUSTOMER_RESTORE, "customers", c.getId(), c.getUid())
                .detail(Map.of("previousStatus", prev.name(), "newStatus", MasterStatus.ACTIVE.name())));
    }

    @Override
    public PartyBranchDto assignBranch(String uid, AssignPartyBranchRequest req) {
        Customer c = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), c.getCompanyId());
        Long branchId = branchGuard.resolveAndAssertSameCompany(c.getCompanyId(), req.branchUid());

        if (customerBranches.findByCustomerIdAndBranchId(c.getId(), branchId).isPresent()) {
            throw new ConflictException("Customer is already associated with that branch.");
        }
        CustomerBranch assoc = customerBranches.save(new CustomerBranch(c, branchId, actorId()));
        audit.record(AuditEvent.of(AuditActions.CUSTOMER_BRANCH_ADD, "customers", c.getId(), c.getUid())
                .detail(Map.of("branchUid", req.branchUid())));
        return PartyBranchDto.of(assoc.getBranchId(), assoc.getAssignedAt(), assoc.getAssignedBy());
    }

    @Override
    public void removeBranch(String uid, String branchUid) {
        Customer c = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), c.getCompanyId());
        Long branchId = branchGuard.resolveAndAssertSameCompany(c.getCompanyId(), branchUid);
        customerBranches.deleteByCustomerIdAndBranchId(c.getId(), branchId);
        audit.record(AuditEvent.of(AuditActions.CUSTOMER_BRANCH_REMOVE, "customers",
                        c.getId(), c.getUid())
                .detail(Map.of("branchUid", branchUid)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PartyBranchDto> listBranches(String uid) {
        // Security fix (finding 3): scope-check the party's company before listing its branches.
        Customer c = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), c.getCompanyId());
        return customerBranches.findByCustomerId(c.getId()).stream()
                .map(a -> PartyBranchDto.of(a.getBranchId(), a.getAssignedAt(), a.getAssignedBy()))
                .toList();
    }

    // -----------------------------------------------------------------------
    // Private helpers
    // -----------------------------------------------------------------------

    private Customer require(String uid) {
        return Lookups.orNotFound(customers.findByUid(uid), "Customer", uid);
    }

    /**
     * Verifies that each supplied optional FK belongs to {@code companyId}.
     * Throws {@link NotFoundException} (404) on mismatch — same as a non-existent resource,
     * avoiding existence leaks across company boundaries (CONFUSED_DEPUTY fix).
     */
    private void validateFkOwnership(Long companyId, Long paymentTermsId,
                                     Long defaultPriceListId, Long defaultAgentId) {
        if (paymentTermsId != null
                && !paymentTermsRepo.existsByCompanyIdAndId(companyId, paymentTermsId)) {
            throw new NotFoundException("PaymentTerms not found.");
        }
        if (defaultPriceListId != null
                && !priceListRepo.existsByCompanyIdAndId(companyId, defaultPriceListId)) {
            throw new NotFoundException("PriceList not found.");
        }
        if (defaultAgentId != null
                && !agentRepo.existsByCompanyIdAndId(companyId, defaultAgentId)) {
            throw new NotFoundException("Agent not found.");
        }
    }

    /**
     * Conditional identifier validation per ADR-0006 D-6.
     * DB handles the unconditional checks (NOT NULL display_name, VRN-needs-VAT CHECK, kind CHECK).
     * The service handles the conditional ones.
     */
    private void validateIdentifiers(PartyType partyType, String tin, String vrn,
                                     Boolean vatRegistered, CustomerKind kind, String displayName) {
        // BR-PARTY-04: business must have TIN
        if (partyType == PartyType.BUSINESS && (tin == null || tin.isBlank())) {
            throw new IllegalArgumentException("A business customer must have a Tax Identification Number (TIN).");
        }
        // BR-PARTY-06: VRN only if vat_registered
        boolean isVatRegistered = Boolean.TRUE.equals(vatRegistered);
        if (vrn != null && !vrn.isBlank() && !isVatRegistered) {
            throw new IllegalArgumentException("A VAT Registration Number (VRN) can only be entered when the customer is marked as VAT-registered.");
        }
        // BR-PARTY-07: credit customer minimum identity (business + TIN already checked above)
        if (kind == CustomerKind.CREDIT_ACCOUNT && (displayName == null || displayName.isBlank())) {
            throw new IllegalArgumentException("A credit account customer must have a display name.");
        }
    }

    private static void applyCommon(Customer c, PartyType partyType, String displayName,
                                    String legalName, String tin, Boolean vatRegistered, String vrn,
                                    String businessRegNo, String mobileMoneyNo, String phone,
                                    String email, String physicalAddress, String postalAddress,
                                    String region, String district) {
        c.setPartyType(partyType);
        c.setDisplayName(displayName);
        c.setLegalName(legalName);
        c.setTin(tin);
        c.setVatRegistered(Boolean.TRUE.equals(vatRegistered));
        c.setVrn(vrn);
        c.setBusinessRegNo(businessRegNo);
        c.setMobileMoneyNo(mobileMoneyNo);
        c.setPhone(phone);
        c.setEmail(email);
        c.setPhysicalAddress(physicalAddress);
        c.setPostalAddress(postalAddress);
        c.setRegion(region);
        c.setDistrict(district);
    }

    /**
     * Applies the optional P2 D5 / P2-mechanical master-data defaults. Each field is only set when
     * the request supplied a value (null = keep the entity default), mirroring the partial-update
     * shape used elsewhere. {@code defaultCurrency} is parsed via {@link CurrencyCode#ofNullable}.
     */
    private static void applyDefaults(Customer c, String country, Long defaultPriceListId,
                                      Long defaultAgentId, CustomerSegment segment, Boolean taxExempt,
                                      String taxExemptionRef, String defaultCurrency) {
        // Same trap the supplier path had: country is VARCHAR(2), so a typed-out country name used
        // to fail on the DB constraint with a message that named no field at all.
        c.setCountry(PartyFieldValidator.isoCountryCode(country));
        c.setDefaultPriceListId(defaultPriceListId);
        c.setDefaultAgentId(defaultAgentId);
        if (segment != null) {
            c.setSegment(segment);
        }
        if (taxExempt != null) {
            c.setTaxExempt(taxExempt);
        }
        c.setTaxExemptionRef(taxExemptionRef);
        c.setDefaultCurrency(CurrencyCode.ofNullable(defaultCurrency));
    }

    private Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }
}
