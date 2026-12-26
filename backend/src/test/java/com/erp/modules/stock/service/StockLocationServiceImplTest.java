package com.erp.modules.stock.service;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.UserBranch;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.UserBranchRepository;
import com.erp.modules.parties.domain.dto.AgentDto;
import com.erp.modules.parties.domain.enums.AgentKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.service.AgentService;
import com.erp.modules.stock.domain.dto.CreateStockLocationRequest;
import com.erp.modules.stock.domain.dto.StockLocationDto;
import com.erp.modules.stock.domain.dto.UpdateStockLocationRequest;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.domain.enums.LocationType;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

/**
 * Unit tests for {@link StockLocationServiceImpl}.
 *
 * <p>Bug #12 regression: creating a stock location with {@code makeDefault=true} when another
 * location is already the branch default violated the partial unique index
 * {@code uq_stock_location_one_default (company_id, branch_id) WHERE is_default=true}.
 *
 * <p>Root cause: the old code called {@code locations.save(existing)} (clearing the old default)
 * followed by {@code locations.save(loc)} (inserting new default).  Hibernate could flush the
 * INSERT before the UPDATE, leaving two {@code is_default=true} rows momentarily and triggering
 * the unique-constraint violation.
 *
 * <p>Fix: use {@code locations.saveAndFlush(existing)} so the UPDATE reaches the DB before
 * the new entity is INSERTed.
 */
class StockLocationServiceImplTest {

    private StockLocationRepository locations;
    private BranchRepository        branches;
    private UserBranchRepository    userBranches;
    private AgentService             agentService;
    private ScopeGuard               scopeGuard;
    private AuditService             audit;

    private StockLocationServiceImpl service;

    private static final Long COMPANY_ID = 10L;
    private static final Long BRANCH_ID  = 20L;
    private static final Long USER_ID    = 1L;

