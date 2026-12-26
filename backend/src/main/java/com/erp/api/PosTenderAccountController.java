package com.erp.api;

import com.erp.modules.sales.domain.dto.PosTenderAccountDto;
import com.erp.modules.sales.domain.dto.SetPosTenderAccountRequest;
import com.erp.modules.sales.service.PosTenderAccountService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Where card, mobile money and cheque takings go (ADR-0077). Changing it decides where money is
 * booked, so it needs {@code CASH.ACCOUNT.MANAGE}, not the till permission.
 */
@RestController
@RequestMapping("/api/v1/pos/tender-accounts")
public class PosTenderAccountController {

    private final PosTenderAccountService service;

    public PosTenderAccountController(PosTenderAccountService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@perm.has('POS.TILL.VIEW') or @perm.has('CASH.VIEW') "
            + "or @perm.has('CASH.ACCOUNT.MANAGE')")
    public List<PosTenderAccountDto> list(@RequestParam Long companyId) {
        return service.list(companyId);
    }

    @PutMapping
    @PreAuthorize("@perm.scoped(#request.companyUid(),'company','CASH.ACCOUNT.MANAGE')")
    public PosTenderAccountDto set(@Valid @RequestBody SetPosTenderAccountRequest request) {
        return service.set(request);
    }

    @DeleteMapping("/uid/{uid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@perm.has('CASH.ACCOUNT.MANAGE')")
    public void clear(@PathVariable String uid) {
        service.clear(uid);
    }
}
