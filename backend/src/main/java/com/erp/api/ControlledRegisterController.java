package com.erp.api;

import com.erp.modules.pharmacy.domain.dto.ControlledCheckDto;
import com.erp.modules.pharmacy.domain.dto.ControlledProductDto;
import com.erp.modules.pharmacy.domain.dto.ControlledRegisterDto;
import com.erp.modules.pharmacy.domain.dto.SaveControlledCheckRequestDto;
import com.erp.modules.pharmacy.service.ControlledRegisterService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The controlled-medicine register and its balance checks, for the active branch (ADR-0087). */
@RestController
@RequestMapping("/api/v1/pharmacy/controlled")
public class ControlledRegisterController {

    private final ControlledRegisterService register;

    public ControlledRegisterController(ControlledRegisterService register) {
        this.register = register;
    }

    @GetMapping("/products")
    @PreAuthorize("@perm.has('PHARMACY.CONTROLLED.VIEW')")
    public List<ControlledProductDto> products() {
        return register.products();
    }

    @GetMapping("/register")
    @PreAuthorize("@perm.has('PHARMACY.CONTROLLED.VIEW')")
    public ControlledRegisterDto register(
            @RequestParam String productUid,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return register.register(productUid, from, to);
    }

    @GetMapping("/checks")
    @PreAuthorize("@perm.has('PHARMACY.CONTROLLED.VIEW')")
    public ApiResponse<List<ControlledCheckDto>> checks(
            @RequestParam(required = false) String productUid,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var result = register.checks(productUid,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return ApiResponse.ok(result.getContent(), PageMeta.from(result));
    }

    @PostMapping("/checks")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('PHARMACY.CONTROLLED.VIEW')")
    public ControlledCheckDto check(@Valid @RequestBody SaveControlledCheckRequestDto request) {
        return register.check(request);
    }
}
