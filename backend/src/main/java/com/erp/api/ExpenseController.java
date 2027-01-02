package com.erp.api;

import com.erp.modules.cashbank.domain.dto.ExpenseDto;
import com.erp.modules.cashbank.domain.dto.ExpenseKindDto;
import com.erp.modules.cashbank.domain.dto.RecordExpenseRequest;
import com.erp.modules.cashbank.domain.enums.ExpenseKind;
import com.erp.modules.cashbank.service.ExpenseService;
import jakarta.validation.Valid;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Expenses in plain words (ADR-0093), for the web and the phone. Same permissions as Cash / Bank
 * Entry, whose postings these are.
 */
@RestController
@RequestMapping("/api/v1/cash/expenses")
public class ExpenseController {

    private final ExpenseService service;

    public ExpenseController(ExpenseService service) {
        this.service = service;
    }

    @GetMapping("/kinds")
    @PreAuthorize("@perm.has('CASH.ENTRY.RECORD')")
    public List<ExpenseKindDto> kinds() {
        return Arrays.stream(ExpenseKind.values()).map(k -> new ExpenseKindDto(k, k.label())).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('CASH.ENTRY.RECORD')")
    public ExpenseDto record(@Valid @RequestBody RecordExpenseRequest req) {
        return service.record(req);
    }

    @GetMapping
    // Without CASH.VIEW the service lists only what the caller recorded.
    @PreAuthorize("@perm.has('CASH.VIEW') or @perm.has('CASH.ENTRY.RECORD')")
    public List<ExpenseDto> recent(@RequestParam Long companyId,
                                   @RequestParam(defaultValue = "25") int limit) {
        return service.recent(companyId, limit);
    }
}
