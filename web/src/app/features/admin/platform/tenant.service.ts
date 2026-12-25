import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_ERROR } from '../../../core/api/http-context.tokens';
import { environment } from '../../../../environments/environment';
import { Organisation } from '../models/organisation.model';
import { CreateTenantRequest, TenantEntry, TenantSummary } from './tenant.model';

/** Platform-operator API client for tenant organisations. Typed to the unwrapped DTOs. */
@Injectable({ providedIn: 'root' })
export class TenantService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/organisations`;

  list(): Observable<TenantSummary[]> {
    return this.http.get<TenantSummary[]>(`${this.base}/tenants`);
  }

  create(request: CreateTenantRequest): Observable<Organisation> {
    return this.http.post<Organisation>(this.base, request);
  }

  suspend(uid: string): Observable<Organisation> {
    return this.http.post<Organisation>(`${this.base}/uid/${uid}/suspend`, {});
  }

  /**
   * Creates the platform organisation and moves the signed-in operator into it (owner,
   * 2026-11-07). The confirmation is the exact name of the organisation being left.
   */
  createPlatform(confirmName: string): Observable<Organisation> {
    return this.http.post<Organisation>(`${this.base}/platform`, { confirmName });
  }

  /**
   * The branch the platform operator enters this tenant through (a default branch, in any of its
   * companies). SILENT_ERROR: the Tenants screen shows a refusal inline, so no global pop-up too.
   */
  entry(uid: string): Observable<TenantEntry> {
    return this.http.get<TenantEntry>(`${this.base}/uid/${uid}/entry`, {
      context: new HttpContext().set(SILENT_ERROR, true),
    });
  }

  /** Sets a tenant's brand colour (`#rrggbb`), or clears it back to the default with null (V118). */
  setBrandColor(uid: string, brandColor: string | null): Observable<Organisation> {
    return this.http.put<Organisation>(`${this.base}/uid/${uid}/brand-color`, { brandColor });
  }

  resume(uid: string): Observable<Organisation> {
    return this.http.post<Organisation>(`${this.base}/uid/${uid}/resume`, {});
  }
}
