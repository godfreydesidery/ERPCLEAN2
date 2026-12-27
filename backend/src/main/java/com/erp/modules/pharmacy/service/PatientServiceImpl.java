package com.erp.modules.pharmacy.service;

import com.erp.modules.pharmacy.domain.dto.PatientDto;
import com.erp.modules.pharmacy.domain.dto.PatientHistoryDto;
import com.erp.modules.pharmacy.domain.dto.SavePatientRequestDto;
import com.erp.modules.pharmacy.domain.entity.Patient;
import com.erp.modules.pharmacy.repository.PatientRepository;
import com.erp.modules.pharmacy.repository.PrescriptionRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PatientServiceImpl implements PatientService {

    private final PatientRepository patients;
    private final PrescriptionRepository prescriptions;
    private final PrescriptionService prescriptionService;
    private final DispenseReadQuery dispenses;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;

    public PatientServiceImpl(PatientRepository patients, PrescriptionRepository prescriptions,
                              PrescriptionService prescriptionService, DispenseReadQuery dispenses,
                              ScopeGuard scopeGuard, AuditService audit) {
        this.patients = patients;
        this.prescriptions = prescriptions;
        this.prescriptionService = prescriptionService;
        this.dispenses = dispenses;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PatientDto> search(Long companyId, String q, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return patients.search(companyId, MedicineServiceImpl.clean(q), pageable)
                .map(PatientServiceImpl::dto);
    }

    @Override
    @Transactional(readOnly = true)
    public PatientDto get(String uid) {
        return dto(patient(uid));
    }

    @Override
    public PatientDto create(SavePatientRequestDto request) {
        scopeGuard.assertCanActIn(RequestContext.get(), request.companyId());
        Patient p = patients.save(new Patient(request.companyId(), request.fullName().strip(),
                MedicineServiceImpl.clean(request.phone()), request.birthDate(), actorId()));
        // Uids only: the audit trail never carries patient data.
        audit.record(AuditEvent.of(AuditActions.PHARMACY_PATIENT_CREATE, "patients",
                p.getId(), p.getUid()));
        return dto(p);
    }

    @Override
    public PatientDto update(String uid, SavePatientRequestDto request) {
        Patient p = patient(uid);
        p.update(request.fullName().strip(), MedicineServiceImpl.clean(request.phone()),
                request.birthDate(), request.status(), actorId());
        audit.record(AuditEvent.of(AuditActions.PHARMACY_PATIENT_UPDATE, "patients",
                p.getId(), p.getUid()));
        return dto(patients.save(p));
    }

    @Override
    public PatientHistoryDto history(String uid) {
        Patient p = patient(uid);
        audit.record(AuditEvent.of(AuditActions.PHARMACY_PATIENT_HISTORY_VIEW, "patients",
                p.getId(), p.getUid()));
        return new PatientHistoryDto(dto(p),
                prescriptionService.describe(p.getCompanyId(), prescriptions
                        .findByCompanyIdAndPatientIdOrderByPrescribedOnDescIdDesc(
                                p.getCompanyId(), p.getId())),
                dispenses.forPatient(p.getCompanyId(), p.getId()));
    }

    private Patient patient(String uid) {
        Patient p = patients.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("Patient not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), p.getCompanyId());
        return p;
    }

    static PatientDto dto(Patient p) {
        return new PatientDto(p.getId(), p.getUid(), p.getFullName(), p.getPhone(),
                p.getBirthDate(), p.getStatus());
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p == null ? null : p.userId();
    }
}
