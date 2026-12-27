package com.erp.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.sales.domain.dto.LateSyncedSalesDto;
import com.erp.modules.sales.domain.dto.PayoutSubtotalDto;
import com.erp.modules.sales.domain.dto.SessionReportDto;
import com.erp.modules.sales.domain.dto.TenderSubtotalDto;
import com.erp.modules.sales.domain.dto.ZReadBreakdownDto;
import com.erp.modules.sales.domain.dto.ZReadDto;
import com.erp.modules.sales.domain.enums.PosPayoutType;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The Session Report document: every section, in the Flash report's four columns. */
class PosSessionReportLayoutTest {

    private static final ZonedDateTime NOW =
            ZonedDateTime.of(2026, 12, 2, 23, 0, 0, 0, ZoneId.of("Africa/Dar_es_Salaam"));

    @Test
    void reconciledSession_printsEverySection_withSessionHeadAndOpenBills() {
        TabularRenderModel m = PosSessionReportController.sessionDocument(
                report(PosSessionStatus.RECONCILED, false, "2026-12-02T19:00:00Z"), null, NOW);

        assertThat(m.title()).isEqualTo("Session Report");
        assertThat(m.headerLines()).anyMatch(h -> h.startsWith("Session: POS-0042")
                && h.contains("Status: RECONCILED") && !h.contains("provisional"));
        assertThat(m.headerLines()).anyMatch(h -> h.contains("Till: Counter 1")
                && h.contains("Cashier: Farida"));
        // Times print in the company's zone: 19:00Z = 10:00 PM in Dar es Salaam.
        assertThat(m.headerLines()).anyMatch(h -> h.contains("Closed: 02-Dec-2026 10:00:00 PM"));

        List<String> labels = m.rows().stream().map(r -> r.get(0)).toList();
        assertThat(labels).containsSubsequence("SUMMARY", "PAYMENT TYPES", "CASH", "DEPARTMENTS",
                "CATEGORIES", "WAITERS", "ITEMS SOLD", "BILLS STILL OPEN AT CLOSE");
        assertThat(m.rows()).contains(List.of("Net sales", "118,000.00", "2", "sales"));
        // G-29 / POS-G18: the shift's voids and returns, counted and valued.
        assertThat(m.rows()).contains(List.of("Voided sales", "11,800.00", "1", "voids"));
        assertThat(m.rows()).contains(List.of("Returns refunded", "1,180.00", "2", "returns"));
        assertThat(m.rows()).contains(List.of("Mobile money", "18,000.00", "", ""));
        assertThat(m.rows()).contains(List.of("  Paid out", "2,000.00", "1", ""));
        assertThat(m.rows()).anyMatch(r -> r.get(0).equals("Jenifer") && r.get(1).equals("118,000.00")
                && r.get(2).equals("2") && r.get(3).contains("average 59,000.00")
                && r.get(3).contains("3 guests") && r.get(3).contains("1 items voided"));
        assertThat(m.rows()).contains(List.of("CAP  Cappuccino", "16,000.00", "2", "Cup"));
        assertThat(m.rows()).anyMatch(r -> r.get(0).startsWith("ORD-0009") && r.get(1).equals("51,000.00")
                && r.get(3).equals("bill printed"));
        assertThat(m.rows()).contains(List.of("Total open bills", "51,000.00", "2",
                "not in this session's sales"));
    }

    @Test
    void openSession_isMarkedProvisional_andListsTheBillsOpenNow() {
        TabularRenderModel m = PosSessionReportController.sessionDocument(
                report(PosSessionStatus.OPEN, true, null), null, NOW);

        assertThat(m.headerLines()).anyMatch(h -> h.contains("provisional"));
        assertThat(m.rows().stream().map(r -> r.get(0))).contains("BILLS OPEN NOW");
        assertThat(m.rows()).anyMatch(r -> r.get(0).equals("Counted") && r.get(3).equals("not counted yet"));
    }

    @Test
    void lateSyncedSales_printUnderTheVariance_withTheAdjustedOverShort() {
        SessionReportDto base = report(PosSessionStatus.RECONCILED, false, "2026-12-02T19:00:00Z");
        SessionReportDto withLate = new SessionReportDto(base.sessionUid(), base.sessionNumber(),
                base.status(), base.branchName(), base.tillName(), base.cashierName(),
                base.openedAt(), base.closedAt(), base.reconciledAt(), base.provisional(),
                base.zRead(), base.items(), base.waiters(), base.openBills(),
                new LateSyncedSalesDto(1, new BigDecimal("11800"), new BigDecimal("11800"),
                        BigDecimal.ZERO));

        TabularRenderModel m = PosSessionReportController.sessionDocument(withLate, null, NOW);

        List<String> labels = m.rows().stream().map(r -> r.get(0)).toList();
        assertThat(labels).containsSubsequence("Variance", "Late synced sales (cash)",
                "Variance after late sales");
        assertThat(m.rows()).contains(List.of("Late synced sales (cash)", "11,800.00", "1", "sales"));
        assertThat(PosSessionReportController.sessionDocument(base, null, NOW).rows().stream()
                .map(r -> r.get(0))).doesNotContain("Late synced sales (cash)");
    }

