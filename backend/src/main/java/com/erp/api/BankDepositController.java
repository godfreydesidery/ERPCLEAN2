package com.erp.api;

import com.erp.modules.cashbank.domain.dto.BankDepositDto;
import com.erp.modules.cashbank.domain.dto.DepositSessionDto;
import com.erp.modules.cashbank.domain.dto.RecordBankDepositRequest;
import com.erp.modules.cashbank.service.BankDepositService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Cash taken to the bank with its slip number (ADR-0084 A-10). */
@RestController
@RequestMapping("/api/v1/cash/deposits")
public class BankDepositController {

    private final BankDepositService service;

    public BankDepositController(BankDepositService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('CASH.DEPOSIT.RECORD')")
    public BankDepositDto record(@Valid @RequestBody RecordBankDepositRequest request) {
        return service.record(request);
    }

    @GetMapping
    @PreAuthorize("@perm.has('CASH.VIEW') or @perm.has('CASH.DEPOSIT.RECORD')")
    public ApiResponse<List<BankDepositDto>> list(
            @RequestParam Long companyId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Pageable pageable) {
        Page<BankDepositDto> page = service.list(companyId, branchId, from, to, pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }

    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.scoped(#uid,'bankdeposit','CASH.VIEW')"
            + " or @perm.scoped(#uid,'bankdeposit','CASH.DEPOSIT.RECORD')")
    public BankDepositDto getByUid(@PathVariable String uid) {
        return service.getByUid(uid);
    }

    /** Closed shifts in no deposit yet. */
    @GetMapping("/open-sessions")
    @PreAuthorize("@perm.has('CASH.VIEW') or @perm.has('CASH.DEPOSIT.RECORD')")
    public List<DepositSessionDto> openSessions(@RequestParam Long companyId,
                                                @RequestParam(required = false) Long branchId) {
        return service.openSessions(companyId, branchId);
    }
}
