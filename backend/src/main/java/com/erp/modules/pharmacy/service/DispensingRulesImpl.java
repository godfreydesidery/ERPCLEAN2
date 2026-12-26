package com.erp.modules.pharmacy.service;

import com.erp.modules.iam.domain.dto.AuthorityVerificationDto;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.service.StepUpAuthService;
import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.pharmacy.domain.entity.MedicineDispense;
import com.erp.modules.pharmacy.domain.entity.Patient;
import com.erp.modules.pharmacy.domain.entity.Prescription;
import com.erp.modules.pharmacy.domain.entity.PrescriptionLine;
import com.erp.modules.pharmacy.domain.entity.ProductMedicine;
import com.erp.modules.pharmacy.domain.enums.DispenseKind;
import com.erp.modules.pharmacy.domain.enums.MedicineClass;
import com.erp.modules.pharmacy.domain.enums.PrescriptionStatus;
import com.erp.modules.pharmacy.repository.MedicineDispenseRepository;
import com.erp.modules.pharmacy.repository.PatientRepository;
import com.erp.modules.pharmacy.repository.PrescriptionLineRepository;
import com.erp.modules.pharmacy.repository.PrescriptionRepository;
import com.erp.modules.pharmacy.repository.ProductMedicineRepository;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.sales.domain.dto.DispensedSaleDto;
import com.erp.modules.sales.domain.dto.OfflinePrescriptionDto;
import com.erp.modules.sales.domain.dto.SaleDispensingDto;
import com.erp.modules.sales.domain.enums.PrescriptionAction;
import com.erp.modules.sales.domain.exception.DispensingException;
import com.erp.modules.sales.service.DispensingRules;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The pharmacy's side of a sale (ADR-0087): which medicines need a prescription or a second person,
 * and the append-only record of what was supplied. Company and branch come from the sale, which
 * sales has already scope-checked. No message here names a patient.
 */
@Component
public class DispensingRulesImpl implements DispensingRules {

    static final String RECORD_PERMISSION = "PHARMACY.PRESCRIPTION.RECORD";
    static final String OVERRIDE_PERMISSION = "PHARMACY.PRESCRIPTION.OVERRIDE";
    static final String WITNESS_PERMISSION = "PHARMACY.CONTROLLED.WITNESS";

    static final String NOT_RECORDED = "No prescription recorded";
    static final String SOLD_OFFLINE = "Sold without internet with no prescription recorded";

    private final ProductMedicineRepository medicines;
    private final PrescriptionRepository prescriptions;
    private final PrescriptionLineRepository prescriptionLines;
    private final MedicineDispenseRepository dispenses;
    private final PatientRepository patients;
    private final PrescriptionNumbers numbers;
    private final MedicineService medicineService;
    private final ProductRepository products;
    private final CompanyCalendar calendar;
    private final PermissionResolver permissions;
    private final StepUpAuthService stepUp;
    private final UserLookupService users;
    private final AuditService audit;

    public DispensingRulesImpl(ProductMedicineRepository medicines,
                               PrescriptionRepository prescriptions,
                               PrescriptionLineRepository prescriptionLines,
                               MedicineDispenseRepository dispenses, PatientRepository patients,
                               PrescriptionNumbers numbers, MedicineService medicineService,
                               ProductRepository products, CompanyCalendar calendar,
                               PermissionResolver permissions, StepUpAuthService stepUp,
                               UserLookupService users, AuditService audit) {
        this.medicines = medicines;
        this.prescriptions = prescriptions;
        this.prescriptionLines = prescriptionLines;
        this.dispenses = dispenses;
        this.patients = patients;
        this.numbers = numbers;
        this.medicineService = medicineService;
        this.products = products;
        this.calendar = calendar;
        this.permissions = permissions;
        this.stepUp = stepUp;
        this.users = users;
        this.audit = audit;
    }

    /** What was decided for one product of the sale. */
    private record Decision(Long prescriptionLineId, String reason, Long authorisedBy) {
    }

