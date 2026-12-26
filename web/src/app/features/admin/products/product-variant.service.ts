import { HttpClient, HttpContext, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { ApiResponse } from '../../../core/api/api-response.model';
import { SKIP_UNWRAP } from '../../../core/api/http-context.tokens';
import { Money } from '../models/product.model';

export type VariantStatus = 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';

export interface AttributeValue {
  uid: string;
  value: string;
  sortOrder: number;
  status: VariantStatus;
}

/** Something products vary by, such as Colour, with its choices. */
export interface ProductAttribute {
  uid: string;
  name: string;
  status: VariantStatus;
  values: AttributeValue[];
}

export interface VariantAttribute {
  attributeUid: string;
  name: string;
  valueUid: string;
  value: string;
}

export interface Variant {
  productUid: string;
  code: string;
  name: string;
  status: VariantStatus;
  attributes: VariantAttribute[];
  prices: { priceListUid: string; price: Money }[];
  barcode: string | null;
}

export interface VariantGroup {
  uid: string;
  companyId: string;
  name: string;
  status: VariantStatus;
  attributes: { uid: string; name: string }[];
  variantCount: string | number;
  /** Only when one group is read, not in the list. */
  variants: Variant[] | null;
}

export interface NewVariant {
  valueUids: string[];
  name?: string;
  code?: string;
  price?: string;
  barcode?: string;
}

export interface GenerateVariants {
  copyFromProductUid?: string;
  settings?: { baseUnitUid: string };
  priceListUid?: string;
  variants: NewVariant[];
}

export interface GridRow {
  productUid: string;
  price?: string;
  barcode?: string;
  generateBarcode?: boolean;
}

/** Products in several colours or sizes (#489). */
@Injectable({ providedIn: 'root' })
export class ProductVariantService {
  private readonly http = inject(HttpClient);
  private readonly attributes = `${environment.apiBaseUrl}/product-attributes`;
  private readonly groups = `${environment.apiBaseUrl}/product-variant-groups`;

  listAttributes(companyId: string): Observable<ProductAttribute[]> {
    return this.http.get<ProductAttribute[]>(this.attributes, { params: { companyId } });
  }

  createAttribute(companyUid: string, name: string, values: string[]): Observable<ProductAttribute> {
    return this.http.post<ProductAttribute>(this.attributes, { companyUid, name, values });
  }

  updateAttribute(uid: string, name: string, status: VariantStatus): Observable<ProductAttribute> {
    return this.http.put<ProductAttribute>(`${this.attributes}/uid/${uid}`, { name, status });
  }

  addValue(attributeUid: string, value: string): Observable<ProductAttribute> {
    return this.http.post<ProductAttribute>(`${this.attributes}/uid/${attributeUid}/values`, { value });
  }

  updateValue(uid: string, value: string, status: VariantStatus): Observable<ProductAttribute> {
    return this.http.put<ProductAttribute>(`${this.attributes}/values/uid/${uid}`, { value, status });
  }

  listGroups(companyId: string, q: string, page: number, size = 20): Observable<{ rows: VariantGroup[]; total: number }> {
    let params = new HttpParams().set('companyId', companyId).set('page', page).set('size', size);
    if (q.trim()) params = params.set('q', q.trim());
    return this.http
      .get<ApiResponse<VariantGroup[]>>(this.groups, { params, context: new HttpContext().set(SKIP_UNWRAP, true) })
      .pipe(map((env) => ({ rows: env.data ?? [], total: env.meta?.totalElements ?? env.data?.length ?? 0 })));
  }

  getGroup(uid: string): Observable<VariantGroup> {
    return this.http.get<VariantGroup>(this.group(uid));
  }

  createGroup(companyUid: string, name: string, attributeUids: string[]): Observable<VariantGroup> {
    return this.http.post<VariantGroup>(this.groups, { companyUid, name, attributeUids });
  }

  updateGroup(uid: string, name: string, status: VariantStatus): Observable<VariantGroup> {
    return this.http.put<VariantGroup>(this.group(uid), { name, status });
  }

  generate(uid: string, request: GenerateVariants): Observable<VariantGroup> {
    return this.http.post<VariantGroup>(`${this.group(uid)}/generate`, request);
  }

  link(uid: string, productUid: string, valueUids: string[]): Observable<VariantGroup> {
    return this.http.post<VariantGroup>(`${this.group(uid)}/products`, { productUid, valueUids });
  }

  unlink(uid: string, productUid: string): Observable<VariantGroup> {
    return this.http.delete<VariantGroup>(`${this.group(uid)}/products/${productUid}`);
  }

  saveGrid(uid: string, priceListUid: string | undefined, rows: GridRow[]): Observable<VariantGroup> {
    return this.http.put<VariantGroup>(`${this.group(uid)}/grid`, { priceListUid, rows });
  }

  private group(uid: string): string {
    return `${this.groups}/uid/${uid}`;
  }
}

/** The server's own words for a refusal, else `fallback`. */
export function reasonFrom(err: unknown, fallback: string): string {
  const errors = err instanceof HttpErrorResponse ? (err.error as { errors?: string[] } | null)?.errors : null;
  return errors?.[0] ?? fallback;
}
