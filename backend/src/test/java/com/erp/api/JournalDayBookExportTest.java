package com.erp.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.dto.JournalLineDto;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.JournalService;
import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.ExportResult;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/** F-37: the journal day book export — one row per line, totals, paging and the size cap. */
class JournalDayBookExportTest {

    private static final ZonedDateTime NOW =
            ZonedDateTime.of(2026, 12, 22, 9, 0, 0, 0, ZoneId.of("Africa/Dar_es_Salaam"));
    private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);
    private static final ExportLetterhead.Letterhead HEAD = new ExportLetterhead.Letterhead(
            new ReportCompanyHeaderDto("Acme Ltd", null, null, null, null, null, null,
                    null, null, null, null), null);

    private static JournalLineDto line(int no, String code, String dr, String cr) {
        return new JournalLineDto((long) no, "l" + no, no, 1L, code, "Acct " + code,
                new BigDecimal(dr), new BigDecimal(cr), "TZS", "memo " + no, null, null);
    }

    private static JournalEntryDto entry(long id, String docRef, JournalLineDto... lines) {
        return new JournalEntryDto(id, "e" + id, 1L, "JV-" + id, LocalDate.of(2026, 12, 5), 3L,
                "Sale", JournalSourceType.SALES, "SRC" + id, null, null, false, "TZS",
                BigDecimal.ZERO, BigDecimal.ZERO, null, List.of(lines), docRef);
    }

    @Test
    void oneRowPerLineWithTheEntryRepeatedAndTotals() {
        TabularRenderModel m = JournalController.flattenDayBook(List.of(
                entry(1, "INV-0001", line(1, "1200", "118.00", "0"), line(2, "4100", "0", "100.00"),
                        line(3, "2200", "0", "18.00")),
                entry(2, null, line(1, "1000", "50.00", "0"), line(2, "1200", "0", "50.00"))),
                FROM, TO, HEAD, NOW);

        assertThat(m.title()).isEqualTo("Journal Day Book");
        assertThat(m.rows()).hasSize(5);
        assertThat(m.rows().get(0)).containsExactly("2026-12-05", "JV-1", "SALES", "INV-0001",
                "Sale", "1200", "Acct 1200", "memo 1", "118.00", "");
        // No document number known: falls back to the source reference.
        assertThat(m.rows().get(3).get(3)).isEqualTo("SRC2");
        assertThat(m.totalsRow()).containsExactly("", "", "", "", "", "", "TOTAL", "",
                "168.00", "168.00");
        assertThat(m.headerLines()).contains("Acme Ltd", "Period: 2026-12-01 to 2026-12-31",
                "Journals: 2");
    }

    @Test
    void pagesThroughEveryJournalOldestFirst() {
        JournalService service = mock(JournalService.class);
        TabularExporter exporter = mock(TabularExporter.class);
        ExportLetterhead letterhead = mock(ExportLetterhead.class);
        when(letterhead.forCompany(1L)).thenReturn(HEAD);
        when(letterhead.now(1L)).thenReturn(NOW);
        when(exporter.export(any(), eq(ExportFormat.XLSX)))
                .thenReturn(new ExportResult(new byte[] {1}, "application/octet-stream", "x.xlsx"));
        int size = JournalController.DAY_BOOK_PAGE_SIZE;
        when(service.search(eq(1L), any(), any())).thenAnswer(inv -> {
            Pageable p = inv.getArgument(2);
            List<JournalEntryDto> rows = p.getPageNumber() == 0
                    ? java.util.Collections.nCopies(size, entry(1, "A", line(1, "1", "1", "0")))
                    : List.of(entry(2, "B", line(1, "1", "1", "0")));
            return new PageImpl<>(rows, p, size + 1L);
        });

        new JournalController(service, exporter, letterhead)
                .exportDayBook(1L, FROM, TO, null, null, null, ExportFormat.XLSX);

        ArgumentCaptor<Pageable> pages = ArgumentCaptor.forClass(Pageable.class);
        verify(service, times(2)).search(eq(1L), any(), pages.capture());
        assertThat(pages.getAllValues().get(0).getSort().toString()).startsWith("postingDate: ASC");
        ArgumentCaptor<TabularRenderModel> model = ArgumentCaptor.forClass(TabularRenderModel.class);
        verify(exporter).export(model.capture(), eq(ExportFormat.XLSX));
        assertThat(model.getValue().rows()).hasSize(size + 1);
    }

    @Test
    void refusesARangeAboveTheCapWithAFriendlyMessage() {
        JournalService service = mock(JournalService.class);
        when(service.search(eq(1L), any(), any())).thenReturn(new PageImpl<>(List.of(),
                PageRequest.of(0, 500), JournalController.DAY_BOOK_MAX_ENTRIES + 1L));

        assertThatThrownBy(() -> new JournalController(service, mock(TabularExporter.class),
                mock(ExportLetterhead.class))
                .exportDayBook(1L, FROM, TO, null, null, null, ExportFormat.CSV))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Choose a shorter date range");
    }

    @Test
    void refusesAnEndDateBeforeTheStart() {
        assertThatThrownBy(() -> new JournalController(mock(JournalService.class),
                mock(TabularExporter.class), mock(ExportLetterhead.class))
                .exportDayBook(1L, TO, FROM, null, null, null, ExportFormat.CSV))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