    // ------------------------------------------------------------------ online

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void finalised(DispensedSaleDto sale, SaleDispensingDto given) {
        Long companyId = sale.companyId();
        Map<Long, ProductMedicine> meds = medicinesOn(sale);
        Map<Long, SaleDispensingDto.Line> said = said(given);
        for (var e : said.entrySet()) {
            if (e.getValue().prescriptionLineUid() != null && !meds.containsKey(e.getKey())) {
                throw refuse(DispensingException.PRESCRIPTION_NOT_VALID,
                        "A prescription was chosen for an item that is not a prescription medicine"
                                + " on this sale.");
            }
        }
        if (meds.isEmpty()) {
            return;
        }
        var policy = medicineService.policy(companyId);
        PrescriptionAction mode = policy.prescriptionAction();
        boolean needsWitness = policy.controlledSecondPerson() && meds.values().stream()
                .anyMatch(m -> m.getMedicineClass() == MedicineClass.CONTROLLED);
        if (given == null && mode == PrescriptionAction.OFF && !needsWitness) {
            return;
        }

        Map<Long, BigDecimal> wanted = new LinkedHashMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        for (var l : sale.lines()) {
            if (meds.containsKey(l.productId())) {
                wanted.merge(l.productId(), l.qtyInBase(), BigDecimal::add);
                names.put(l.productId(), l.productName());
            }
        }
        Map<Long, Long> rxLineByProduct = checkPrescriptions(sale, meds, said, wanted, names);

        Map<Long, Decision> decisions = new LinkedHashMap<>();
        for (Long productId : wanted.keySet()) {
            Long rxLine = rxLineByProduct.get(productId);
            var line = said.get(productId);
            String reason = line == null ? null
                    : MedicineServiceImpl.clean(line.noPrescriptionReason());
            if (rxLine != null) {
                decisions.put(productId, new Decision(rxLine, null, null));
            } else if (mode != PrescriptionAction.REQUIRE) {
                decisions.put(productId,
                        new Decision(null, reason == null ? NOT_RECORDED : reason, null));
            } else if (meds.get(productId).getMedicineClass() == MedicineClass.CONTROLLED) {
                throw refuse(DispensingException.CONTROLLED_PRESCRIPTION_REQUIRED,
                        names.get(productId) + " is a controlled medicine. It can only be sold"
                                + " against a recorded prescription.");
            } else if (reason == null) {
                throw refuse(DispensingException.PRESCRIPTION_REQUIRED,
                        names.get(productId) + " needs a prescription. Choose one, or ask someone"
                                + " who may allow it to give a reason.");
            } else {
                decisions.put(productId,
                        new Decision(null, reason, overrider(companyId, given)));
            }
        }

        Long witness = witness(companyId, given, needsWitness);
        Long actor = actorId();
        int withoutPrescription = 0;
        for (var l : sale.lines()) {
            Decision d = decisions.get(l.productId());
            if (d == null) {
                continue;
            }
            if (d.prescriptionLineId() == null) {
                withoutPrescription++;
            }
            dispenses.save(MedicineDispense.builder()
                    .companyId(companyId).branchId(sale.branchId()).sourceUid(sale.invoiceUid())
                    .salesInvoiceLineId(l.invoiceLineId()).productId(l.productId())
                    .medicineClass(meds.get(l.productId()).getMedicineClass())
                    .qtyInBase(l.qtyInBase()).prescriptionLineId(d.prescriptionLineId())
                    .noRxReason(d.reason()).authorisedBy(d.authorisedBy()).witnessedBy(witness)
                    .collectedByName(given == null ? null
                            : MedicineServiceImpl.clean(given.collectedByName()))
                    .collectedByIdNo(given == null ? null
                            : MedicineServiceImpl.clean(given.collectedByIdNo()))
                    .dispensedAt(sale.soldAt()).dispensedBy(actor)
                    .build());
        }
        record(sale, decisions.size(), withoutPrescription);
    }

