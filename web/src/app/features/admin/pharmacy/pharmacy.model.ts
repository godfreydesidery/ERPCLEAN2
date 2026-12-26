/** Pharmacy API shapes (ADR-0087). Field names equal the backend `modules/pharmacy/domain/dto`. */

export type MedicineClass = 'GENERAL' | 'PRESCRIPTION' | 'CONTROLLED';
export type PrescriptionStatus = 'ACTIVE' | 'CANCELLED';
export type DispenseKind = 'DISPENSE' | 'REVERSAL';
export type PrescriptionAction = 'OFF' | 'RECORD' | 'REQUIRE';
export type PatientStatus = 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';

export const MEDICINE_CLASS_LABELS: Record<MedicineClass, string> = {
  GENERAL: 'No prescription needed',
  PRESCRIPTION: 'Prescription only',
  CONTROLLED: 'Controlled medicine',
};

/** `medicine` on a product (GET /products); null when nothing is set. */
export interface ProductMedicineInfo {
  genericName: string | null;
  strength: string | null;
  dosageForm: string | null;
  medicineClass: MedicineClass;
}

export interface MedicineDto {
  productUid: string;
  productName: string;
  genericName: string | null;
  strength: string | null;
  dosageForm: string | null;
  medicineClass: MedicineClass | null;
  controlledSince: string | null;
  batchTracked: boolean;
}

export interface SaveMedicineRequest {
  genericName: string | null;
  strength: string | null;
  dosageForm: string | null;
  medicineClass: MedicineClass;
}

export interface EqualMedicineDto {
  productId: string;
  productUid: string;
  code: string;
  name: string;
  genericName: string | null;
  strength: string | null;
  dosageForm: string | null;
  baseUnitUid: string;
  baseUnitName: string;
  inDateQty: number;
}

export interface PatientDto {
  id: string;
  uid: string;
  fullName: string;
  phone: string | null;
  birthDate: string | null;
  status: PatientStatus;
}

export interface SavePatientRequest {
  companyId: string;
  fullName: string;
  phone: string | null;
  birthDate: string | null;
  status: PatientStatus;
}

export interface PrescriptionLineDto {
  uid: string;
  lineNo: number;
  productId: string;
  productUid: string;
  productName: string;
  genericName: string | null;
  strength: string | null;
  dosageForm: string | null;
  medicineClass: MedicineClass | null;
  directions: string | null;
  qtyInBase: number;
  baseUnitName: string | null;
  allowEqual: boolean;
  allowedQty: number;
  dispensedQty: number;
  remainingQty: number;
  availableNowQty: number;
  nextSupplyFrom: string | null;
}

export interface PrescriptionDto {
  id: string;
  uid: string;
  prescriptionNumber: string;
  paperNumber: string | null;
  status: PrescriptionStatus;
  cancelReason: string | null;
  patientUid: string;
  patientName: string;
  prescriberName: string;
  prescriberRegNo: string | null;
  facilityName: string | null;
  prescribedOn: string;
  validUntil: string | null;
  repeatsAllowed: number;
  repeatIntervalDays: number | null;
  editable: boolean;
  createdAt: string;
  lines: PrescriptionLineDto[];
}

export interface SavePrescriptionRequest {
  companyId: string;
  patientUid: string;
  paperNumber: string | null;
  prescriberName: string;
  prescriberRegNo: string | null;
  facilityName: string | null;
  prescribedOn: string;
  validUntil: string | null;
  repeatsAllowed: number;
  repeatIntervalDays: number | null;
  lines: { productUid: string; directions: string | null; qtyInBase: number; allowEqual: boolean }[];
}

export interface DispenseDto {
  uid: string;
  kind: DispenseKind;
  dispensedAt: string;
  invoiceUid: string | null;
  invoiceNumber: string | null;
  productUid: string;
  productName: string;
  medicineClass: MedicineClass;
  qtyInBase: number;
  patientUid: string | null;
  patientName: string | null;
  prescriptionUid: string | null;
  prescriptionNumber: string | null;
  noPrescriptionReason: string | null;
  authorisedByName: string | null;
  witnessedByName: string | null;
  dispensedByName: string | null;
  collectedByName: string | null;
  collectedByIdNo: string | null;
}

export interface PatientHistoryDto {
  patient: PatientDto;
  prescriptions: PrescriptionDto[];
  dispenses: DispenseDto[];
}

export interface ControlledProductDto {
  productId: string;
  productUid: string;
  code: string;
  name: string;
  genericName: string | null;
  strength: string | null;
  dosageForm: string | null;
  baseUnitName: string | null;
  onHandQty: number;
}

export interface ControlledRegisterRowDto {
  postedAt: string;
  locationUid: string;
  locationName: string;
  lotNumber: string | null;
  expiryDate: string | null;
  movementType: string;
  documentType: string | null;
  documentNumber: string | null;
  quantity: number;
  balance: number;
  patientName: string | null;
  prescriberName: string | null;
  prescriberRegNo: string | null;
  prescriptionNumber: string | null;
  customerName: string | null;
  dispensedByName: string | null;
  witnessedByName: string | null;
}

export interface BatchBalanceDto {
  locationUid: string;
  locationName: string;
  lotNumber: string | null;
  expiryDate: string | null;
  quantity: number;
}

export interface WaitingSaleDto {
  invoiceUid: string;
  invoiceNumber: string;
  finalisedAt: string;
  qtyInBase: number;
}

export interface ControlledRegisterDto {
  product: ControlledProductDto;
  rows: ControlledRegisterRowDto[];
  balances: BatchBalanceDto[];
  waiting: WaitingSaleDto[];
}

export interface ControlledCheckDto {
  uid: string;
  createdAt: string;
  productUid: string;
  productName: string;
  locationName: string;
  lotNumber: string | null;
  bookQty: number;
  countedQty: number;
  difference: number;
  note: string | null;
  countedByName: string;
  witnessedByName: string | null;
}

export interface SaveControlledCheckRequest {
  productUid: string;
  locationUid: string;
  lotNumber: string | null;
  countedQty: number;
  note: string | null;
  witnessUid: string;
}

/** Generic name, strength and form, e.g. "Amoxicillin 500 mg Capsule". */
export function medicineLabel(m: {
  genericName?: string | null;
  strength?: string | null;
  dosageForm?: string | null;
}): string {
  return [m.genericName, m.strength, m.dosageForm].filter(Boolean).join(' ');
}
