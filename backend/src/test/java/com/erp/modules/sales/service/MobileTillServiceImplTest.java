package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.cashbank.domain.entity.CashBankAccount;
import com.erp.modules.cashbank.repository.CashBankAccountRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.parties.domain.enums.AgentKind;
import com.erp.modules.parties.repository.AgentRepository;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.sales.domain.dto.MobileTillStatusDto;
import com.erp.modules.sales.domain.dto.OpenMobileTillSessionRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.PosTill;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.PosTillRepository;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.sales.repository.SalesSettingsRepository;
import com.erp.modules.subscription.domain.enums.AddOn;
import com.erp.modules.subscription.domain.enums.CapResource;
import com.erp.modules.subscription.domain.enums.SubscriptionStage;
import com.erp.modules.subscription.service.SubscriptionGate;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.test.util.ReflectionTestUtils;

/** ADR-0074 D-3..D-5: the caller's phone till, as an ordinary (non-root) shop attendant. */
class MobileTillServiceImplTest {

    private static final Long COMPANY = 1L;
    private static final Long BRANCH = 2L;
    private static final Long USER = 7L;

    private PosTillRepository tills;
    private PosSessionRepository sessions;
    private SalesInvoiceRepository invoices;
    private PosSessionService sessionService;
    private CashBankAccountRepository cashAccounts;
    private CustomerRepository customers;
    private AgentRepository agents;
    private UserLookupService userLookup;
    private PermissionResolver permissions;
    private SubscriptionGate gate;
    private SalesDepthNumberGenerator numberGen;
    private MobileTillServiceImpl service;

