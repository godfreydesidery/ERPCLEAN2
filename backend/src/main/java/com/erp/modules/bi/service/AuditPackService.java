package com.erp.modules.bi.service;

import com.erp.modules.bi.domain.dto.AuditPackDto;
import com.erp.modules.bi.domain.enums.AuditPackSection;
import java.time.LocalDate;
import java.util.Set;

/** Assembles the audit pack for one company and period (G-59, PF-12). Read-only. */
public interface AuditPackService {

    /**
     * @param companyId the company (tenant-checked before anything is read)
     * @param from      first day of the period (trial-balance movement, day book, payroll runs,
     *                  posting exceptions)
     * @param to        last day of the period; the AR/AP reconciliations are as at this date
     * @param allowed   the sections the caller may receive; every other section is left out and
     *                  says so
     */
    AuditPackDto assemble(Long companyId, LocalDate from, LocalDate to,
                          Set<AuditPackSection> allowed);
}