    /** Locks the named prescriptions, then checks each covers what is being sold. */
    private Map<Long, Long> checkPrescriptions(DispensedSaleDto sale,
                                               Map<Long, ProductMedicine> meds,
                                               Map<Long, SaleDispensingDto.Line> said,
                                               Map<Long, BigDecimal> wanted,
                                               Map<Long, String> names) {
        Map<Long, String> uidByProduct = new LinkedHashMap<>();
        said.forEach((productId, l) -> {
            if (l.prescriptionLineUid() != null && !l.prescriptionLineUid().isBlank()) {
                uidByProduct.put(productId, l.prescriptionLineUid().strip());
            }
        });
        if (uidByProduct.isEmpty()) {
            return Map.of();
        }
        if (!allowed(RECORD_PERMISSION)) {
            throw new ForbiddenException(
                    "You do not have permission to supply medicine against a prescription.");
        }
        Long companyId = sale.companyId();
        List<Long> ids = prescriptionLines.findPrescriptionIdsByCompanyIdAndUids(companyId,
                uidByProduct.values());
        Map<Long, Prescription> locked = ids.isEmpty() ? Map.of()
                : prescriptions.lockByCompanyIdAndIds(companyId, ids).stream()
                        .collect(Collectors.toMap(Prescription::getId, Function.identity()));
        Map<String, PrescriptionLine> byUid = prescriptionLines
                .findByCompanyIdAndUidIn(companyId, uidByProduct.values()).stream()
                .collect(Collectors.toMap(PrescriptionLine::getUid, Function.identity()));
        List<MedicineDispense> rows = byUid.isEmpty() ? List.of()
                : dispenses.findByCompanyIdAndPrescriptionLineIdIn(companyId,
                        byUid.values().stream().map(PrescriptionLine::getId).toList());
        LocalDate day = calendar.dateOf(companyId, sale.soldAt());

        Map<Long, BigDecimal> usedNow = new LinkedHashMap<>();
        Map<Long, Long> result = new LinkedHashMap<>();
        for (var e : uidByProduct.entrySet()) {
            Long productId = e.getKey();
            String name = names.get(productId);
            PrescriptionLine line = byUid.get(e.getValue());
            Prescription rx = line == null ? null : locked.get(line.getPrescriptionId());
            if (rx == null || !covers(companyId, line, productId, meds.get(productId))) {
                throw refuse(DispensingException.PRESCRIPTION_NOT_VALID,
                        "The chosen prescription is not for " + name + ".");
            }
            if (rx.getStatus() != PrescriptionStatus.ACTIVE) {
                throw refuse(DispensingException.PRESCRIPTION_NOT_VALID,
                        "The prescription for " + name + " was cancelled.");
            }
            if (rx.getValidUntil() != null && rx.getValidUntil().isBefore(day)) {
                throw refuse(DispensingException.PRESCRIPTION_NOT_VALID,
                        "The prescription for " + name + " expired on " + rx.getValidUntil() + ".");
            }
            SupplyAllowance a = SupplyAllowance.of(rx, line, rows, day,
                    at -> calendar.dateOf(companyId, at));
            BigDecimal used = usedNow.getOrDefault(line.getId(), BigDecimal.ZERO);
            BigDecimal qty = wanted.get(productId);
            if (qty.compareTo(a.remaining().subtract(used)) > 0) {
                throw refuse(DispensingException.PRESCRIPTION_QUANTITY, "Only "
                        + plain(a.remaining().subtract(used)) + " of " + name
                        + " is left on the prescription.");
            }
            if (a.nextFrom() != null) {
                throw refuse(DispensingException.REPEAT_TOO_SOON,
                        "The next repeat of " + name + " may be given from " + a.nextFrom() + ".");
            }
            if (qty.compareTo(a.availableNow().subtract(used)) > 0) {
                throw refuse(DispensingException.PRESCRIPTION_QUANTITY, "Only "
                        + plain(a.availableNow().subtract(used)) + " of " + name
                        + " may be given in this supply.");
            }
            usedNow.merge(line.getId(), qty, BigDecimal::add);
            result.put(productId, line.getId());
        }
        return result;
    }

