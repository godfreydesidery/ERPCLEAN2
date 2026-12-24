package com.erp.modules.hr.domain.dto;

import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * G-39: end a contract on a given date. The date is the employee's last day of employment; their
 * last month's payroll pays them up to and including it. Omitted = today.
 */
public record TerminateContractRequest(
        LocalDate terminationDate,
        @Size(max = 255) String reason
) {}
