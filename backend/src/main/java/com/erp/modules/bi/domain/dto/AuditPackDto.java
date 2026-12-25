package com.erp.modules.bi.domain.dto;

import com.erp.modules.ap.domain.dto.ApReconciliationDto;
import com.erp.modules.ar.domain.dto.ArReconciliationDto;
import com.erp.modules.fixedassets.domain.dto.FixedAssetReconciliationDto;
import com.erp.modules.gl.domain.dto.GlPostingExceptionDto;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.dto.TrialBalanceRangeDto;
import com.erp.modules.hr.domain.dto.PayrollGlReconciliationDto;
import com.erp.modules.stock.domain.dto.StockValuationReportDto;
import java.time.LocalDate;
import java.util.List;

/**
 * Everything the audit pack prints for one company and period (G-59, PF-12), read in ONE
 * repeatable-read transaction so every section is the same snapshot of the books. A section the
 * caller may not see, or that could not be produced, is null here and explained in
 * {@code sections}.
 *
 * @param sections every section in workbook order, with its included flag and note
 */
public record AuditPackDto(
        Long companyId,
        LocalDate fromDate,
        LocalDate toDate,
        List<AuditPackSectionDto> sections,
        TrialBalanceRangeDto trialBalance,
        List<JournalEntryDto> dayBook,
        ArReconciliationDto arReconciliation,
        ApReconciliationDto apReconciliation,
        FixedAssetReconciliationDto fixedAssetReconciliation,
        StockValuationReportDto inventoryValuation,
        PayrollGlReconciliationDto payrollReconciliation,
        List<GlPostingExceptionDto> postingExceptions,
        boolean postingExceptionsTruncated
) {
    public AuditPackDto {
        sections = sections == null ? List.of() : List.copyOf(sections);
    }
}
