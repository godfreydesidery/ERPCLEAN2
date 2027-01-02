import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';

/** Mirrors SetupCheckItemDto. */
export interface SetupCheckItem {
  code: string;
  count: number;
  examples: string[];
  /** Good to know, not something to put right. */
  note: boolean;
}

/** Mirrors TenantHealthDto. */
export interface TenantHealth {
  organisationUid: string;
  openItems: number;
  lastSaleAt: string | null;
  lastSignInAt: string | null;
  abandoned: boolean;
  possibleDuplicates: string[];
}

@Injectable({ providedIn: 'root' })
export class SetupCheckService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/setup-check`;

  check(companyId: string): Observable<SetupCheckItem[]> {
    return this.http.get<SetupCheckItem[]>(this.base, { params: { companyId } });
  }

  /** Platform operator only. */
  tenants(): Observable<TenantHealth[]> {
    return this.http.get<TenantHealth[]>(`${this.base}/tenants`);
  }
}
