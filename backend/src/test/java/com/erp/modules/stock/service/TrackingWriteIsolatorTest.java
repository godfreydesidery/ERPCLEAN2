package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.platform.events.IdempotencyGuard;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

class TrackingWriteIsolatorTest {

    private final IdempotencyGuard guard = mock(IdempotencyGuard.class);
    private final TrackingWriteIsolator isolator =
            new TrackingWriteIsolator(guard, mock(PlatformTransactionManager.class));

    @Test
    void key_fitsProcessedEventsColumn_andIsStablePerWrite() {
        String a = TrackingWriteIsolator.key("01KVJT7VQ0XWKE53X4MGM87BYN", "B|5|LOT-1|3");
        assertThat(a).hasSize(26);
        assertThat(a).isEqualTo(TrackingWriteIsolator.key("01KVJT7VQ0XWKE53X4MGM87BYN", "B|5|LOT-1|3"));
        assertThat(a).isNotEqualTo(TrackingWriteIsolator.key("01KVJT7VQ0XWKE53X4MGM87BYN", "B|5|LOT-2|3"));
    }

    @Test
    void writeOnce_runsTheWriteAndMarksIt() {
        when(guard.alreadyProcessed(anyString(), anyString())).thenReturn(false);
        AtomicInteger runs = new AtomicInteger();

        assertThat(isolator.writeOnce("K", runs::incrementAndGet)).isTrue();

        assertThat(runs).hasValue(1);
        verify(guard).markProcessed("STOCK.GR_TRACKING", "K");
    }

    @Test
    void writeOnce_skipsAWriteThatAlreadyLanded() {
        when(guard.alreadyProcessed("STOCK.GR_TRACKING", "K")).thenReturn(true);
        AtomicInteger runs = new AtomicInteger();

        assertThat(isolator.writeOnce("K", runs::incrementAndGet)).isFalse();

        assertThat(runs).hasValue(0);
        verify(guard, never()).markProcessed(anyString(), anyString());
    }
}
