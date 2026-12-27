package com.erp.api;

import com.erp.modules.pharmacy.domain.dto.PatientDto;
import com.erp.modules.pharmacy.domain.dto.PatientHistoryDto;
import com.erp.modules.pharmacy.domain.dto.SavePatientRequestDto;
import com.erp.modules.pharmacy.service.PatientService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.PageRequest;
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

/** Patients (ADR-0087): kept apart from customers, and seen only with a pharmacy permission. */
@RestController
@RequestMapping("/api/v1/pharmacy/patients")
public class PatientController {

    private final PatientService patients;

    public PatientController(PatientService patients) {
        this.patients = patients;
    }

    @GetMapping
    @PreAuthorize("@perm.has('PHARMACY.PRESCRIPTION.VIEW')")
    public ApiResponse<List<PatientDto>> search(@RequestParam Long companyId,
                                                @RequestParam(required = false) String q,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        var result = patients.search(companyId, q,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return ApiResponse.ok(result.getContent(), PageMeta.from(result));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('PHARMACY.PRESCRIPTION.RECORD')")
    public PatientDto create(@Valid @RequestBody SavePatientRequestDto request) {
        return patients.create(request);
    }

    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('PHARMACY.PRESCRIPTION.VIEW')")
    public PatientDto get(@PathVariable String uid) {
        return patients.get(uid);
    }

    @PutMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('PHARMACY.PRESCRIPTION.RECORD')")
    public PatientDto update(@PathVariable String uid,
                             @Valid @RequestBody SavePatientRequestDto request) {
        return patients.update(uid, request);
    }

    @GetMapping("/uid/{uid}/history")
    @PreAuthorize("@perm.has('PHARMACY.PRESCRIPTION.VIEW')")
    public PatientHistoryDto history(@PathVariable String uid) {
        return patients.history(uid);
    }
}
