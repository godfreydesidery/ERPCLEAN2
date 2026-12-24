package com.erp.modules.bi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.bi.domain.dto.PeriodCloseCheckDto;
import com.erp.modules.bi.domain.dto.PeriodCloseCheckItemDto;
import com.erp.modules.bi.domain.enums.CloseCheckSeverity;
import com.erp.modules.fixedassets.domain.enums.FixedAssetStatus;
import com.erp.modules.fixedassets.service.DepreciationRunService;
import com.erp.modules.fixedassets.service.FixedAssetService;
import com.erp.modules.gl.domain.dto.ClosePeriodRequest;
import com.erp.modules.gl.domain.dto.FiscalPeriodDto;
import com.erp.modules.gl.domain.dto.PeriodCloseOverride;
import com.erp.modules.gl.domain.enums.PeriodStatus;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlPostingExceptionService;
import com.erp.modules.sales.service.PosOfflineSyncService;
import com.erp.modules.sales.service.PosSessionService;
import com.erp.modules.tax.domain.dto.VatReturnDto;
import com.erp.modules.tax.domain.enums.VatReturnStatus;
import com.erp.modules.tax.service.VatReturnService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.events.StuckDomainEventService;
import com.erp.platform.events.StuckDomainEventSummaryDto;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/** G-32: the period-close checklist — each check, one failing check isolated, and the close guard. */
class PeriodCloseCheckServiceTest {

    private static final LocalDate START = LocalDate.of(2026, 11, 1);
    private static final LocalDate END = LocalDate.of(2026, 11, 30);

    private final FiscalCalendarService periods = mock(FiscalCalendarService.class);
    private final GlPostingExceptionService exceptions = mock(GlPostingExceptionService.class);
    private final StuckDomainEventService events = mock(StuckDomainEventService.class);
    private final PosSessionService sessions = mock(PosSessionService.class);
    private final PosOfflineSyncService offline = mock(PosOfflineSyncService.class);
    private final DepreciationRunService depreciation = mock(DepreciationRunService.class);
    private final FixedAssetService assets = mock(FixedAssetService.class);
    private final VatReturnService vat = mock(VatReturnService.class);

    private final PeriodCloseCheckServiceImpl service = new PeriodCloseCheckServiceImpl(periods,
            exceptions, events, sessions, offline, depreciation, assets, vat);

    @BeforeEach
    void period() {
        when(periods.getPeriodByUid("P11")).thenReturn(new FiscalPeriodDto(
                40L, "P11", 1L, 7L, 11, START, END, PeriodStatus.OPEN, null));
    }

    private static VatReturnDto vatReturn(String number, VatReturnStatus status) {
        VatReturnDto r = mock(VatReturnDto.class);
        when(r.periodStart()).thenReturn(START);
        when(r.periodEnd()).thenReturn(END);
        when(r.status()).thenReturn(status);
        when(r.returnNumber()).thenReturn(number);
        return r;
    }

    private static Map<String, PeriodCloseCheckItemDto> byCode(PeriodCloseCheckDto dto) {
        return dto.items().stream()
                .collect(Collectors.toMap(PeriodCloseCheckItemDto::code, Function.identity()));
    }

    @Test
    void everythingInOrderIsAllOk() {
        when(exceptions.list(eq(1L), isNull(), eq(START), eq(END), eq(false), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 1), 0));
        when(events.summary(1L)).thenReturn(new StuckDomainEventSummaryDto(0, 0));
        when(sessions.countClosedNotReconciled(1L, START, END)).thenReturn(0L);
        when(offline.countOpenHeldSales(1L)).thenReturn(0L);
        when(depreciation.existsForPeriod(1L, 40L)).thenReturn(true);
        VatReturnDto filed = vatReturn("VAT-11", VatReturnStatus.FILED);
        when(vat.listByCompany(eq(1L), any())).thenReturn(new PageImpl<>(
                List.of(filed), PageRequest.of(0, 100), 1));

        PeriodCloseCheckDto dto = service.check("P11");

