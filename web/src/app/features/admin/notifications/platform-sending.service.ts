import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { PlatformSendingDto } from './models/notifications.model';

/** The platform operator's usage view, limits and stops. A null tenant means every tenant. */
@Injectable({ providedIn: 'root' })
export class PlatformSendingService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/platform/notification-sending/EMAIL`;

  view(day: string | null): Observable<PlatformSendingDto> {
    return this.http.get<PlatformSendingDto>(this.base, { params: day ? new HttpParams().set('day', day) : undefined });
  }

  stop(tenantUid: string | null, stopped: boolean, reason: string | null): Observable<void> {
    return this.http.put<void>(`${this.target(tenantUid)}/stop`, { stopped, reason });
  }

  limit(tenantUid: string | null, dailyLimit: number | null): Observable<void> {
    return this.http.put<void>(`${this.target(tenantUid)}/limit`, { dailyLimit });
  }

  private target(tenantUid: string | null): string {
    return tenantUid ? `${this.base}/tenants/uid/${tenantUid}` : this.base;
  }
}