    private boolean covers(Long companyId, PrescriptionLine line, Long productId,
                           ProductMedicine sold) {
        if (line.getProductId().equals(productId)) {
            return true;
        }
        if (!line.isAllowEqual()) {
            return false;
        }
        ProductMedicine prescribed = medicines
                .findByCompanyIdAndProductId(companyId, line.getProductId()).orElse(null);
        Product a = products.findByCompanyIdAndId(companyId, line.getProductId()).orElse(null);
        Product b = products.findByCompanyIdAndId(companyId, productId).orElse(null);
        return a != null && b != null && MedicineServiceImpl.sameBaseUnit(a, b)
                && MedicineServiceImpl.sameMedicine(prescribed, sold);
    }

    /** Who allows a prescription medicine without one: the seller, or someone else named. */
    private Long overrider(Long companyId, SaleDispensingDto given) {
        if (allowed(OVERRIDE_PERMISSION)) {
            return actorId();
        }
        Long other = verified(companyId, given == null ? null : given.authorisedByUid(),
                OVERRIDE_PERMISSION);
        if (other == null) {
            throw refuse(DispensingException.OVERRIDE_NOT_ACCEPTED,
                    "Someone who may allow a sale without a prescription must confirm it.");
        }
        return other;
    }

    private Long witness(Long companyId, SaleDispensingDto given, boolean needed) {
        String uid = given == null ? null : MedicineServiceImpl.clean(given.witnessUid());
        if (uid == null && !needed) {
            return null;
        }
        Long witness = verified(companyId, uid, WITNESS_PERMISSION);
        if (witness == null) {
            throw refuse(DispensingException.WITNESS_REQUIRED,
                    "A second person who may witness controlled medicines must confirm this sale.");
        }
        return witness;
    }

    /** Re-checks a step-up on the server: an active, different user who holds the permission. */
    private Long verified(Long companyId, String uid, String permission) {
        if (uid == null || uid.isBlank()) {
            return null;
        }
        AuthorityVerificationDto verdict = stepUp.verifyAuthoriserUid(uid, permission, companyId);
        return verdict.authorised() ? users.idByUid(uid.strip()).orElse(null) : null;
    }

    // ------------------------------------------------------------------ offline

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String offline(DispensedSaleDto sale, OfflinePrescriptionDto typed) {
        Long companyId = sale.companyId();
        Map<Long, ProductMedicine> meds = medicinesOn(sale);
        if (meds.isEmpty()) {
            return null;
        }
        var policy = medicineService.policy(companyId);
        PrescriptionAction mode = policy.prescriptionAction();
        boolean controlled = meds.values().stream()
                .anyMatch(m -> m.getMedicineClass() == MedicineClass.CONTROLLED);
        boolean controlledWatched = controlled
                && (mode != PrescriptionAction.OFF || policy.controlledSecondPerson());
        String patientName = typed == null ? null : text(typed.patientName(), 200);
        String prescriber = typed == null ? null : text(typed.prescriberName(), 200);
        boolean named = patientName != null && prescriber != null;
        if (!named && mode == PrescriptionAction.OFF && !controlledWatched) {
            return null;
        }

        Long actor = actorId();
        Map<Long, Long> rxLineByProduct = named
                ? typedPrescription(sale, meds, typed, patientName, prescriber, actor) : Map.of();
        int withoutPrescription = 0;
        for (var l : sale.lines()) {
            ProductMedicine m = meds.get(l.productId());
            if (m == null) {
                continue;
            }
            Long rxLine = rxLineByProduct.get(l.productId());
            if (rxLine == null) {
                withoutPrescription++;
            }
            dispenses.save(MedicineDispense.builder()
                    .companyId(companyId).branchId(sale.branchId()).sourceUid(sale.invoiceUid())
                    .salesInvoiceLineId(l.invoiceLineId()).productId(l.productId())
                    .medicineClass(m.getMedicineClass()).qtyInBase(l.qtyInBase())
                    .prescriptionLineId(rxLine).noRxReason(rxLine == null ? SOLD_OFFLINE : null)
                    .collectedByName(typed == null ? null : text(typed.collectedByName(), 200))
                    .collectedByIdNo(typed == null ? null : text(typed.collectedByIdNo(), 60))
                    .dispensedAt(sale.soldAt()).dispensedBy(actor)
                    .build());
        }
        record(sale, meds.size(), withoutPrescription);

        List<String> notes = new ArrayList<>();
        String unrecorded = namesOf(sale, meds, m -> m.getMedicineClass() != MedicineClass.CONTROLLED);
        if (!named && mode == PrescriptionAction.REQUIRE && !unrecorded.isEmpty()) {
            notes.add(unrecorded + ": sold without internet with no prescription recorded.");
        }
        if (controlledWatched) {
            notes.add(namesOf(sale, meds, m -> m.getMedicineClass() == MedicineClass.CONTROLLED)
                    + ": controlled medicine sold without internet. Check it against the register.");
        }
        return notes.isEmpty() ? null : String.join(" ", notes);
    }