    @BeforeEach
    void setUp() {
        tills = mock(PosTillRepository.class);
        sessions = mock(PosSessionRepository.class);
        invoices = mock(SalesInvoiceRepository.class);
        sessionService = mock(PosSessionService.class);
        cashAccounts = mock(CashBankAccountRepository.class);
        customers = mock(CustomerRepository.class);
        agents = mock(AgentRepository.class);
        userLookup = mock(UserLookupService.class);
        permissions = mock(PermissionResolver.class);
        gate = mock(SubscriptionGate.class);
        numberGen = mock(SalesDepthNumberGenerator.class);
        service = new MobileTillServiceImpl(tills, sessions, invoices, sessionService,
                new PosSessionAgePolicy(mock(SalesSettingsRepository.class), Duration.ofHours(36)),
                cashAccounts, mock(CompanyRepository.class), customers, agents, userLookup,
                permissions, gate, numberGen, mock(AuditService.class));

        RequestContext.set(new RequestContext.Principal(USER, "asha", false, COMPANY, BRANCH,
                null));
        // An attendant who may sell, on a tenant with the add-on, never set up as an agent yet.
        when(gate.stageOfCompany(COMPANY)).thenReturn(SubscriptionStage.ACTIVE);
        when(gate.hasAddOnInCompany(COMPANY, AddOn.MOBILE_POS)).thenReturn(true);
        when(gate.canAddInCompany(COMPANY, CapResource.TILLS)).thenReturn(true);
        when(permissions.hasPermission(any(), any(), anyLong())).thenReturn(true);
        when(agents.findInternalAgentIdByCompanyAndUser(COMPANY, USER)).thenReturn(Optional.empty());
        when(userLookup.isActiveUserInCompany(USER, COMPANY)).thenReturn(true);
        when(userLookup.displayNamesByIds(any())).thenReturn(Map.of(USER, "Asha Juma"));
        when(customers.searchByKind(eq(COMPANY), any(), any(), any())).thenReturn(Page.empty());
        CashBankAccount drawer = mock(CashBankAccount.class);
        when(drawer.getId()).thenReturn(30L);
        when(cashAccounts.findByCompanyIdAndIsDefaultTrue(COMPANY)).thenReturn(Optional.of(drawer));
        when(numberGen.nextPosTill(COMPANY)).thenReturn("TILL-9");
        when(tills.findByCompanyIdAndBranchIdAndMobileUserId(COMPANY, BRANCH, USER))
                .thenReturn(Optional.empty());
        when(tills.saveAndFlush(any(PosTill.class))).thenAnswer(inv -> {
            PosTill t = inv.getArgument(0);
            ReflectionTestUtils.setField(t, "id", 50L);
            ReflectionTestUtils.setField(t, "uid", "01TILLUID");
            return t;
        });
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    private PosTill existingTill() {
        PosTill till = PosTill.mobile(COMPANY, BRANCH, "Mobile — Asha Juma", 30L, USER);
        ReflectionTestUtils.setField(till, "id", 50L);
        ReflectionTestUtils.setField(till, "uid", "01TILLUID");
        when(tills.findByCompanyIdAndBranchIdAndMobileUserId(COMPANY, BRANCH, USER))
                .thenReturn(Optional.of(till));
        return till;
    }

    private PosSession openShift(Instant openedAt) {
        PosSession s = new PosSession(COMPANY, BRANCH, 50L, USER, "POS-1", BigDecimal.ZERO, USER);
        ReflectionTestUtils.setField(s, "id", 60L);
        ReflectionTestUtils.setField(s, "uid", "01SESSIONUID");
        ReflectionTestUtils.setField(s, "openedAt", openedAt);
        when(sessions.findByPosTillIdAndStatus(50L, PosSessionStatus.OPEN)).thenReturn(Optional.of(s));
        return s;
    }

    @Test
    void firstSale_canSell_withoutAnAgentYet_andNoTillYet() {
        MobileTillStatusDto s = service.status();
        assertThat(s.canSell()).isTrue();
        assertThat(s.reason()).isNull();
        assertThat(s.tillUid()).isNull();
        verify(tills, never()).saveAndFlush(any());
    }

    @Test
    void openSession_createsThePhoneTill_andOpensItsShiftAtZeroFloat() {
        service.openSession(null);

        ArgumentCaptor<PosTill> created = ArgumentCaptor.forClass(PosTill.class);
        verify(tills).saveAndFlush(created.capture());
        assertThat(created.getValue().getMobileUserId()).isEqualTo(USER);
        assertThat(created.getValue().getBranchId()).isEqualTo(BRANCH);
        assertThat(created.getValue().getName()).isEqualTo("Mobile — Asha Juma");
        assertThat(created.getValue().getCashBankAccountId()).isEqualTo(30L);
        verify(gate).assertCanAddInCompany(COMPANY, CapResource.TILLS);

        ArgumentCaptor<OpenSessionRequest> opened = ArgumentCaptor.forClass(OpenSessionRequest.class);
        verify(sessionService).openSession(opened.capture());
        assertThat(opened.getValue().tillUid()).isEqualTo("01TILLUID");
        assertThat(opened.getValue().openingFloatAmount()).isEqualByComparingTo("0");
    }

    @Test
    void openSession_isIdempotent_whenTheShiftIsAlreadyOpen() {
        existingTill();
        openShift(Instant.now());
        when(invoices.countByPosSession(60L)).thenReturn(3L);
        when(invoices.sumGrossByPosSession(60L)).thenReturn(new BigDecimal("4500"));

        MobileTillStatusDto s = service.openSession(new OpenMobileTillSessionRequest(BigDecimal.TEN));

        assertThat(s.sessionUid()).isEqualTo("01SESSIONUID");
        assertThat(s.salesCount()).isEqualTo(3);
        assertThat(s.salesTotal()).isEqualByComparingTo("4500");
        verify(tills, never()).saveAndFlush(any());
        verify(sessionService, never()).openSession(any());
    }

    @Test
    void sellerWhoCountsBlind_getsTheNumberOfSales_butNotTheirTotal() {
        existingTill();
        openShift(Instant.now());
        when(invoices.countByPosSession(60L)).thenReturn(3L);
        when(invoices.sumGrossByPosSession(60L)).thenReturn(new BigDecimal("4500"));
        when(permissions.hasPermission(any(), eq("POS.SESSION.RECONCILE"), anyLong()))
                .thenReturn(false);

        MobileTillStatusDto s = service.status();

        assertThat(s.canSell()).isTrue();
        assertThat(s.salesCount()).isEqualTo(3);
        assertThat(s.salesTotal()).isNull();
    }

    @Test
    void withoutTheAddOn_statusSaysSo_andOpenIsRefused() {
        when(gate.hasAddOnInCompany(COMPANY, AddOn.MOBILE_POS)).thenReturn(false);
        MobileTillStatusDto s = service.status();
        assertThat(s.canSell()).isFalse();
        assertThat(s.reason()).isEqualTo("NOT_IN_PLAN");
        assertThat(s.message()).contains("not part of your plan");
        assertThatThrownBy(() -> service.openSession(null)).isInstanceOf(ConflictException.class);
        verify(tills, never()).saveAndFlush(any());
    }

    @Test
    void readOnlyTenant_cannotSell() {
        when(gate.stageOfCompany(COMPANY)).thenReturn(SubscriptionStage.READ_ONLY);
        assertThat(service.status().reason()).isEqualTo("READ_ONLY");
    }

    @Test
    void archivedAgent_isNoAgent() {
        when(agents.existsByCompanyIdAndAppUserIdAndAgentKindAndStatusNot(
                COMPANY, USER, AgentKind.INTERNAL, MasterStatus.ACTIVE)).thenReturn(true);
        assertThat(service.status().reason()).isEqualTo("NO_AGENT");
    }

    @Test
    void tillCapReached_isReportedWithoutThrowing() {
        when(gate.canAddInCompany(COMPANY, CapResource.TILLS)).thenReturn(false);
        assertThat(service.status().reason()).isEqualTo("TILL_LIMIT");
    }

    @Test
    void tillCap_doesNotMatter_onceThePhoneTillExists() {
        when(gate.canAddInCompany(COMPANY, CapResource.TILLS)).thenReturn(false);
        existingTill();
        assertThat(service.status().canSell()).isTrue();
    }

    @Test
    void noCashAccount_isReported() {
        when(cashAccounts.findByCompanyIdAndIsDefaultTrue(COMPANY)).thenReturn(Optional.empty());
        when(cashAccounts.findByCompanyIdAndActive(COMPANY, true)).thenReturn(java.util.List.of());
        assertThat(service.status().reason()).isEqualTo("NO_CASH_ACCOUNT");
    }

    @Test
    void shiftLeftOpenFromAnEarlierDay_mustBeClosedFirst() {
        existingTill();
        openShift(Instant.now().minus(Duration.ofHours(40)));
        MobileTillStatusDto s = service.status();
        assertThat(s.reason()).isEqualTo("SHIFT_TOO_OLD");
        assertThat(s.sessionUid()).isEqualTo("01SESSIONUID"); // so the app can close it
        assertThatThrownBy(() -> service.openSession(null)).isInstanceOf(ConflictException.class);
    }

    @Test
    void switchedOffTill_isReported() {
        existingTill().setStatus(MasterStatus.INACTIVE);
        assertThat(service.status().reason()).isEqualTo("TILL_INACTIVE");
    }

    @Test
    void root_isNotGatedByThePlan_butCannotSell() {
        RequestContext.set(new RequestContext.Principal(USER, "root", true, COMPANY, BRANCH, null));
        when(gate.hasAddOnInCompany(COMPANY, AddOn.MOBILE_POS)).thenReturn(false);
        when(userLookup.isActiveUserInCompany(USER, COMPANY)).thenReturn(false);
        MobileTillStatusDto s = service.status();
        assertThat(s.reason()).isEqualTo("NO_AGENT");
        assertThat(s.message()).contains("cannot sell");
    }

    @Test
    void tillName_fitsTheColumn() {
        assertThat(MobileTillServiceImpl.tillName("x".repeat(100))).hasSize(60);
        assertThat(MobileTillServiceImpl.tillName(null)).isEqualTo("Mobile — user");
    }
}
