package com.erp.modules.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.ar.domain.entity.ArInvoice;
import com.erp.modules.ar.repository.ArInvoiceRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.notifications.domain.entity.NotificationScanMarker;
import com.erp.modules.notifications.repository.NotificationScanMarkerRepository;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.platform.common.money.CurrencyCode;
import com.erp.platform.common.time.BusinessZone;
import com.erp.platform.common.time.CompanyCalendar;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Unit tests for {@link NotificationScanner} (ADR-0024 D-7 / finding #1 fix).
 *
 * <p>Key invariant under test: if {@link NotificationRaiser#raise} throws, the scan marker
 * must NOT be persisted so the next scan run can retry the same condition (BR-NOTIF-08).
 * Before the fix, {@code markers.save(marker)} was called before {@code raiser.raise()},
 * permanently suppressing retry on failure.
 */
class NotificationScannerTest {

    private CompanyRepository                companies;
    private ArInvoiceRepository              arInvoices;
    private StockOnHandRepository            stockOnHand;
    private NotificationScanMarkerRepository markers;
    private NotificationRaiser               raiser;
    private NotificationScanner             scanner;

    private NotificationNames            names;
    private NearExpiryQuery              nearExpiry;
    private ShiftLeftOpenQuery           shifts;

    @BeforeEach
    void setUp() {
        companies   = mock(CompanyRepository.class);
        arInvoices  = mock(ArInvoiceRepository.class);
        stockOnHand = mock(StockOnHandRepository.class);
        markers     = mock(NotificationScanMarkerRepository.class);
        raiser      = mock(NotificationRaiser.class);
        names       = mock(NotificationNames.class);
        nearExpiry  = mock(NearExpiryQuery.class);
        shifts      = mock(ShiftLeftOpenQuery.class);
        when(names.activeProducts(any(), any())).thenReturn(Map.of(42L, "Sugar 1kg"));
        when(names.customers(any(), any())).thenReturn(Map.of(99L, "Asha Stores"));
        when(names.branches(any(), any())).thenReturn(Map.of(1L, "Main"));
        scanner     = new NotificationScanner(companies, arInvoices, stockOnHand, markers, raiser, names,
                CompanyCalendar.fixed(BusinessZone.DEFAULT, Clock.systemUTC()),
                mock(PlatformTransactionManager.class), nearExpiry, shifts);
    }

    // ---- Overdue ----

    /** A raise failure leaves no marker, so the next scan retries (BR-NOTIF-08). */
    @Test
    void scanOverdue_raiseFails_markerNotPersisted_allowsRetryOnNextScan() {
        overdue(1);
        doThrow(new RuntimeException("transient failure")).when(raiser).raise(any());

        scanner.scanOverdue(1L);

        verify(markers, never()).saveAll(any());
    }

    @Test
    void scanOverdue_raisesWithRealNames_forBothTemplateCatalogues() {
        overdue(1);

        scanner.scanOverdue(1L);

        NotificationTrigger trigger = raised(1).get(0);
        assertThat(trigger.templateValues())
                .containsEntry("documentNo", "INV-0")
                .containsEntry("invoiceNumber", "INV-0")
                .containsEntry("customerName", "Asha Stores")
                .containsEntry("outstandingAmount", "TZS 500.00");
        assertThat(savedMarkers()).singleElement().satisfies(m -> {
            assertThat(m.getConditionKey()).isEqualTo("INV-0");
            assertThat(m.isArmed()).isFalse();
        });
    }

    @Test
    void scanOverdue_existingMarker_invoiceSkipped() {
        overdue(1);
        known(new NotificationScanMarker(1L, NotificationScanner.TYPE_INVOICE_OVERDUE, "INV-0"));

        scanner.scanOverdue(1L);

        verify(raiser, never()).raise(any());
        verify(markers, never()).saveAll(any());
    }

    @Test
    void scanOverdue_atTheLimit_oneNoticeEach_aboveIt_oneSummary() {
        overdue(NotificationScanner.MAX_SINGLE_NOTICES);
        scanner.scanOverdue(1L);
        assertThat(raised(NotificationScanner.MAX_SINGLE_NOTICES)).allMatch(t -> t.titleOverride() == null);

        org.mockito.Mockito.clearInvocations(raiser, markers);
        overdue(NotificationScanner.MAX_SINGLE_NOTICES + 1);
        scanner.scanOverdue(1L);
        assertThat(raised(1).get(0).titleOverride()).isEqualTo("6 invoices are overdue");
        assertThat(savedMarkers()).hasSize(6);
    }

    // ---- Shift left open ----

    @Test
    void scanShifts_tellsOnce_withTheTillCashierAndHowLong() {
        leftOpen(1);

        scanner.scanShiftsLeftOpen(1L);

        NotificationTrigger trigger = raised(1).get(0);
        assertThat(trigger.branchId()).isEqualTo(1L);
        assertThat(trigger.sourceAggregateType()).isEqualTo("POS_SESSION");
        assertThat(trigger.sourceUid()).isEqualTo("S-0");
        assertThat(trigger.templateValues()).containsEntry("tillName", "Till 1")
                .containsEntry("cashierName", "Asha").containsEntry("branchName", "Main")
                .containsEntry("openFor", "3 days");

        org.mockito.Mockito.clearInvocations(raiser, markers);
        known(new NotificationScanMarker(1L, NotificationScanner.TYPE_SHIFT_LEFT_OPEN, "S-0"));
        scanner.scanShiftsLeftOpen(1L);
        verify(raiser, never()).raise(any());
    }

    @Test
    void scanShifts_manyInOneBranch_areOneSummary() {
        leftOpen(NotificationScanner.MAX_SINGLE_NOTICES + 1);
        scanner.scanShiftsLeftOpen(1L);
        assertThat(raised(1).get(0).titleOverride()).isEqualTo("6 shifts are still open");
        assertThat(savedMarkers()).hasSize(6);
    }

    @Test
    void openFor_isHoursForTwoDaysThenDays() {
        assertThat(NotificationScanner.openFor(java.time.Duration.ofHours(25))).isEqualTo("25 hours");
        assertThat(NotificationScanner.openFor(java.time.Duration.ofHours(49))).isEqualTo("2 days");
    }

    private void leftOpen(int count) {
        List<ShiftLeftOpenQuery.Shift> rows = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            rows.add(new ShiftLeftOpenQuery.Shift("S-" + i, 1L, "POS-" + i, "Till 1", "Asha",
                    java.time.Instant.now().minus(java.time.Duration.ofHours(75))));
        }
        when(shifts.openSinceBefore(any(), any())).thenReturn(rows);
    }

    // ---- Near expiry ----

    @Test
    void scanNearExpiry_onceInTheWindow_andOnceMoreWhenExpired() {
        batches(batch("B1", 10));
        scanner.scanNearExpiry(1L);
        assertThat(raised(1).get(0).titleOverride()).isNull();
        NotificationScanMarker near = savedMarkers().get(0);
        assertThat(near.getConditionKey()).isEqualTo("B1:NEAR");

        org.mockito.Mockito.clearInvocations(raiser, markers);
        known(near);
        scanner.scanNearExpiry(1L);
        verify(raiser, never()).raise(any());

        batches(batch("B1", -1));
        scanner.scanNearExpiry(1L);
        assertThat(raised(1).get(0).titleOverride()).isEqualTo("Expired: Milk");
        assertThat(savedMarkers().get(0).getConditionKey()).isEqualTo("B1:EXPIRED");
    }

    @Test
    void scanNearExpiry_manyAtOnce_oneSummaryForEachState() {
        List<NearExpiryQuery.Batch> due = new java.util.ArrayList<>();
        for (int i = 0; i <= NotificationScanner.MAX_SINGLE_NOTICES; i++) {
            due.add(batch("N" + i, 5));
            due.add(batch("X" + i, -5));
        }
        batches(due.toArray(NearExpiryQuery.Batch[]::new));

        scanner.scanNearExpiry(1L);

        assertThat(raised(2)).extracting(NotificationTrigger::titleOverride)
                .containsExactly("6 batches are near expiry", "6 batches have expired");
        assertThat(raised(2)).extracting(NotificationTrigger::triggerKey).doesNotHaveDuplicates();
    }

    private void batches(NearExpiryQuery.Batch... due) {
        when(nearExpiry.due(any(), any())).thenReturn(List.of(due));
    }

    private static NearExpiryQuery.Batch batch(String uid, int daysLeft) {
        return new NearExpiryQuery.Batch(uid, 1L, "Milk", "LOT1",
                java.time.LocalDate.now(BusinessZone.DEFAULT).plusDays(daysLeft),
                java.math.BigDecimal.TEN);
    }

    // ---- Low stock ----

    @Test
    void scanLowStock_raiseFails_markerNotPersisted() {
        low(1);
        doThrow(new RuntimeException("transient failure")).when(raiser).raise(any());

        scanner.scanLowStock(1L);

        verify(markers, never()).saveAll(any());
    }

    @Test
    void scanLowStock_raisesWithRealNames() {
        low(1);

        scanner.scanLowStock(1L);

        assertThat(raised(1).get(0).templateValues())
                .containsEntry("productName", "Sugar 1kg")
                .containsEntry("branchName", "Main")
                .containsEntry("onHandQty", "3")
                .containsEntry("reorderLevel", "10");
        assertThat(savedMarkers()).singleElement()
                .satisfies(m -> assertThat(m.isArmed()).isFalse());
    }

    @Test
    void scanLowStock_manyItems_oneSummaryForTheBranch() {
        low(40);

        scanner.scanLowStock(1L);

        NotificationTrigger trigger = raised(1).get(0);
        assertThat(trigger.titleOverride()).isEqualTo("40 items are low on stock");
        assertThat(trigger.bodyOverride()).contains("Main");
        assertThat(trigger.triggerKey()).hasSizeLessThanOrEqualTo(80);
        assertThat(savedMarkers()).hasSize(40);
    }

    @Test
    void scanLowStock_productNoLongerSold_raisesNothing() {
        low(1);
        when(names.activeProducts(any(), any())).thenReturn(Map.of());

        scanner.scanLowStock(1L);

        verify(raiser, never()).raise(any());
    }

    @Test
    void scanLowStock_stillLow_isNotRepeated() {
        low(1);
        known(lowMarker(Instant.now().minus(3, ChronoUnit.DAYS), false));

        scanner.scanLowStock(1L);

        verify(raiser, never()).raise(any());
    }

    @Test
    void scanLowStock_recoveredThenLowAgain_raisesOnALaterDayOnly() {
        low(1);
        known(lowMarker(Instant.now(), true));
        scanner.scanLowStock(1L);
        verify(raiser, never()).raise(any());

        known(lowMarker(Instant.now().minus(2, ChronoUnit.DAYS), true));
        scanner.scanLowStock(1L);
        raised(1);
    }

    @Test
    void scanLowStock_recovered_reArmsTheMarker() {
        NotificationScanMarker marker = lowMarker(Instant.now().minus(2, ChronoUnit.DAYS), false);
        known(marker);
        StockOnHand row = mockLowStockRow("SOH-0", 1L, 1L, new BigDecimal("50"), new BigDecimal("10"));
        when(stockOnHand.findAboveReorderByCompany(1L)).thenReturn(List.of(row));

        scanner.scanLowStock(1L);

        assertThat(marker.isArmed()).isTrue();
        verify(raiser, never()).raise(any());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private void overdue(int count) {
        List<ArInvoice> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(mockOverdueInvoice("INV-" + i, 1L, 1L, LocalDate.now().minusDays(5)));
        }
        when(arInvoices.findOverdueByCompany(eq(1L), any(LocalDate.class))).thenReturn(list);
    }

    private void low(int count) {
        List<StockOnHand> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(mockLowStockRow("SOH-" + i, 1L, 1L, new BigDecimal("3.000000"), new BigDecimal("10.000000")));
        }
        when(stockOnHand.findAtOrBelowReorderByCompany(1L)).thenReturn(list);
    }

    private void known(NotificationScanMarker marker) {
        when(markers.findByCompanyIdAndTypeKey(1L, marker.getTypeKey())).thenReturn(List.of(marker));
    }

    private static NotificationScanMarker lowMarker(Instant notifiedAt, boolean armed) {
        NotificationScanMarker m = new NotificationScanMarker(1L, NotificationScanner.TYPE_LOW_STOCK, "SOH-0:1");
        m.recordNotified(notifiedAt);
        if (armed) {
            m.reArm(Instant.now());
        }
        return m;
    }

    private List<NotificationTrigger> raised(int times) {
        ArgumentCaptor<NotificationTrigger> captor = ArgumentCaptor.forClass(NotificationTrigger.class);
        verify(raiser, times(times)).raise(captor.capture());
        return captor.getAllValues();
    }

    @SuppressWarnings("unchecked")
    private List<NotificationScanMarker> savedMarkers() {
        ArgumentCaptor<Iterable<NotificationScanMarker>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(markers).saveAll(captor.capture());
        List<NotificationScanMarker> out = new ArrayList<>();
        captor.getValue().forEach(out::add);
        return out;
    }

    private ArInvoice mockOverdueInvoice(String uid, Long companyId, Long branchId,
                                          LocalDate dueDate) {
        ArInvoice inv = mock(ArInvoice.class);
        when(inv.getUid()).thenReturn(uid);
        when(inv.getCompanyId()).thenReturn(companyId);
        when(inv.getBranchId()).thenReturn(branchId);
        when(inv.getCustomerId()).thenReturn(99L);
        when(inv.getDueDate()).thenReturn(dueDate);
        when(inv.getDocumentNo()).thenReturn(uid);
        when(inv.getOutstandingAmount()).thenReturn(new BigDecimal("500.00"));
        when(inv.getCurrency()).thenReturn(CurrencyCode.of("TZS"));
        return inv;
    }

    private StockOnHand mockLowStockRow(String uid, Long companyId, Long branchId,
                                         BigDecimal qty, BigDecimal reorderLevel) {
        StockOnHand row = mock(StockOnHand.class);
        when(row.getUid()).thenReturn(uid);
        when(row.getCompanyId()).thenReturn(companyId);
        when(row.getBranchId()).thenReturn(branchId);
        when(row.getProductId()).thenReturn(42L);
        when(row.getQuantity()).thenReturn(qty);
        when(row.getReorderLevel()).thenReturn(reorderLevel);
        return row;
    }
}
