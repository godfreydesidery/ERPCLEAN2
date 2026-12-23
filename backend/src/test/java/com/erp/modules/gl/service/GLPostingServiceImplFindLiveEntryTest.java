package com.erp.modules.gl.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.costing.repository.DimensionRepository;
import com.erp.modules.costing.repository.DimensionValueRepository;
import com.erp.modules.gl.domain.entity.JournalEntry;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
import com.erp.modules.gl.repository.JournalBatchRepository;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.audit.AuditService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GLPostingServiceImplFindLiveEntryTest {

    private JournalEntryRepository entries;
    private GLPostingServiceImpl service;

    @BeforeEach
    void setUp() {
        entries = mock(JournalEntryRepository.class);
        service = new GLPostingServiceImpl(mock(FiscalPeriodResolver.class),
                mock(JournalBatchNumberGenerator.class), mock(ChartOfAccountRepository.class),
                mock(JournalBatchRepository.class), entries, mock(JournalLineRepository.class),
                mock(CompanyRepository.class), mock(AuditService.class),
                mock(DimensionValueRepository.class), mock(DimensionRepository.class));
    }

    @Test
    void noLiveEntry_isEmpty() {
        when(entries.findLiveUidsBySource(1L, JournalSourceType.SALES, "inv"))
                .thenReturn(List.of());
        assertThat(service.findLiveEntry(1L, JournalSourceType.SALES, "inv")).isEmpty();
    }

    @Test
    void nullKey_isEmptyWithoutQuerying() {
        assertThat(service.findLiveEntry(1L, JournalSourceType.SALES, null)).isEmpty();
        assertThat(service.findLiveEntry(null, JournalSourceType.SALES, "inv")).isEmpty();
    }

    @Test
    void liveEntry_isReturnedWithItsIdentity() {
        JournalEntry entry = mock(JournalEntry.class);
        when(entry.getId()).thenReturn(7L);
        when(entry.getUid()).thenReturn("je-7");
        when(entry.getBatchId()).thenReturn(3L);
        when(entries.findLiveUidsBySource(1L, JournalSourceType.SALES, "inv"))
                .thenReturn(List.of("je-7"));
        when(entries.findByCompanyIdAndUid(1L, "je-7")).thenReturn(Optional.of(entry));

        var dto = service.findLiveEntry(1L, JournalSourceType.SALES, "inv");

        assertThat(dto).isPresent();
        assertThat(dto.get().uid()).isEqualTo("je-7");
    }
}