    /**
     * Records the prescription typed at the till, for exactly what was sold. Everything is trimmed
     * to fit: an offline sale must never fail here.
     */
    private Map<Long, Long> typedPrescription(DispensedSaleDto sale,
                                              Map<Long, ProductMedicine> meds,
                                              OfflinePrescriptionDto typed, String patientName,
                                              String prescriber, Long actor) {
        Long companyId = sale.companyId();
        String phone = text(typed.patientPhone(), 40);
        Patient patient = patients
                .findByCompanyIdAndFullNameIgnoreCaseOrderByIdAsc(companyId, patientName).stream()
                .filter(p -> java.util.Objects.equals(p.getPhone(), phone))
                .findFirst()
                .orElseGet(() -> patients.save(
                        new Patient(companyId, patientName, phone, null, actor)));
        LocalDate soldOn = calendar.dateOf(companyId, sale.soldAt());
        LocalDate on = typed.prescribedOn();
        Prescription rx = new Prescription(companyId, sale.branchId(), numbers.next(companyId), actor);
        rx.forPatient(patient.getId(), patient.getFullName());
        rx.setPaperNumber(text(typed.paperNumber(), 60));
        rx.setPrescriberName(prescriber);
        rx.setPrescriberRegNo(text(typed.prescriberRegNo(), 60));
        rx.setFacilityName(text(typed.facilityName(), 200));
        rx.setPrescribedOn(on == null || on.isAfter(soldOn) || on.getYear() < 1900 ? soldOn : on);
        rx = prescriptions.save(rx);

        Map<Long, BigDecimal> sold = new LinkedHashMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        for (var l : sale.lines()) {
            if (meds.containsKey(l.productId())) {
                sold.merge(l.productId(), l.qtyInBase(), BigDecimal::add);
                names.put(l.productId(), l.productName());
            }
        }
        Map<Long, Long> result = new LinkedHashMap<>();
        int lineNo = 1;
        for (var e : sold.entrySet()) {
            result.put(e.getKey(), prescriptionLines.save(new PrescriptionLine(companyId,
                    rx.getId(), lineNo++, e.getKey(), names.get(e.getKey()), null, e.getValue(),
                    true)).getId());
        }
        audit.record(AuditEvent.of(AuditActions.PHARMACY_PRESCRIPTION_RECORD, "prescriptions",
                rx.getId(), rx.getUid()));
        return result;
    }

