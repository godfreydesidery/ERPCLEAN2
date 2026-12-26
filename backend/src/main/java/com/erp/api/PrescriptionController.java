package com.erp.api;

import com.erp.modules.pharmacy.domain.dto.CancelPrescriptionRequestDto;
import com.erp.modules.pharmacy.domain.dto.DispenseDto;
import com.erp.modules.pharmacy.domain.dto.PrescriptionDto;
import com.erp.modules.pharmacy.domain.dto.SavePrescriptionRequestDto;
import com.erp.modules.pharmacy.service.ControlledRegisterService;
import com.erp.modules.pharmacy.service.PrescriptionService;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Prescriptions and the record of what was supplied (ADR-0087). */
@RestController
@RequestMapping("/api/v1/pharmacy")
public class PrescriptionController {

    private final PrescriptionService prescriptions;
    private final ControlledRegisterService records;

    public PrescriptionController(PrescriptionService prescriptions,
                                  ControlledRegisterService records) {
        this.prescriptions = prescriptions;
        this.records = records;
    }

    @GetMapping("/prescriptions")
    @PreAuthorize("@perm.has('PHARMACY.PRESCRIPTION.VIEW')")
    public ApiResponse<List<PrescriptionDto>> search(@RequestParam Long companyId,
                                                     @RequestParam(required = false) String patientUid,
                                                     @RequestParam(required = false) String q,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        var result = prescriptions.search(companyId, patientUid, q,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return ApiResponse.ok(result.getContent(), PageMeta.from(result));
    }

    @PostMapping("/prescriptions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('PHARMACY.PRESCRIPTION.RECORD')")
    public PrescriptionDto create(@Valid @RequestBody SavePrescriptionRequestDto request) {
        return prescriptions.create(request);
    }

    @GetMapping("/prescriptions/uid/{uid}")
    @PreAuthorize("@perm.has('PHARMACY.PRESCRIPTION.VIEW')")
    public PrescriptionDto get(@PathVariable String uid) {
        return prescriptions.get(uid);
    }

    @PutMapping("/prescriptions/uid/{uid}")
    @PreAuthorize("@perm.has('PHARMACY.PRESCRIPTION.RECORD')")
    public PrescriptionDto update(@PathVariable String uid,
                                  @Valid @RequestBody SavePrescriptionRequestDto request) {
        return prescriptions.update(uid, request);
    }

    @PostMapping("/prescriptions/uid/{uid}/cancel")
    @PreAuthorize("@perm.has('PHARMACY.PRESCRIPTION.RECORD')")
    public PrescriptionDto cancel(@PathVariable String uid,
                                  @Valid @RequestBody CancelPrescriptionRequestDto request) {
        return prescriptions.cancel(uid, request.reason());
    }

    @GetMapping("/dispenses")
    @PreAuthorize("@perm.has('PHARMACY.PRESCRIPTION.VIEW')")
    public ApiResponse<List<DispenseDto>> dispenses(
            @RequestParam Long companyId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "false") boolean withoutPrescription,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var result = records.dispenses(companyId, from, to, withoutPrescription,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return ApiResponse.ok(result.getContent(), PageMeta.from(result));
    }
}
