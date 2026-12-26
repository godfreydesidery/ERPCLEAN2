import '../core/json.dart';

/// Medicines and prescriptions at the till (ERP ADR-0087).
enum MedicineClass {
  general('GENERAL'),
  prescription('PRESCRIPTION'),
  controlled('CONTROLLED');

  const MedicineClass(this.wire);
  final String wire;

  /// Sold only against a prescription (or, for [prescription], an override).
  bool get restricted => this != general;

  static MedicineClass fromWire(String? w) =>
      MedicineClass.values.firstWhere((c) => c.wire == w, orElse: () => general);
}

/// The medicine details a product carries. Null on a product from an older
/// server and on one that is not set up as a medicine.
class MedicineInfo {
  const MedicineInfo(
      {this.genericName, this.strength, this.dosageForm, this.medicineClass = MedicineClass.general});

  final String? genericName;
  final String? strength;
  final String? dosageForm;
  final MedicineClass medicineClass;

  /// "Paracetamol · 500 mg · Tablet"
  String get describe => describeMedicine(genericName, strength, dosageForm);

  /// Same generic, strength and form; a blank generic never matches.
  bool sameAs(String? generic, String? strength, String? form) {
    String k(String? s) => (s ?? '').trim().toLowerCase();
    return k(genericName).isNotEmpty &&
        k(genericName) == k(generic) &&
        k(this.strength) == k(strength) &&
        k(dosageForm) == k(form);
  }

  factory MedicineInfo.fromJson(Map<String, dynamic> j) => MedicineInfo(
        genericName: asStr(j['genericName']),
        strength: asStr(j['strength']),
        dosageForm: asStr(j['dosageForm']),
        medicineClass: MedicineClass.fromWire(asStr(j['medicineClass'])),
      );

  Map<String, dynamic> toJson() => {
        'genericName': genericName,
        'strength': strength,
        'dosageForm': dosageForm,
        'medicineClass': medicineClass.wire,
      };
}

String describeMedicine(String? generic, String? strength, String? form) => [
      for (final s in [generic, strength, form])
        if ((s ?? '').trim().isNotEmpty) s!.trim(),
    ].join(' · ');

/// What the company does about prescription medicines.
enum PrescriptionAction {
  off('OFF'),
  record('RECORD'),
  require('REQUIRE');

  const PrescriptionAction(this.wire);
  final String wire;

  static PrescriptionAction fromWire(String? w) =>
      PrescriptionAction.values.firstWhere((a) => a.wire == w, orElse: () => off);
}

class PharmacyPolicy {
  const PharmacyPolicy({this.action = PrescriptionAction.off, this.controlledSecondPerson = false});

  final PrescriptionAction action;
  final bool controlledSecondPerson;

  factory PharmacyPolicy.fromJson(Map<String, dynamic> j) => PharmacyPolicy(
        action: PrescriptionAction.fromWire(asStr(j['prescriptionAction'])),
        controlledSecondPerson: asBool(j['controlledSecondPerson']),
      );

  Map<String, dynamic> toJson() => {
        'prescriptionAction': action.wire,
        'controlledSecondPerson': controlledSecondPerson,
      };
}

/// Another product with the same generic, strength, form and base unit.
class EqualMedicine {
  const EqualMedicine(
      {required this.productId,
      required this.productUid,
      required this.code,
      required this.name,
      this.baseUnitName,
      this.inDateQty});

  final String productId;
  final String productUid;
  final String code;
  final String name;
  final String? baseUnitName;

  /// Stock that has not expired; null when not known (offline).
  final double? inDateQty;

  factory EqualMedicine.fromJson(Map<String, dynamic> j) => EqualMedicine(
        productId: asStrOr(j['productId']),
        productUid: asStrOr(j['productUid']),
        code: asStrOr(j['code']),
        name: asStrOr(j['name']),
        baseUnitName: asStr(j['baseUnitName']),
        inDateQty: asNum(j['inDateQty']),
      );
}

class Patient {
  const Patient({required this.uid, required this.fullName, this.phone, this.birthDate, this.status});

  final String uid;
  final String fullName;
  final String? phone;
  final String? birthDate;
  final String? status;

  bool get isActive => status == null || status == 'ACTIVE';

  factory Patient.fromJson(Map<String, dynamic> j) => Patient(
        uid: asStrOr(j['uid']),
        fullName: asStrOr(j['fullName']),
        phone: asStr(j['phone']),
        birthDate: asStr(j['birthDate']),
        status: asStr(j['status']),
      );
}