    // ------------------------------------------------------------------ undo

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void voided(Long companyId, String invoiceUid) {
        List<MedicineDispense> rows = dispenses
                .findByCompanyIdAndSourceUidOrderById(companyId, invoiceUid);
        if (rows.isEmpty()) {
            return;
        }
        List<MedicineDispense> all = dispenses.findByCompanyIdAndSalesInvoiceLineIdInOrderById(
                companyId, rows.stream().map(MedicineDispense::getSalesInvoiceLineId).toList());
        Long actor = actorId();
        for (MedicineDispense d : all) {
            BigDecimal left = left(d, all);
            if (left.signum() > 0) {
                dispenses.save(d.reversal(invoiceUid, left, actor));
            }
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void returned(Long companyId, String returnUid, List<DispensedSaleDto.Returned> lines) {
        List<MedicineDispense> all = dispenses.findByCompanyIdAndSalesInvoiceLineIdInOrderById(
                companyId, lines.stream().map(DispensedSaleDto.Returned::invoiceLineId).toList());
        if (all.isEmpty()) {
            return;
        }
        Long actor = actorId();
        for (var line : lines) {
            BigDecimal back = line.qtyInBase();
            for (MedicineDispense d : all) {
                if (!d.getSalesInvoiceLineId().equals(line.invoiceLineId())) {
                    continue;
                }
                BigDecimal take = back.min(left(d, all));
                if (take.signum() > 0) {
                    dispenses.save(d.reversal(returnUid, take, actor));
                    back = back.subtract(take);
                }
            }
        }
    }

    /** What of a supply has not been taken back; zero for a reversal row. */
    private static BigDecimal left(MedicineDispense d, List<MedicineDispense> all) {
        if (d.getEntryKind() != DispenseKind.DISPENSE) {
            return BigDecimal.ZERO;
        }
        return all.stream()
                .filter(r -> d.getId().equals(r.getReversesId()))
                .map(MedicineDispense::getQtyInBase)
                .reduce(d.getQtyInBase(), BigDecimal::add);
    }

    // ------------------------------------------------------------------ helpers

    private Map<Long, ProductMedicine> medicinesOn(DispensedSaleDto sale) {
        return medicines.findByCompanyIdAndProductIdIn(sale.companyId(),
                        sale.lines().stream().map(DispensedSaleDto.Line::productId).distinct().toList())
                .stream()
                .filter(m -> m.getMedicineClass() != MedicineClass.GENERAL)
                .collect(Collectors.toMap(ProductMedicine::getProductId, Function.identity()));
    }

    private static Map<Long, SaleDispensingDto.Line> said(SaleDispensingDto given) {
        Map<Long, SaleDispensingDto.Line> said = new LinkedHashMap<>();
        if (given != null && given.lines() != null) {
            for (var l : given.lines()) {
                if (said.put(l.productId(), l) != null) {
                    throw new IllegalArgumentException(
                            "Give the prescription details once for each medicine.");
                }
            }
        }
        return said;
    }

    private static String namesOf(DispensedSaleDto sale, Map<Long, ProductMedicine> meds,
                                  java.util.function.Predicate<ProductMedicine> which) {
        Set<String> names = new LinkedHashSet<>();
        for (var l : sale.lines()) {
            ProductMedicine m = meds.get(l.productId());
            if (m != null && which.test(m)) {
                names.add(l.productName());
            }
        }
        return String.join(", ", names);
    }

    private void record(DispensedSaleDto sale, int medicineCount, int withoutPrescription) {
        audit.record(AuditEvent.of(AuditActions.PHARMACY_DISPENSE, "sales_invoices",
                        sale.invoiceId(), sale.invoiceUid())
                .detail(Map.of("medicines", String.valueOf(medicineCount),
                        "linesWithoutPrescription", String.valueOf(withoutPrescription))));
    }

    private boolean allowed(String permission) {
        return permissions.hasPermission(RequestContext.get(), permission,
                System.currentTimeMillis());
    }

    private static DispensingException refuse(String code, String message) {
        return new DispensingException(code, message);
    }

    private static String plain(BigDecimal qty) {
        return qty.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString();
    }

    private static String text(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.replace(String.valueOf((char) 0), "").strip();
        if (t.isEmpty()) {
            return null;
        }
        return t.length() > max ? t.substring(0, max).strip() : t;
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p == null ? null : p.userId();
    }
}