        assertThat(dto.warnings()).isZero();
        assertThat(dto.items()).hasSize(6)
                .allMatch(i -> i.severity() == CloseCheckSeverity.OK);
    }

    @Test
    void eachProblemIsAWarningWithItsCount() {
        when(exceptions.list(eq(1L), isNull(), eq(START), eq(END), eq(false), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 1), 4));
        when(events.summary(1L)).thenReturn(new StuckDomainEventSummaryDto(2, 1));
        when(sessions.countClosedNotReconciled(1L, START, END)).thenReturn(3L);
        when(offline.countOpenHeldSales(1L)).thenReturn(1L);
        when(depreciation.existsForPeriod(1L, 40L)).thenReturn(false);
        when(assets.listByCompany(eq(1L), eq(FixedAssetStatus.IN_SERVICE), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 1), 9));
        VatReturnDto draft = vatReturn("VAT-11", VatReturnStatus.DRAFT);
        when(vat.listByCompany(eq(1L), any())).thenReturn(new PageImpl<>(
                List.of(draft), PageRequest.of(0, 100), 1));

        Map<String, PeriodCloseCheckItemDto> items = byCode(service.check("P11"));

        assertThat(items.get("POSTING_EXCEPTIONS").count()).isEqualTo(4);
        assertThat(items.get("FAILED_EVENTS").count()).isEqualTo(2);
        assertThat(items.get("POS_SESSIONS_UNRECONCILED").count()).isEqualTo(3);
        assertThat(items.get("OFFLINE_SALES_HELD").count()).isEqualTo(1);
        assertThat(items.get("VAT_RETURN").message()).contains("VAT-11");
        assertThat(items.values()).allMatch(i -> i.severity() == CloseCheckSeverity.WARNING);
    }

    @Test
    void noAssetsInServiceMeansNoDepreciationIsDue_andNoVatReturnIsOnlyANote() {
        when(depreciation.existsForPeriod(1L, 40L)).thenReturn(false);
        when(assets.listByCompany(eq(1L), eq(FixedAssetStatus.IN_SERVICE), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 1), 0));
        when(vat.listByCompany(eq(1L), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 100), 0));

        Map<String, PeriodCloseCheckItemDto> items = byCode(service.check("P11"));

        assertThat(items.get("DEPRECIATION_RUN").severity()).isEqualTo(CloseCheckSeverity.OK);
        assertThat(items.get("VAT_RETURN").severity()).isEqualTo(CloseCheckSeverity.INFO);
    }

    @Test
    void aCheckThatFailsIsReportedWithoutLosingTheOthers() {
        when(sessions.countClosedNotReconciled(1L, START, END))
                .thenThrow(new IllegalStateException("org.hibernate internal detail"));
        when(offline.countOpenHeldSales(1L)).thenReturn(2L);

        Map<String, PeriodCloseCheckItemDto> items = byCode(service.check("P11"));

        PeriodCloseCheckItemDto failed = items.get("POS_SESSIONS_UNRECONCILED");
        assertThat(failed.severity()).isEqualTo(CloseCheckSeverity.INFO);
        assertThat(failed.message()).isEqualTo("This check could not be run.");
        assertThat(items.get("OFFLINE_SALES_HELD").count()).isEqualTo(2);
    }

    // ---------------------------------------------------------------------------------------------
    // Owner ruling 2026-12-23: warnings block the close unless "Close anyway" + a reason
    // ---------------------------------------------------------------------------------------------

    /** One WARNING (a failed background update); every other check is left unmocked → INFO. */
    private void oneFailedEvent() {
        when(events.summary(1L)).thenReturn(new StuckDomainEventSummaryDto(2, 0));
    }

    @Test
    void close_withWarnings_isRefused_andNothingIsClosed() {
        oneFailedEvent();
        assertThatThrownBy(() -> service.closeWithChecks("P11", null))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("cannot be closed yet")
                .hasMessageContaining("background update")
                .hasMessageContaining("Close anyway");
        assertThatThrownBy(() -> service.closeWithChecks("P11", new ClosePeriodRequest(false, "x")))
                .isInstanceOf(ConflictException.class);
        verify(periods, never()).closePeriod(any(String.class), any());
    }

    @Test
    void closeAnyway_needsAReason() {
        oneFailedEvent();
        assertThatThrownBy(() -> service.closeWithChecks("P11", new ClosePeriodRequest(true, "   ")))
                .isInstanceOf(ConflictException.class)
                .hasMessage(PeriodCloseCheckServiceImpl.REASON_REQUIRED);
        assertThatThrownBy(() -> service.closeWithChecks("P11",
                new ClosePeriodRequest(true, "x".repeat(ClosePeriodRequest.REASON_MAX + 1))))
                .isInstanceOf(ConflictException.class)
                .hasMessage(PeriodCloseCheckServiceImpl.REASON_TOO_LONG);
        verify(periods, never()).closePeriod(any(String.class), any());
    }

    @Test
    void closeAnyway_withAReason_closes_carryingTheReasonAndTheWarningsIntoTheAudit() {
        oneFailedEvent();
        service.closeWithChecks("P11", new ClosePeriodRequest(true, "  Auditor signed off  "));

        org.mockito.ArgumentCaptor<PeriodCloseOverride> override =
                org.mockito.ArgumentCaptor.forClass(PeriodCloseOverride.class);
        verify(periods).closePeriod(eq("P11"), override.capture());
        assertThat(override.getValue().reason()).isEqualTo("Auditor signed off");
        assertThat(override.getValue().warnings()).singleElement()
                .asString().contains("background update");
    }

    @Test
    void aCleanChecklist_closesWithoutAnOverride() {
        // Nothing mocked: every check is "could not be checked" (INFO), none is a WARNING.
        service.closeWithChecks("P11", null);
        verify(periods).closePeriod("P11", (PeriodCloseOverride) null);
    }

    @Test
    void anAlreadyClosedPeriod_saysSo_beforeAnyChecklist() {
        when(periods.getPeriodByUid("P11")).thenReturn(new FiscalPeriodDto(
                40L, "P11", 1L, 7L, 11, START, END, PeriodStatus.CLOSED, null));
        oneFailedEvent();
        assertThatThrownBy(() -> service.closeWithChecks("P11", null))
                .isInstanceOf(ConflictException.class)
                .hasMessage(PeriodCloseCheckServiceImpl.ALREADY_CLOSED);
    }
}
