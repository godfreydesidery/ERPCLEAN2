package com.erp.modules.pharmacy.service;

import com.erp.modules.pharmacy.domain.dto.PrescriptionDto;
import com.erp.modules.pharmacy.domain.dto.PrescriptionLineDto;
import com.erp.modules.pharmacy.domain.dto.PrescriptionLineRequestDto;
import com.erp.modules.pharmacy.domain.dto.SavePrescriptionRequestDto;
import com.erp.modules.pharmacy.domain.entity.MedicineDispense;
import com.erp.modules.pharmacy.domain.entity.Patient;
import com.erp.modules.pharmacy.domain.entity.Prescription;
import com.erp.modules.pharmacy.domain.entity.PrescriptionLine;
import com.erp.modules.pharmacy.domain.entity.ProductMedicine;
import com.erp.modules.pharmacy.domain.enums.MedicineClass;
import com.erp.modules.pharmacy.domain.enums.PrescriptionStatus;
import com.erp.modules.pharmacy.repository.MedicineDispenseRepository;
import com.erp.modules.pharmacy.repository.PatientRepository;
import com.erp.modules.pharmacy.repository.PrescriptionLineRepository;
import com.erp.modules.pharmacy.repository.PrescriptionRepository;
import com.erp.modules.pharmacy.repository.ProductMedicineRepository;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PrescriptionServiceImpl implements PrescriptionService {

    private final PrescriptionRepository prescriptions;
    private final PrescriptionLineRepository lines;
    private final PatientRepository patients;
    private final ProductRepository products;
    private final ProductMedicineRepository medicines;
    private final MedicineDispenseRepository dispenses;
    private final PrescriptionNumbers numbers;
    private final CompanyCalendar calendar;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;

    public PrescriptionServiceImpl(PrescriptionRepository prescriptions,
                                   PrescriptionLineRepository lines, PatientRepository patients,
                                   ProductRepository products, ProductMedicineRepository medicines,
                                   MedicineDispenseRepository dispenses, PrescriptionNumbers numbers,
                                   CompanyCalendar calendar, ScopeGuard scopeGuard,
                                   AuditService audit) {
        this.prescriptions = prescriptions;
        this.lines = lines;
        this.patients = patients;
        this.products = products;
        this.medicines = medicines;
        this.dispenses = dispenses;
        this.numbers = numbers;
        this.calendar = calendar;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PrescriptionDto> search(Long companyId, String patientUid, String q,
                                        Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Long patientId = patientUid == null || patientUid.isBlank()
                ? null : patientOf(companyId, patientUid).getId();
        Page<Prescription> page = prescriptions.search(companyId, patientId,
                MedicineServiceImpl.clean(q), pageable);
        Map<Long, PrescriptionDto> described = describe(companyId, page.getContent()).stream()
                .collect(Collectors.toMap(PrescriptionDto::id, Function.identity()));
        return page.map(p -> described.get(p.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public PrescriptionDto get(String uid) {
        return one(find(uid));
    }

    @Override
    public PrescriptionDto create(SavePrescriptionRequestDto request) {
        Long companyId = request.companyId();
        RequestContext.Principal ctx = RequestContext.get();
        scopeGuard.assertCanActIn(ctx, companyId);
        if (ctx == null || ctx.branchId() == null) {
            throw new ForbiddenException("Select a branch before recording a prescription.");
        }
        Prescription rx = new Prescription(companyId, ctx.branchId(), numbers.next(companyId),
                ctx.userId());
        apply(rx, request);
        rx = prescriptions.save(rx);
        saveLines(rx, request.lines());
        audit.record(AuditEvent.of(AuditActions.PHARMACY_PRESCRIPTION_RECORD, "prescriptions",
                rx.getId(), rx.getUid()));
        return one(rx);
    }

    @Override
    public PrescriptionDto update(String uid, SavePrescriptionRequestDto request) {
        Prescription rx = locked(uid);
        if (rx.getStatus() != PrescriptionStatus.ACTIVE) {
            throw new ConflictException("This prescription is cancelled.");
        }
        if (supplied(rx)) {
            throw new ConflictException("Medicine has already been supplied from this prescription."
                    + " Cancel it and record it again.");
        }
        apply(rx, request);
        rx.touch(actorId());
        lines.deleteByCompanyIdAndPrescriptionId(rx.getCompanyId(), rx.getId());
        lines.flush();
        saveLines(rx, request.lines());
        audit.record(AuditEvent.of(AuditActions.PHARMACY_PRESCRIPTION_UPDATE, "prescriptions",
                rx.getId(), rx.getUid()));
        return one(prescriptions.save(rx));
    }

    @Override
    public PrescriptionDto cancel(String uid, String reason) {
        Prescription rx = locked(uid);
        if (rx.getStatus() != PrescriptionStatus.ACTIVE) {
            throw new ConflictException("This prescription is already cancelled.");
        }
        rx.cancel(reason.strip(), actorId());
        // The reason is free text and may name the patient, so it stays off the audit row.
        audit.record(AuditEvent.of(AuditActions.PHARMACY_PRESCRIPTION_CANCEL, "prescriptions",
                rx.getId(), rx.getUid()));
        return one(prescriptions.save(rx));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PrescriptionDto> describe(Long companyId, List<Prescription> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        List<Long> ids = list.stream().map(Prescription::getId).toList();
        List<PrescriptionLine> all = lines
                .findByCompanyIdAndPrescriptionIdInOrderByPrescriptionIdAscLineNoAsc(companyId, ids);
        List<MedicineDispense> rows = all.isEmpty() ? List.of() : dispenses
                .findByCompanyIdAndPrescriptionLineIdIn(companyId,
                        all.stream().map(PrescriptionLine::getId).toList());
        Map<Long, Patient> patientById = patients.findByCompanyIdAndIdIn(companyId,
                        list.stream().map(Prescription::getPatientId).distinct().toList()).stream()
                .collect(Collectors.toMap(Patient::getId, Function.identity()));
        Map<Long, ProductMedicine> medicineById = medicines.findByCompanyIdAndProductIdIn(companyId,
                        all.stream().map(PrescriptionLine::getProductId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(ProductMedicine::getProductId, Function.identity()));
        Map<Long, Product> productById = new java.util.HashMap<>();
        all.forEach(l -> productById.computeIfAbsent(l.getProductId(),
                id -> products.findByCompanyIdAndId(companyId, id).orElse(null)));
        LocalDate today = calendar.today(companyId);

        return list.stream().map(rx -> {
            List<PrescriptionLineDto> dtos = new ArrayList<>();
            boolean supplied = false;
            for (PrescriptionLine l : all) {
                if (!l.getPrescriptionId().equals(rx.getId())) {
                    continue;
                }
                supplied |= rows.stream().anyMatch(d -> l.getId().equals(d.getPrescriptionLineId()));
                SupplyAllowance a = SupplyAllowance.of(rx, l, rows, today,
                        at -> calendar.dateOf(companyId, at));
                ProductMedicine m = medicineById.get(l.getProductId());
                Product p = productById.get(l.getProductId());
                dtos.add(new PrescriptionLineDto(l.getUid(), l.getLineNo(), l.getProductId(),
                        p == null ? null : p.getUid(), l.getProductName(),
                        m == null ? null : m.getGenericName(), m == null ? null : m.getStrength(),
                        m == null ? null : m.getDosageForm(),
                        m == null ? MedicineClass.GENERAL : m.getMedicineClass(), l.getDirections(),
                        l.getQtyInBase(),
                        p == null || p.getBaseUnit() == null ? null : p.getBaseUnit().getName(),
                        l.isAllowEqual(), a.allowed(), a.dispensed(), a.remaining(),
                        a.availableNow(), a.nextFrom()));
            }
            Patient patient = patientById.get(rx.getPatientId());
            return new PrescriptionDto(rx.getId(), rx.getUid(), rx.getPrescriptionNumber(),
                    rx.getPaperNumber(), rx.getStatus(), rx.getCancelReason(),
                    patient == null ? null : patient.getUid(), rx.getPatientName(),
                    rx.getPrescriberName(), rx.getPrescriberRegNo(), rx.getFacilityName(),
                    rx.getPrescribedOn(), rx.getValidUntil(), rx.getRepeatsAllowed(),
                    rx.getRepeatIntervalDays() == null ? null : rx.getRepeatIntervalDays().intValue(),
                    !supplied && rx.getStatus() == PrescriptionStatus.ACTIVE, rx.getCreatedAt(), dtos);
        }).toList();
    }

    private PrescriptionDto one(Prescription rx) {
        return describe(rx.getCompanyId(), List.of(rx)).get(0);
    }

    private void apply(Prescription rx, SavePrescriptionRequestDto request) {
        if (!rx.getCompanyId().equals(request.companyId())) {
            throw new NotFoundException("Prescription not found.");
        }
        Patient patient = patientOf(rx.getCompanyId(), request.patientUid());
        if (request.prescribedOn().isAfter(calendar.today(rx.getCompanyId()))) {
            throw new IllegalArgumentException("The prescription date cannot be in the future.");
        }
        if (request.validUntil() != null && request.validUntil().isBefore(request.prescribedOn())) {
            throw new IllegalArgumentException(
                    "The expiry date cannot be before the prescription date.");
        }
        if (request.repeatIntervalDays() != null && request.repeatIntervalDays() > 366) {
            throw new IllegalArgumentException("The days between repeats cannot be more than 366.");
        }
        rx.forPatient(patient.getId(), patient.getFullName());
        rx.setPaperNumber(MedicineServiceImpl.clean(request.paperNumber()));
        rx.setPrescriberName(request.prescriberName().strip());
        rx.setPrescriberRegNo(MedicineServiceImpl.clean(request.prescriberRegNo()));
        rx.setFacilityName(MedicineServiceImpl.clean(request.facilityName()));
        rx.setPrescribedOn(request.prescribedOn());
        rx.setValidUntil(request.validUntil());
        rx.setRepeatsAllowed((short) request.repeatsAllowed());
        rx.setRepeatIntervalDays(request.repeatIntervalDays() == null
                ? null : request.repeatIntervalDays().shortValue());
    }

    private void saveLines(Prescription rx, List<PrescriptionLineRequestDto> requested) {
        int lineNo = 1;
        for (PrescriptionLineRequestDto l : requested) {
            Product p = products.findByUid(l.productUid())
                    .filter(x -> x.getCompanyId().equals(rx.getCompanyId()))
                    .orElseThrow(() -> new NotFoundException("Product not found."));
            boolean medicine = medicines.findByCompanyIdAndProductId(rx.getCompanyId(), p.getId())
                    .map(m -> m.getMedicineClass() != MedicineClass.GENERAL).orElse(false);
            if (!medicine) {
                throw new IllegalArgumentException(p.getName() + " is not marked as a prescription"
                        + " or controlled medicine, so it cannot go on a prescription.");
            }
            lines.save(new PrescriptionLine(rx.getCompanyId(), rx.getId(), lineNo++, p.getId(),
                    p.getName(), MedicineServiceImpl.clean(l.directions()), l.qtyInBase(),
                    l.allowEqual() == null || l.allowEqual()));
        }
    }

    private boolean supplied(Prescription rx) {
        List<Long> ids = lines.findByCompanyIdAndPrescriptionIdInOrderByPrescriptionIdAscLineNoAsc(
                rx.getCompanyId(), List.of(rx.getId())).stream().map(PrescriptionLine::getId).toList();
        return !ids.isEmpty()
                && dispenses.existsByCompanyIdAndPrescriptionLineIdIn(rx.getCompanyId(), ids);
    }

    /** Held while it changes, so a sale cannot supply from it at the same moment. */
    private Prescription locked(String uid) {
        Prescription rx = find(uid);
        return prescriptions.lockByCompanyIdAndIds(rx.getCompanyId(), List.of(rx.getId())).get(0);
    }

    private Prescription find(String uid) {
        Prescription rx = prescriptions.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("Prescription not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), rx.getCompanyId());
        return rx;
    }

    private Patient patientOf(Long companyId, String uid) {
        return patients.findByUid(uid)
                .filter(p -> p.getCompanyId().equals(companyId))
                .orElseThrow(() -> new NotFoundException("Patient not found."));
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p == null ? null : p.userId();
    }
}