class PrescriptionLine {
  const PrescriptionLine({
    required this.uid,
    required this.productId,
    required this.productUid,
    required this.productName,
    this.genericName,
    this.strength,
    this.dosageForm,
    this.directions,
    this.baseUnitName,
    this.allowEqual = false,
    this.allowedQty = 0,
    this.dispensedQty = 0,
    this.remainingQty = 0,
    this.availableNowQty = 0,
    this.nextSupplyFrom,
  });

  final String uid;
  final String productId;
  final String productUid;
  final String productName;
  final String? genericName;
  final String? strength;
  final String? dosageForm;
  final String? directions;
  final String? baseUnitName;

  /// The prescriber accepts another brand of the same medicine.
  final bool allowEqual;
  final double allowedQty;
  final double dispensedQty;
  final double remainingQty;

  /// What may be sold today: 0 while the repeat interval runs.
  final double availableNowQty;
  final String? nextSupplyFrom;

  factory PrescriptionLine.fromJson(Map<String, dynamic> j) => PrescriptionLine(
        uid: asStrOr(j['uid']),
        productId: asStrOr(j['productId']),
        productUid: asStrOr(j['productUid']),
        productName: asStrOr(j['productName']),
        genericName: asStr(j['genericName']),
        strength: asStr(j['strength']),
        dosageForm: asStr(j['dosageForm']),
        directions: asStr(j['directions']),
        baseUnitName: asStr(j['baseUnitName']),
        allowEqual: asBool(j['allowEqual']),
        allowedQty: asNumOr(j['allowedQty']),
        dispensedQty: asNumOr(j['dispensedQty']),
        remainingQty: asNumOr(j['remainingQty']),
        availableNowQty: asNumOr(j['availableNowQty']),
        nextSupplyFrom: asStr(j['nextSupplyFrom']),
      );
}

class Prescription {
  const Prescription({
    required this.uid,
    required this.prescriptionNumber,
    this.paperNumber,
    this.status = 'ACTIVE',
    this.patientName = '',
    this.prescriberName = '',
    this.prescriberRegNo,
    this.facilityName,
    this.prescribedOn,
    this.validUntil,
    this.lines = const [],
  });

  final String uid;
  final String prescriptionNumber;
  final String? paperNumber;
  final String status;
  final String patientName;
  final String prescriberName;
  final String? prescriberRegNo;
  final String? facilityName;
  final String? prescribedOn;
  final String? validUntil;
  final List<PrescriptionLine> lines;

  bool get isActive => status == 'ACTIVE';

  factory Prescription.fromJson(Map<String, dynamic> j) => Prescription(
        uid: asStrOr(j['uid']),
        prescriptionNumber: asStrOr(j['prescriptionNumber']),
        paperNumber: asStr(j['paperNumber']),
        status: asStrOr(j['status'], 'ACTIVE'),
        patientName: asStrOr(j['patientName']),
        prescriberName: asStrOr(j['prescriberName']),
        prescriberRegNo: asStr(j['prescriberRegNo']),
        facilityName: asStr(j['facilityName']),
        prescribedOn: asStr(j['prescribedOn']),
        validUntil: asStr(j['validUntil']),
        lines: asList(j['lines'], PrescriptionLine.fromJson),
      );
}

/// Prescription details typed while there is no internet. Lives in memory and,
/// once sold, in the sealed queue only (ERP ADR-0087).
class OfflinePrescription {
  const OfflinePrescription({
    this.patientName = '',
    this.patientPhone,
    this.prescriberName = '',
    this.prescriberRegNo,
    this.facilityName,
    this.paperNumber,
    this.prescribedOn,
    this.collectedByName,
    this.collectedByIdNo,
  });

  final String patientName;
  final String? patientPhone;
  final String prescriberName;
  final String? prescriberRegNo;
  final String? facilityName;
  final String? paperNumber;
  final String? prescribedOn;
  final String? collectedByName;
  final String? collectedByIdNo;

  /// The server records it only with both names.
  bool get complete => patientName.trim().isNotEmpty && prescriberName.trim().isNotEmpty;

  factory OfflinePrescription.of(Prescription p) => OfflinePrescription(
        patientName: p.patientName,
        prescriberName: p.prescriberName,
        prescriberRegNo: p.prescriberRegNo,
        facilityName: p.facilityName,
        paperNumber: p.paperNumber,
        prescribedOn: p.prescribedOn,
      );