    @Test
    void withheldTakings_areSaidToBeHidden_andNoAmountOrEmptySectionPrints() {
        SessionReportDto base = report(PosSessionStatus.CLOSED, true, "2026-12-02T19:00:00Z");
        SessionReportDto blind = new SessionReportDto(base.sessionUid(), base.sessionNumber(),
                base.status(), base.branchName(), base.tillName(), base.cashierName(),
                base.openedAt(), base.closedAt(), base.reconciledAt(), base.provisional(),
                base.zRead().withoutExpectedCash(), List.of(), List.of(), base.openBills());

        TabularRenderModel m = PosSessionReportController.sessionDocument(blind, null, NOW);

        assertThat(m.rows()).contains(List.of("Sales", "", "2",
                "sales; amounts are hidden until the till is reconciled"));
        assertThat(m.rows().stream().map(r -> r.get(0))).contains("Opening float")
                .doesNotContain("PAYMENT TYPES", "Cash taken", "Expected in the drawer", "Variance",
                        "DEPARTMENTS", "CATEGORIES", "WAITERS", "ITEMS SOLD");
        assertThat(m.rows()).noneMatch(r -> r.get(1).equals("118,000.00")
                || r.get(1).equals("100,000.00") || r.get(1).equals("18,000.00"));
    }

    @Test
    void labels_readAsWords() {
        assertThat(PosSessionReportController.label("MOBILE_MONEY")).isEqualTo("Mobile money");
        assertThat(PosSessionReportController.label("CASH")).isEqualTo("Cash");
        assertThat(PosSessionReportController.label(null)).isEmpty();
    }

    private static SessionReportDto report(PosSessionStatus status, boolean provisional, String closedAt) {
        ZReadBreakdownDto b = new ZReadBreakdownDto(new BigDecimal("120000"), new BigDecimal("2000"),
                new BigDecimal("118000"), new BigDecimal("18000"), 2,
                List.of(new ZReadBreakdownDto.Line("Drinks", new BigDecimal("118000"), 2)),
                List.of(new ZReadBreakdownDto.Line("Bar", new BigDecimal("118000"), 2)),
                List.of(new ZReadBreakdownDto.Line("Jenifer", new BigDecimal("118000"), 2)),
                1, new BigDecimal("11800"), 2, new BigDecimal("1180"));
        ZReadDto z = new ZReadDto("S1", 1L, "Counter 1", 2L, "Farida", 3L, "Cafe", "2026-12-02T05:00:00Z",
                closedAt, provisional ? null : closedAt, new BigDecimal("50000"), new BigDecimal("118000"),
                new BigDecimal("100000"), new BigDecimal("2000"), new BigDecimal("148000"),
                provisional ? null : new BigDecimal("148000"), provisional ? null : BigDecimal.ZERO,
                null, 2,
                List.of(new TenderSubtotalDto(TenderType.CASH, new BigDecimal("100000")),
                        new TenderSubtotalDto(TenderType.MOBILE_MONEY, new BigDecimal("18000"))),
                List.of(new PayoutSubtotalDto(PosPayoutType.REFUND, BigDecimal.ZERO, 0L),
                        new PayoutSubtotalDto(PosPayoutType.PAID_OUT, new BigDecimal("2000"), 1L)),
                b);
        return new SessionReportDto("S1", "POS-0042", status, "Cafe", "Counter 1", "Farida",
                "2026-12-02T05:00:00Z", closedAt, provisional ? null : closedAt, provisional, z,
                List.of(new SessionReportDto.Item("CAP", "Cappuccino", "Cup", new BigDecimal("2"),
                        new BigDecimal("16000"))),
                List.of(new SessionReportDto.Waiter("Jenifer", new BigDecimal("118000"), 2,
                        new BigDecimal("59000"), 3, BigDecimal.ZERO, BigDecimal.ONE)),
                new SessionReportDto.OpenBills(closedAt != null ? closedAt : "2026-12-02T20:00:00Z", 2,
                        new BigDecimal("51000"), List.of(
                        new SessionReportDto.OpenBill("ORD-0009", "T4", "Jenifer", "2026-12-02T15:00:00Z",
                                "BILLED", new BigDecimal("51000")),
                        new SessionReportDto.OpenBill("ORD-0010", null, "Issa", "2026-12-02T16:00:00Z",
                                "OPEN", null))));
    }
}
