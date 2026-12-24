package com.erp.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.ar.domain.dto.ArReconciliationDto;
import com.erp.modules.ar.domain.dto.ArUnconvertedAmountDto;
import com.erp.modules.bi.domain.dto.AuditPackDto;
import com.erp.modules.bi.domain.dto.AuditPackSectionDto;
import com.erp.modules.bi.domain.enums.AuditPackSection;
import com.erp.modules.bi.service.AuditPackService;
import com.erp.modules.gl.domain.dto.TrialBalanceRangeDto;
import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularXlsxRenderer;
import com.erp.modules.reporting.export.TabularXlsxRenderer.NamedSheet;
import com.erp.platform.security.PermissionChecks;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;

/** G-59: the audit pack workbook — sheets, the Contents page, and per-section permissions. */
class AuditPackControllerTest {

    private static final ZonedDateTime NOW =
            ZonedDateTime.of(2026, 12, 23, 9, 0, 0, 0, ZoneId.of("Africa/Dar_es_Salaam"));
    private static final LocalDate FROM = LocalDate.of(2026, 11, 1);
    private static final LocalDate TO = LocalDate.of(2026, 11, 30);
    private static final ExportLetterhead.Letterhead HEAD = new ExportLetterhead.Letterhead(
            new ReportCompanyHeaderDto("Acme Ltd", null, null, null, null, null, null,
                    null, null, null, null), null);

    private static AuditPackDto pack() {
        TrialBalanceRangeDto tb = new TrialBalanceRangeDto(1L, null, "TZS", FROM, TO, null, null,
                FROM + " to " + TO, List.of(new TrialBalanceRangeDto.Row(1L, "a1", "1200",
                        "Debtors", null, null, new BigDecimal("100.00"), BigDecimal.ZERO,
                        new BigDecimal("50.00"), BigDecimal.ZERO, new BigDecimal("150.00"),
                        BigDecimal.ZERO)),
                new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("50.00"),
                BigDecimal.ZERO, new BigDecimal("150.00"), new BigDecimal("150.00"), "");
        ArReconciliationDto ar = new ArReconciliationDto(1L, new BigDecimal("150.00"),
                new BigDecimal("140.00"), new BigDecimal("10.00"), "TZS",
                List.of(new ArUnconvertedAmountDto("USD", new BigDecimal("5.00"), 1)), TO);
        return new AuditPackDto(1L, FROM, TO, List.of(
                new AuditPackSectionDto(AuditPackSection.TRIAL_BALANCE, "Trial balance", true,
                        "Closing balances as at " + TO + "."),
                new AuditPackSectionDto(AuditPackSection.AR_RECONCILIATION,
                        "AR control reconciliation", true, "As at " + TO + "."),
                new AuditPackSectionDto(AuditPackSection.PAYROLL_RECONCILIATION,
                        "Payroll to GL reconciliation", false,
                        "Left out: you do not have permission to view this report.")),
                tb, null, ar, null, null, null, null, null, false);
    }

    @Test
    void onlyProducedSectionsGetASheet_afterTheContentsPage() {
        List<NamedSheet> sheets = AuditPackController.sheets(pack(), HEAD, NOW);

        assertThat(sheets).extracting(NamedSheet::name)
                .containsExactly("Contents", "Trial Balance", "AR Reconciliation");
    }

    @Test
    void contentsListsEverySection_includingTheOnesLeftOut_andWhy() {
        TabularRenderModel contents = AuditPackController.sheets(pack(), HEAD, NOW).get(0).model();

        assertThat(contents.rows()).hasSize(3);
        assertThat(contents.rows().get(2)).containsExactly("Payroll to GL reconciliation", "No",
                "Left out: you do not have permission to view this report.");
        assertThat(contents.headerLines()).contains("Acme Ltd",
                "Period: " + FROM + " to " + TO);
    }

    @Test
    void reconciliationSheetSaysAsAtAndVerdict_andListsWhatItLeftOut() {
        TabularRenderModel ar = AuditPackController.sheets(pack(), HEAD, NOW).get(2).model();

        assertThat(ar.headerLines()).contains("As at: " + TO,
                "NOT reconciled: out by 10.00.");
        assertThat(ar.rows().get(2)).containsExactly("Difference (sub-ledger less GL)", "10.00");
        assertThat(ar.footerLines()).anyMatch(l -> l.contains("USD 5.00"));
    }

    @Test
    void trialBalanceSheetCarriesOpeningMovementClosing_andBalancedLine() {
        TabularRenderModel tb = AuditPackController.sheets(pack(), HEAD, NOW).get(1).model();

        assertThat(tb.columns()).hasSize(9);
        assertThat(tb.rows().get(0)).containsExactly("1200", "Debtors", "", "100.00", "",
                "50.00", "", "150.00", "");
        assertThat(tb.headerLines())
                .contains("Balanced: total closing debits equal total closing credits.");
    }

    @Test
    void sectionsArePassedOnOnlyWhenTheCallerHoldsTheirScreenPermissions() {
        AuditPackService service = mock(AuditPackService.class);
        PermissionChecks perm = mock(PermissionChecks.class);
        ExportLetterhead letterhead = mock(ExportLetterhead.class);
        when(perm.has("GL.VIEW")).thenReturn(true);
        when(perm.has("AR.VIEW")).thenReturn(true);
        when(letterhead.forCompany(1L)).thenReturn(HEAD);
        when(letterhead.now(1L)).thenReturn(NOW);
        when(service.assemble(eq(1L), eq(FROM), eq(TO), any())).thenReturn(pack());

        ResponseEntity<byte[]> response = new AuditPackController(service,
                new TabularXlsxRenderer(), letterhead, perm).export(1L, FROM, TO);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<AuditPackSection>> allowed = ArgumentCaptor.forClass(Set.class);
        verify(service).assemble(eq(1L), eq(FROM), eq(TO), allowed.capture());
        assertThat(allowed.getValue()).isEqualTo(EnumSet.of(AuditPackSection.TRIAL_BALANCE,
                AuditPackSection.JOURNAL_DAY_BOOK, AuditPackSection.AR_RECONCILIATION,
                AuditPackSection.POSTING_EXCEPTIONS));
        assertThat(response.getBody()).isNotEmpty();
        assertThat(response.getHeaders().getContentDisposition().getFilename())
                .isEqualTo("audit-pack-2026-11-01-to-2026-11-30.xlsx");
    }
}