    @BeforeEach
    void setUp() {
        locations    = mock(StockLocationRepository.class);
        branches     = mock(BranchRepository.class);
        userBranches = mock(UserBranchRepository.class);
        agentService = mock(AgentService.class);
        scopeGuard   = mock(ScopeGuard.class);
        audit        = mock(AuditService.class);
        var permissions = mock(com.erp.platform.security.PermissionResolver.class);

        service = new StockLocationServiceImpl(
                locations, branches, userBranches, agentService, scopeGuard, audit,
                new LocationResolver(locations), permissions);
        when(permissions.hasPermission(any(), eq("STOCK.LOCATION.VIEW"), anyLong())).thenReturn(true);

        RequestContext.set(new RequestContext.Principal(
                USER_ID, "user@test.com", false, COMPANY_ID, BRANCH_ID, null));

        // Branch stub
        Company company = mock(Company.class);
        when(company.getId()).thenReturn(COMPANY_ID);

        Branch branch = mock(Branch.class);
        when(branch.getId()).thenReturn(BRANCH_ID);
        when(branch.getCompany()).thenReturn(company);
        when(branches.findByUid("BRANCH-UID")).thenReturn(Optional.of(branch));
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // -------------------------------------------------------------------------
    // Bug #12: when makeDefault=true and an existing default is present,
    // saveAndFlush must be called on the old default BEFORE the new location
    // is saved — otherwise Hibernate may INSERT before UPDATE.
    // -------------------------------------------------------------------------

    @Test
    void create_makeDefault_withExistingDefault_saveAndFlushesOldDefaultFirst() {
        // Existing default location
        StockLocation oldDefault = mock(StockLocation.class);
        when(oldDefault.getId()).thenReturn(99L);
        when(locations.findByCompanyIdAndBranchIdAndIsDefaultTrue(COMPANY_ID, BRANCH_ID))
                .thenReturn(Optional.of(oldDefault));

        // New location returned by save
        StockLocation newLoc = stubNewLocation(true);
        when(locations.save(any(StockLocation.class))).thenReturn(newLoc);
        when(locations.saveAndFlush(oldDefault)).thenReturn(oldDefault);

        CreateStockLocationRequest req = new CreateStockLocationRequest(
                "LOC-001", "Main Warehouse", LocationType.WAREHOUSE, "BRANCH-UID", true, null);

        service.create(req);

        // saveAndFlush on the OLD default must be called BEFORE save on the new location
        InOrder order = inOrder(locations);
        order.verify(locations).saveAndFlush(oldDefault);
        order.verify(locations).save(any(StockLocation.class));
    }

    @Test
    void create_makeDefault_noExistingDefault_doesNotCallSaveAndFlush() {
        // No existing default
        when(locations.findByCompanyIdAndBranchIdAndIsDefaultTrue(COMPANY_ID, BRANCH_ID))
                .thenReturn(Optional.empty());

        StockLocation newLoc = stubNewLocation(true);
        when(locations.save(any(StockLocation.class))).thenReturn(newLoc);

        CreateStockLocationRequest req = new CreateStockLocationRequest(
                "LOC-002", "Secondary Store", LocationType.STORE, "BRANCH-UID", true, null);

        service.create(req);

        // No old default to flush
        verify(locations, never()).saveAndFlush(any());
        verify(locations).save(any(StockLocation.class));
    }

    @Test
    void create_notMakeDefault_doesNotTouchExistingDefault() {
        StockLocation newLoc = stubNewLocation(false);
        when(locations.save(any(StockLocation.class))).thenReturn(newLoc);

        CreateStockLocationRequest req = new CreateStockLocationRequest(
                "LOC-003", "Quarantine Area", LocationType.QUARANTINE, "BRANCH-UID", false, null);

        service.create(req);

        // findByCompanyIdAndBranchIdAndIsDefaultTrue must NOT be called when makeDefault=false
        verify(locations, never()).findByCompanyIdAndBranchIdAndIsDefaultTrue(any(), any());
        verify(locations, never()).saveAndFlush(any());
    }

    // -------------------------------------------------------------------------
    // Error-message-hygiene defect D2: duplicate code (real unique key: company_id, code —
    // uq_stock_location_company_code) must throw a friendly ConflictException naming the
    // clashing code, pre-checked before save, never the generic DB-constraint catch-all.
    // -------------------------------------------------------------------------

    @Test
    void create_duplicateCode_throwsFriendlyConflict() {
        when(locations.existsByCompanyIdAndCode(COMPANY_ID, "LOC-001")).thenReturn(true);

        CreateStockLocationRequest req = new CreateStockLocationRequest(
                "LOC-001", "Main Warehouse", LocationType.WAREHOUSE, "BRANCH-UID", false, null);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(ConflictException.class)
                .hasMessage("A stock location with code LOC-001 already exists in this company.");

        verify(locations, never()).save(any());
    }

    @Test
    void create_uniqueCode_doesNotThrow() {
        when(locations.existsByCompanyIdAndCode(COMPANY_ID, "LOC-999")).thenReturn(false);
        StockLocation newLoc = stubNewLocation(false);
        when(locations.save(any(StockLocation.class))).thenReturn(newLoc);

        CreateStockLocationRequest req = new CreateStockLocationRequest(
                "LOC-999", "New Store", LocationType.STORE, "BRANCH-UID", false, null);

        service.create(req);

        verify(locations).save(any(StockLocation.class));
    }

    // -------------------------------------------------------------------------
    // Branch-filtered list: an explicit branchUid lists that branch (not just the
    // caller's active branch) so a location created for any branch is findable.
    // -------------------------------------------------------------------------

    private static final Long OTHER_BRANCH_ID = 30L;
    private static final Pageable PAGEABLE     = PageRequest.of(0, 20);

    @Test
    void listForBranch_noBranchUid_usesActiveBranch() {
        when(locations.findByCompanyIdAndBranchId(COMPANY_ID, BRANCH_ID, PAGEABLE))
                .thenReturn(Page.empty(PAGEABLE));

        service.listForBranch(null, PAGEABLE);

        // Active branch from the principal, never the assignment-resolved path.
        verify(locations).findByCompanyIdAndBranchId(COMPANY_ID, BRANCH_ID, PAGEABLE);
        verify(branches, never()).findByUid(any());
    }

    @Test
    void listForBranch_withBranchUid_listsThatBranch_whenAssigned() {
        Company company = mock(Company.class);
        when(company.getId()).thenReturn(COMPANY_ID);
        Branch other = mock(Branch.class);
        when(other.getId()).thenReturn(OTHER_BRANCH_ID);
        when(other.getCompany()).thenReturn(company);
        when(branches.findByUid("OTHER-BRANCH-UID")).thenReturn(Optional.of(other));
        // Non-root caller is actively assigned to the requested branch. Since P3-14 (ADR-0062) the
        // service consults the REVOCATION-AWARE finder, so stubbing the old one would leave the
        // service seeing no assignment at all — the failure this stub used to hide.
        when(userBranches.findByUserIdAndBranchIdAndRevokedAtIsNullAndActiveTrue(
                USER_ID, OTHER_BRANCH_ID))
                .thenReturn(Optional.of(mock(UserBranch.class)));
        when(locations.findByCompanyIdAndBranchId(COMPANY_ID, OTHER_BRANCH_ID, PAGEABLE))
                .thenReturn(Page.empty(PAGEABLE));

        service.listForBranch("OTHER-BRANCH-UID", PAGEABLE);

        // Lists the REQUESTED branch, not the active one.
        verify(locations).findByCompanyIdAndBranchId(COMPANY_ID, OTHER_BRANCH_ID, PAGEABLE);
    }

    @Test
    void listForBranch_withBranchUid_forbidden_whenNotAssigned() {
        Company company = mock(Company.class);
        when(company.getId()).thenReturn(COMPANY_ID);
        Branch other = mock(Branch.class);
        when(other.getId()).thenReturn(OTHER_BRANCH_ID);
        when(other.getCompany()).thenReturn(company);
        when(branches.findByUid("OTHER-BRANCH-UID")).thenReturn(Optional.of(other));
        // Same company (assertCanActIn passes) but NOT assigned to the branch — expressed against
        // the revocation-aware finder, which is what the service now calls (P3-14).
        when(userBranches.findByUserIdAndBranchIdAndRevokedAtIsNullAndActiveTrue(
                USER_ID, OTHER_BRANCH_ID))
                .thenReturn(Optional.empty());

        org.junit.jupiter.api.Assertions.assertThrows(ForbiddenException.class,
                () -> service.listForBranch("OTHER-BRANCH-UID", PAGEABLE));

        verify(locations, never()).findByCompanyIdAndBranchId(any(), any(), any());
    }

    // -------------------------------------------------------------------------
    // Van/agent assignment (ADR-0051 D-8.4): settable only on VAN, one active van per agent,
    // agent must be same company.
    // -------------------------------------------------------------------------

    @Test
    void create_agentUid_onNonVanLocation_rejected() {
        CreateStockLocationRequest req = new CreateStockLocationRequest(
                "LOC-010", "Main Warehouse", LocationType.WAREHOUSE, "BRANCH-UID", false, "AGENT-UID-1");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(IllegalArgumentException.class);

        verify(locations, never()).save(any());
    }

    @Test
    void create_agentUid_onVanLocation_resolvesAndSetsAgent() {
        when(agentService.getByUid("AGENT-UID-1")).thenReturn(agentDto(500L, COMPANY_ID, "AGENT-UID-1"));
        when(locations.existsByAgentIdAndStatusAndIdNot(500L, MasterStatus.ACTIVE, -1L)).thenReturn(false);
        StockLocation newLoc = stubNewLocation(false);
        when(locations.save(any(StockLocation.class))).thenReturn(newLoc);

        CreateStockLocationRequest req = new CreateStockLocationRequest(
                "LOC-011", "Van 1", LocationType.VAN, "BRANCH-UID", false, "AGENT-UID-1");

        service.create(req);

        ArgumentCaptor<StockLocation> captor = ArgumentCaptor.forClass(StockLocation.class);
        verify(locations).save(captor.capture());
        assertThat(captor.getValue().getAgentId()).isEqualTo(500L);
    }

    @Test
    void create_agentUid_alreadyActiveOnAnotherVan_conflict() {
        when(agentService.getByUid("AGENT-UID-1")).thenReturn(agentDto(500L, COMPANY_ID, "AGENT-UID-1"));
        when(locations.existsByAgentIdAndStatusAndIdNot(500L, MasterStatus.ACTIVE, -1L)).thenReturn(true);

        CreateStockLocationRequest req = new CreateStockLocationRequest(
                "LOC-012", "Van 2", LocationType.VAN, "BRANCH-UID", false, "AGENT-UID-1");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(ConflictException.class);

        verify(locations, never()).save(any());
    }

    @Test
    void create_agentUid_differentCompany_rejected() {
        when(agentService.getByUid("AGENT-UID-1")).thenReturn(agentDto(500L, 999L, "AGENT-UID-1"));

        CreateStockLocationRequest req = new CreateStockLocationRequest(
                "LOC-013", "Van 3", LocationType.VAN, "BRANCH-UID", false, "AGENT-UID-1");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(IllegalArgumentException.class);

        verify(locations, never()).save(any());
    }

    @Test
    void update_changingAwayFromVan_autoClearsAgent() {
        StockLocation existing = mock(StockLocation.class);
        when(existing.getId()).thenReturn(700L);
        when(existing.getUid()).thenReturn("VAN-UID-1");
        when(existing.getCompanyId()).thenReturn(COMPANY_ID);
        when(existing.getBranchId()).thenReturn(BRANCH_ID);
        when(existing.getLocationType()).thenReturn(LocationType.WAREHOUSE); // after update() applies the new type
        when(existing.getStatus()).thenReturn(MasterStatus.ACTIVE);
        when(locations.findByUid("VAN-UID-1")).thenReturn(Optional.of(existing));

        UpdateStockLocationRequest req = new UpdateStockLocationRequest(
                "Now a warehouse", LocationType.WAREHOUSE, null);

        service.update("VAN-UID-1", req);

        verify(existing).setAgentId(null);
    }

    // -------------------------------------------------------------------------
    // STK-07 / STK-23: the in-transit location is system-managed
    // -------------------------------------------------------------------------

    private StockLocation stubTransit() {
        StockLocation transit = mock(StockLocation.class);
        when(transit.getId()).thenReturn(900L);
        when(transit.getUid()).thenReturn("TRANSIT-UID");
        when(transit.getCompanyId()).thenReturn(COMPANY_ID);
        when(transit.getBranchId()).thenReturn(BRANCH_ID);
        when(transit.getCode()).thenReturn("TRANSIT-BR01");
        when(transit.getName()).thenReturn("In-Transit");
        when(transit.getLocationType()).thenReturn(LocationType.OTHER);
        when(transit.isDefault()).thenReturn(false);
        when(transit.getStatus()).thenReturn(MasterStatus.ACTIVE);
        when(locations.findByUid("TRANSIT-UID")).thenReturn(Optional.of(transit));
        return transit;
    }

    private void branchLocations(StockLocation... locs) {
        when(locations.findByCompanyIdAndBranchIdAndStatusOrderByCodeAsc(
                COMPANY_ID, BRANCH_ID, MasterStatus.ACTIVE)).thenReturn(List.of(locs));
    }

    @Test
    void deactivate_transitLocation_refused_stk07() {
        StockLocation transit = stubTransit();
        branchLocations(transit);

        assertThatThrownBy(() -> service.deactivate("TRANSIT-UID"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("in-transit");
        verify(transit, never()).deactivate(any());
    }

    @Test
    void deactivate_locationHoldingStock_refused_stk20() {
        StockLocation back = stubNewLocation(false);
        when(locations.findByUid("LOC-UID-001")).thenReturn(Optional.of(back));
        when(locations.hasNonZeroOnHand(200L)).thenReturn(true);

        assertThatThrownBy(() -> service.deactivate("LOC-UID-001"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("still holds stock");
        verify(back, never()).deactivate(any());
    }

    @Test
    void deactivate_emptyLocation_allowed_stk20() {
        StockLocation back = stubNewLocation(false);
        when(locations.findByUid("LOC-UID-001")).thenReturn(Optional.of(back));
        when(locations.hasNonZeroOnHand(200L)).thenReturn(false);

        service.deactivate("LOC-UID-001");

        verify(back).deactivate(USER_ID);
    }

    @Test
    void setDefault_transitLocation_refused_stk07() {
        StockLocation transit = stubTransit();
        branchLocations(transit);

        assertThatThrownBy(() -> service.setDefault("TRANSIT-UID"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("in-transit");
    }

    @Test
    void update_transitLocation_retype_refused_but_rename_allowed_stk07() {
        StockLocation transit = stubTransit();
        branchLocations(transit);

        assertThatThrownBy(() -> service.update("TRANSIT-UID",
                new UpdateStockLocationRequest("Bond store", LocationType.WAREHOUSE, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("in-transit");

        service.update("TRANSIT-UID",
                new UpdateStockLocationRequest("Goods on the road", LocationType.OTHER, null));
        verify(transit).update("Goods on the road", LocationType.OTHER, USER_ID);
    }

    @Test
    void create_transitPrefixedCode_whenBranchAlreadyHasTransit_refused_stk07() {
        StockLocation transit = stubTransit();
        branchLocations(transit);

        assertThatThrownBy(() -> service.create(new CreateStockLocationRequest(
                "TRANSIT-EXTRA", "Extra", LocationType.OTHER, "BRANCH-UID", false, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("reserved");
        verify(locations, never()).save(any());
    }

    @Test
    void activeForBranch_omitsTransitLocation_stk23() {
        StockLocation transit = stubTransit();
        StockLocation main = stubNewLocation(true);
        branchLocations(main, transit);

        List<StockLocationDto> result = service.activeForBranch("BRANCH-UID");

        assertThat(result).extracting(StockLocationDto::uid).containsExactly("LOC-UID-001");
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private AgentDto agentDto(Long id, Long companyId, String uid) {
        return new AgentDto(id, uid, companyId, "AGT-001", PartyType.BUSINESS, "Test Agent",
                "Test Agent Ltd", "TIN123", false, null, null, null, null, null, null, null,
                null, null, null, AgentKind.EXTERNAL, null, null, null,
                MasterStatus.ACTIVE, 0L, null, null, null, null);
    }

    private StockLocation stubNewLocation(boolean isDefault) {
        StockLocation loc = mock(StockLocation.class);
        when(loc.getId()).thenReturn(200L);
        when(loc.getUid()).thenReturn("LOC-UID-001");
        when(loc.getCompanyId()).thenReturn(COMPANY_ID);
        when(loc.getBranchId()).thenReturn(BRANCH_ID);
        when(loc.getCode()).thenReturn("LOC-001");
        when(loc.getName()).thenReturn("Main Warehouse");
        when(loc.getLocationType()).thenReturn(LocationType.WAREHOUSE);
        when(loc.isDefault()).thenReturn(isDefault);
        when(loc.getStatus()).thenReturn(com.erp.platform.common.domain.MasterStatus.ACTIVE);
        return loc;
    }
}
