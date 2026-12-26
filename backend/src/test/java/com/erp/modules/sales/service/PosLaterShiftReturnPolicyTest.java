package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.sales.domain.dto.PosSaleReturnRequest;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesSettings;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.SalesSettingsRepository;
import com.erp.modules.stock.service.StockLocationService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.time.CompanyCalendar;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ADR-0080: when a later shift may take a sale's items back. */
class PosLaterShiftReturnPolicyTest {

    private static final ZoneId DAR = ZoneId.of("Africa/Dar_es_Salaam");   // UTC+3

    private final SalesSettingsRepository settings = mock(SalesSettingsRepository.class);
    private final PosSessionRepository sessions = mock(PosSessionRepository.class);
    private final StockLocationService stock = mock(StockLocationService.class);
    private final SalesSettings row = new SalesSettings(1L, null);
    private final SalesInvoice sale = mock(SalesInvoice.class);
    private final PosSession own = session("OWN", 1L, 2L);

    @BeforeEach
    void setUp() {
        when(settings.findByCompanyId(1L)).thenReturn(Optional.of(row));
        when(sale.getCompanyId()).thenReturn(1L);
        when(sale.getBranchId()).thenReturn(2L);
        when(sessions.findByUid("OWN")).thenReturn(Optional.of(own));
        row.setPosReturnDays(7);
    }

    private PosSession session(String uid, Long companyId, Long branchId) {
        PosSession s = mock(PosSession.class);
        when(s.getUid()).thenReturn(uid);
        when(s.getCompanyId()).thenReturn(companyId);
        when(s.getBranchId()).thenReturn(branchId);
        when(s.getStatus()).thenReturn(PosSessionStatus.OPEN);
        return s;
    }

    private PosLaterShiftReturnPolicy at(String now) {
        return new PosLaterShiftReturnPolicy(settings, sessions,
                CompanyCalendar.fixed(DAR, Clock.fixed(Instant.parse(now), ZoneId.of("UTC"))), stock);
    }

    @Test
    void switchedOff_isTheSameShiftRule() {
        var policy = at("2026-12-10T09:00:00Z");
        assertThat(policy.laterShift(sale, "OWN")).isSameAs(own);
        row.setPosReturnDays(0);
        assertThat(policy.laterShift(sale, "OWN")).isNull();
        row.setPosReturnDays(null);
        assertThat(policy.laterShift(sale, "OWN")).isNull();
        when(settings.findByCompanyId(1L)).thenReturn(Optional.empty());
        assertThat(policy.laterShift(sale, "OWN")).isNull();
    }

    @Test
    void anotherCompanysSession_readsAsNotFound() {
        PosSession foreign = session("FOREIGN", 9L, 2L);
        when(sessions.findByUid("FOREIGN")).thenReturn(Optional.of(foreign));
        assertThatThrownBy(() -> at("2026-12-10T09:00:00Z").laterShift(sale, "FOREIGN"))
                .isInstanceOf(ConflictException.class);
    }

    /**
     * Sold 22:30 UTC on 1 December = 01:30 on the 2nd in the shop. With 7 days the last day is the
     * 9th, shop time: up to 20:59:59 UTC on the 9th.
     */
    @Test
    void daysAreCountedInTheCompanysTimeZone() {
        when(sale.getFinalisedAt()).thenReturn(Instant.parse("2026-12-01T22:30:00Z"));
        assertThat(at("2026-12-09T20:59:59Z").blockedReason(sale, own)).isNull();
        assertThat(at("2026-12-09T21:00:00Z").blockedReason(sale, own))
                .isEqualTo("This sale is too old to return at the till. Items can be returned up to "
                        + "7 days after the sale.");
        row.setPosReturnDays(1);
        assertThat(at("2026-12-03T20:59:59Z").blockedReason(sale, own)).isNull();
        assertThat(at("2026-12-03T21:00:00Z").blockedReason(sale, own)).contains("up to 1 day after");
    }

    @Test
    void anotherBranchOrAClosedShift_isBlocked() {
        when(sale.getFinalisedAt()).thenReturn(Instant.parse("2026-12-10T08:00:00Z"));
        var policy = at("2026-12-10T09:00:00Z");
        assertThat(policy.blockedReason(sale, own)).isNull();
        assertThat(policy.blockedReason(sale, session("X", 1L, 3L))).contains("another branch");
        when(own.getStatus()).thenReturn(PosSessionStatus.CLOSED);
        assertThat(policy.blockedReason(sale, own)).startsWith("Your till session is closed.");
    }

    /** A till that predates ADR-0080 sends neither field. */
    @Test
    void anOldRequestBodyStillReads() throws Exception {
        PosSaleReturnRequest old = new ObjectMapper().readValue("""
                {"reason":"wrong size","authorisedByUid":null,
                 "lines":[{"invoiceLineUid":"L1","qty":1}]}""", PosSaleReturnRequest.class);
        assertThat(old.sessionUid()).isNull();
        assertThat(old.lines().get(0).isDamaged()).isFalse();
    }
}
