import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../core/api/api-response.model';
import { SILENT_ERROR, SKIP_UNWRAP } from '../../../core/api/http-context.tokens';
import { environment } from '../../../../environments/environment';
import {
  ControlledCheckDto,
  ControlledProductDto,
  ControlledRegisterDto,
  DispenseDto,
  EqualMedicineDto,
  MedicineDto,
  PatientDto,
  PatientHistoryDto,
  PrescriptionDto,
  SaveControlledCheckRequest,
  SaveMedicineRequest,
  SavePatientRequest,
  SavePrescriptionRequest,
} from './pharmacy.model';

export interface PharmacyPage<T> {
  rows: T[];
  meta: PageMeta;
}

export const PHARMACY_PAGE_SIZE = 20;

/**
 * Pharmacy API client (ADR-0087). Writes are SILENT_ERROR: each screen shows the server's sentence
 * next to the form that caused it.
 */
@Injectable({ providedIn: 'root' })
export class PharmacyService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/pharmacy`;

  // ── Medicines ─────────────────────────────────────────────────────────────

  genericNames(companyId: string, q: string): Observable<string[]> {
    return this.http.get<string[]>(`${this.base}/generic-names`, { params: { companyId, q } });
  }

  medicine(productUid: string): Observable<MedicineDto> {
    return this.http.get<MedicineDto>(`${this.base}/medicines/product/uid/${productUid}`, silent());
  }

  saveMedicine(productUid: string, request: SaveMedicineRequest): Observable<MedicineDto> {
    return this.http.put<MedicineDto>(`${this.base}/medicines/product/uid/${productUid}`, request, silent());
  }

  equalMedicines(productUid: string): Observable<EqualMedicineDto[]> {
    return this.http.get<EqualMedicineDto[]>(`${this.base}/medicines/product/uid/${productUid}/equals`, silent());
  }

  // ── Patients ──────────────────────────────────────────────────────────────

  patients(companyId: string, q: string, page = 0, size = PHARMACY_PAGE_SIZE): Observable<PharmacyPage<PatientDto>> {
    return this.page<PatientDto>('patients', this.params({ companyId, q }, page, size), page, size);
  }

  createPatient(request: SavePatientRequest): Observable<PatientDto> {
    return this.http.post<PatientDto>(`${this.base}/patients`, request, silent());
  }

  updatePatient(uid: string, request: SavePatientRequest): Observable<PatientDto> {
    return this.http.put<PatientDto>(`${this.base}/patients/uid/${uid}`, request, silent());
  }

  /** The server writes each opening to the audit log: call it only when the page is opened. */
  patientHistory(uid: string): Observable<PatientHistoryDto> {
    return this.http.get<PatientHistoryDto>(`${this.base}/patients/uid/${uid}/history`);
  }

  // ── Prescriptions ─────────────────────────────────────────────────────────

  prescriptions(
    companyId: string,
    filter: { patientUid?: string; q?: string },
    page = 0,
    size = PHARMACY_PAGE_SIZE,
  ): Observable<PharmacyPage<PrescriptionDto>> {
    return this.page<PrescriptionDto>('prescriptions', this.params({ companyId, ...filter }, page, size), page, size);
  }

  prescription(uid: string): Observable<PrescriptionDto> {
    return this.http.get<PrescriptionDto>(`${this.base}/prescriptions/uid/${uid}`);
  }

  createPrescription(request: SavePrescriptionRequest): Observable<PrescriptionDto> {
    return this.http.post<PrescriptionDto>(`${this.base}/prescriptions`, request, silent());
  }

  updatePrescription(uid: string, request: SavePrescriptionRequest): Observable<PrescriptionDto> {
    return this.http.put<PrescriptionDto>(`${this.base}/prescriptions/uid/${uid}`, request, silent());
  }

  cancelPrescription(uid: string, reason: string): Observable<PrescriptionDto> {
    return this.http.post<PrescriptionDto>(`${this.base}/prescriptions/uid/${uid}/cancel`, { reason }, silent());
  }

  // ── Supplies and the controlled register (active branch) ──────────────────

  dispenses(
    companyId: string,
    filter: { from: string; to: string; withoutPrescription: boolean },
    page = 0,
    size = PHARMACY_PAGE_SIZE,
  ): Observable<PharmacyPage<DispenseDto>> {
    const params = this.params(
      { companyId, from: filter.from, to: filter.to, withoutPrescription: String(filter.withoutPrescription) },
      page,
      size,
    );
    return this.page<DispenseDto>('dispenses', params, page, size);
  }

  controlledProducts(): Observable<ControlledProductDto[]> {
    return this.http.get<ControlledProductDto[]>(`${this.base}/controlled/products`);
  }

  controlledRegister(productUid: string, from: string, to: string): Observable<ControlledRegisterDto> {
    return this.http.get<ControlledRegisterDto>(`${this.base}/controlled/register`, {
      params: { productUid, from, to },
    });
  }

  controlledChecks(productUid: string): Observable<ControlledCheckDto[]> {
    return this.http.get<ControlledCheckDto[]>(`${this.base}/controlled/checks`, { params: { productUid } });
  }

  createControlledCheck(request: SaveControlledCheckRequest): Observable<ControlledCheckDto> {
    return this.http.post<ControlledCheckDto>(`${this.base}/controlled/checks`, request, silent());
  }

  // ── Helpers ───────────────────────────────────────────────────────────────

  private params(values: Record<string, string | undefined>, page: number, size: number): HttpParams {
    let params = new HttpParams().set('page', String(page)).set('size', String(size));
    for (const [key, value] of Object.entries(values)) {
      if (value?.trim()) params = params.set(key, value.trim());
    }
    return params;
  }

  private page<T>(path: string, params: HttpParams, page: number, size: number): Observable<PharmacyPage<T>> {
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http.get<ApiResponse<T[]>>(`${this.base}/${path}`, { params, context }).pipe(
      map((env) => ({
        rows: env.data ?? [],
        meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
      })),
    );
  }
}

function silent(): { context: HttpContext } {
  return { context: new HttpContext().set(SILENT_ERROR, true) };
}
