package com.erp.modules.ap.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.ap.domain.dto.ApDebitNotePrintDto;
import com.erp.modules.ap.domain.entity.ApDebitNote;
import com.erp.modules.ap.domain.entity.ApDebitNoteAllocation;
import com.erp.modules.ap.domain.entity.SupplierBill;
import com.erp.modules.ap.domain.enums.ApDebitNoteStatus;
import com.erp.modules.ap.repository.ApDebitNoteAllocationRepository;
import com.erp.modules.ap.repository.ApDebitNoteRepository;
import com.erp.modules.ap.repository.SupplierBillRepository;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.domain.entity.Supplier;
import com.erp.modules.parties.repository.SupplierRepository;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.money.CurrencyCode;
import com.erp.platform.common.money.CurrencyConversionService;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** P-22: what the printed AP debit note is assembled from, all read within the note's company. */
class ApDebitNotePrintTest {

    private final ApDebitNoteRepository notes = mock(ApDebitNoteRepository.class);
    private final ApDebitNoteAllocationRepository allocations = mock(ApDebitNoteAllocationRepository.class);
    private final SupplierBillRepository bills = mock(SupplierBillRepository.class);
    private final SupplierRepository suppliers = mock(SupplierRepository.class);
    private final ScopeGuard scopeGuard = mock(ScopeGuard.class);

    private final ApDebitNoteServiceImpl service = new ApDebitNoteServiceImpl(notes, allocations,
            bills, mock(CompanyRepository.class), suppliers, mock(ApBillNumberGenerator.class),
            mock(GLPostingService.class), mock(GLConfigResolver.class),
            mock(CurrencyConversionService.class), scopeGuard, mock(AuditService.class));

    private ApDebitNote note(String reason, Long billId) {
        ApDebitNote n = mock(ApDebitNote.class);
        when(n.getId()).thenReturn(1L);
        when(n.getUid()).thenReturn("DN-UID");
        when(n.getCompanyId()).thenReturn(10L);
        when(n.getSupplierId()).thenReturn(5L);
        when(n.getSupplierBillId()).thenReturn(billId);
        when(n.getDebitNoteNumber()).thenReturn("DN-0009");
        when(n.getNoteDate()).thenReturn(LocalDate.of(2026, 12, 1));
        when(n.getStatus()).thenReturn(ApDebitNoteStatus.PARTIAL);
        when(n.getCurrency()).thenReturn(CurrencyCode.of("TZS"));
        when(n.getReason()).thenReturn(reason);
        when(n.getNetAmount()).thenReturn(new BigDecimal("72000"));
        when(n.getVatAmount()).thenReturn(new BigDecimal("12960"));
        when(n.getAmount()).thenReturn(new BigDecimal("84960"));
        when(n.getUnappliedAmount()).thenReturn(new BigDecimal("4960"));
        when(notes.findByUid("DN-UID")).thenReturn(Optional.of(n));
        return n;
    }

    private static SupplierBill bill(String number, String supplierInvoiceNo) {
        SupplierBill b = mock(SupplierBill.class);
        when(b.getBillNumber()).thenReturn(number);
        when(b.getSupplierInvoiceNo()).thenReturn(supplierInvoiceNo);
        return b;
    }

    @Test
    void printByUid_carriesTheSupplierIdentity_andEveryReference() {
        note("Purchase return PRET-0012 [01JABCDEFGHJKMNPQRSTVWXYZ0]: Damaged in transit", 31L);
        Supplier s = mock(Supplier.class);
        when(s.getDisplayName()).thenReturn("Mbasha Holdings Ltd");
        when(s.getTin()).thenReturn("109-876-543");
        when(s.getVrn()).thenReturn(" ");                      // blank VRN prints nothing
        when(s.getPhysicalAddress()).thenReturn("Plot 12, Nyerere Rd");
        when(s.getDistrict()).thenReturn("Ilala");
        when(s.getRegion()).thenReturn("Dar es Salaam");
        when(suppliers.findByCompanyIdAndIdIn(10L, List.of(5L))).thenReturn(List.of(s));
        SupplierBill raisedAgainst = bill("BILL-0031", "INV-778");
        when(bills.findByCompanyIdAndId(10L, 31L)).thenReturn(Optional.of(raisedAgainst));
        SupplierBill other = bill("BILL-0040", null);
        when(bills.findByCompanyIdAndId(10L, 40L)).thenReturn(Optional.of(other));
        ApDebitNoteAllocation a1 = mock(ApDebitNoteAllocation.class);
        when(a1.getSupplierBillId()).thenReturn(31L);
        ApDebitNoteAllocation a2 = mock(ApDebitNoteAllocation.class);
        when(a2.getSupplierBillId()).thenReturn(40L);
        when(allocations.findByDebitNoteId(1L)).thenReturn(List.of(a1, a2));

        ApDebitNotePrintDto p = service.printByUid("DN-UID");

        assertThat(p.supplierName()).isEqualTo("Mbasha Holdings Ltd");
        assertThat(p.supplierTin()).isEqualTo("109-876-543");
        assertThat(p.supplierVrn()).isNull();
        assertThat(p.supplierAddressLines())
                .containsExactly("Plot 12, Nyerere Rd", "Ilala, Dar es Salaam");
        assertThat(p.billNumber()).isEqualTo("BILL-0031");
        assertThat(p.supplierInvoiceNo()).isEqualTo("INV-778");
        assertThat(p.appliedToBills()).containsExactly("BILL-0031", "BILL-0040");
        assertThat(p.purchaseReturnNumber()).isEqualTo("PRET-0012");
        // The internal uid the return wrote into the reason never reaches paper.
        assertThat(p.reason()).isEqualTo("Purchase return PRET-0012: Damaged in transit");
        assertThat(p.currency()).isEqualTo("TZS");
        assertThat(p.amount()).isEqualByComparingTo("84960");
    }

    /** #563 W19: notes raised now carry no record id; the return's number is still found. */
    @Test
    void printByUid_readsTheReturnNumber_fromAReasonWithoutARecordId() {
        note("Purchase return PRET-0013: Torn: two bags", null);
        when(suppliers.findByCompanyIdAndIdIn(10L, List.of(5L))).thenReturn(List.of());
        when(allocations.findByDebitNoteId(1L)).thenReturn(List.of());

        ApDebitNotePrintDto p = service.printByUid("DN-UID");

        assertThat(p.purchaseReturnNumber()).isEqualTo("PRET-0013");
        assertThat(p.reason()).isEqualTo("Purchase return PRET-0013: Torn: two bags");
    }

    @Test
    void printByUid_standaloneNote_hasNoReturnOrBill() {
        note("Short delivery", null);
        when(suppliers.findByCompanyIdAndIdIn(10L, List.of(5L))).thenReturn(List.of());
        when(allocations.findByDebitNoteId(1L)).thenReturn(List.of());

        ApDebitNotePrintDto p = service.printByUid("DN-UID");

        assertThat(p.purchaseReturnNumber()).isNull();
        assertThat(p.billNumber()).isNull();
        assertThat(p.reason()).isEqualTo("Short delivery");
        assertThat(p.supplierAddressLines()).isEmpty();
    }

    @Test
    void printByUid_otherTenantsNote_isRefused() {
        note("x", null);
        doThrow(ForbiddenException.notPermitted()).when(scopeGuard).assertCanActIn(any(), eq(10L));

        assertThatThrownBy(() -> service.printByUid("DN-UID")).isInstanceOf(ForbiddenException.class);
    }
}