  Map<String, dynamic> toJson() => {
        for (final e in {
          'patientName': patientName,
          'patientPhone': patientPhone,
          'prescriberName': prescriberName,
          'prescriberRegNo': prescriberRegNo,
          'facilityName': facilityName,
          'paperNumber': paperNumber,
          'prescribedOn': prescribedOn,
          'collectedByName': collectedByName,
          'collectedByIdNo': collectedByIdNo,
        }.entries)
          if ((e.value ?? '').trim().isNotEmpty) e.key: e.value!.trim(),
      };

  factory OfflinePrescription.fromJson(Map<String, dynamic> j) => OfflinePrescription(
        patientName: asStrOr(j['patientName']),
        patientPhone: asStr(j['patientPhone']),
        prescriberName: asStrOr(j['prescriberName']),
        prescriberRegNo: asStr(j['prescriberRegNo']),
        facilityName: asStr(j['facilityName']),
        paperNumber: asStr(j['paperNumber']),
        prescribedOn: asStr(j['prescribedOn']),
        collectedByName: asStr(j['collectedByName']),
        collectedByIdNo: asStr(j['collectedByIdNo']),
      );
}

/// The prescription line a basket product is supplied from.
class PrescriptionLink {
  const PrescriptionLink(
      {required this.prescriptionUid, required this.lineUid, this.number, this.allowEqual = false});

  final String prescriptionUid;
  final String lineUid;

  /// Our prescription number, for the screen; not kept with a parked sale.
  final String? number;
  final bool allowEqual;

  /// Uids only: this is what a parked sale keeps.
  Map<String, dynamic> toJson() => {
        'prescriptionUid': prescriptionUid,
        'lineUid': lineUid,
        if (allowEqual) 'allowEqual': true,
      };

  factory PrescriptionLink.fromJson(Map<String, dynamic> j) => PrescriptionLink(
        prescriptionUid: asStrOr(j['prescriptionUid']),
        lineUid: asStrOr(j['lineUid']),
        allowEqual: asBool(j['allowEqual']),
      );
}

/// A person who approved something in the basket, and exactly what they saw.
class DispensingApproval {
  const DispensingApproval({required this.uid, required this.name, required this.covers});
  final String uid;
  final String name;

  /// The medicines and quantities approved; any change ends the approval.
  final String covers;
}

/// How the basket's medicines are being supplied. In memory only.
class Dispensing {
  const Dispensing({
    this.links = const {},
    this.reason,
    this.override,
    this.witness,
    this.collectedByName,
    this.collectedByIdNo,
    this.typed,
  });

  /// Product id → the prescription line it is supplied from.
  final Map<String, PrescriptionLink> links;

  /// Why prescription medicines are sold without a prescription.
  final String? reason;
  final DispensingApproval? override;
  final DispensingApproval? witness;
  final String? collectedByName;
  final String? collectedByIdNo;
  final OfflinePrescription? typed;

  Dispensing copyWith({
    Map<String, PrescriptionLink>? links,
    String? reason,
    DispensingApproval? override,
    bool clearOverride = false,
    DispensingApproval? witness,
    bool clearWitness = false,
    String? collectedByName,
    String? collectedByIdNo,
    OfflinePrescription? typed,
  }) =>
      Dispensing(
        links: links ?? this.links,
        reason: clearOverride ? null : (reason ?? this.reason),
        override: clearOverride ? null : (override ?? this.override),
        witness: clearWitness ? null : (witness ?? this.witness),
        collectedByName: collectedByName ?? this.collectedByName,
        collectedByIdNo: collectedByIdNo ?? this.collectedByIdNo,
        typed: typed ?? this.typed,
      );
}

/// The refusing rules of a sale with medicines (ERP ADR-0087).
const String kPrescriptionRequired = 'PRESCRIPTION_REQUIRED';
const String kControlledPrescriptionRequired = 'CONTROLLED_PRESCRIPTION_REQUIRED';
const String kOverrideNotAccepted = 'OVERRIDE_NOT_ACCEPTED';
const String kWitnessRequired = 'WITNESS_REQUIRED';
const String kPrescriptionNotValid = 'PRESCRIPTION_NOT_VALID';
const String kPrescriptionQuantity = 'PRESCRIPTION_QUANTITY';
const String kRepeatTooSoon = 'REPEAT_TOO_SOON';

bool isDispensingRefusal(String? code) => const {
      kPrescriptionRequired,
      kControlledPrescriptionRequired,
      kOverrideNotAccepted,
      kWitnessRequired,
      kPrescriptionNotValid,
      kPrescriptionQuantity,
      kRepeatTooSoon,
    }.contains(code);
