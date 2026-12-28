import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import {
  ChannelMode,
  NotificationAccountDto,
  NotificationAccountStatus,
  NotificationAccountsDto,
  SaveNotificationAccountRequest,
  TestAccountResultDto,
} from './models/notifications.model';

/** Sending accounts of the tenant, or of the platform itself (`platform` = true). */
@Injectable({ providedIn: 'root' })
export class NotificationAccountsService {
  private readonly http = inject(HttpClient);

  private base(platform: boolean): string {
    return `${environment.apiBaseUrl}${platform ? '/platform' : ''}/notification-accounts`;
  }

  list(platform: boolean): Observable<NotificationAccountsDto> {
    return this.http.get<NotificationAccountsDto>(this.base(platform));
  }

  /** Adds an account, or changes the one with this uid. */
  save(platform: boolean, uid: string | null, request: SaveNotificationAccountRequest): Observable<NotificationAccountDto> {
    return uid
      ? this.http.put<NotificationAccountDto>(`${this.base(platform)}/uid/${uid}`, request)
      : this.http.post<NotificationAccountDto>(this.base(platform), request);
  }

  setStatus(platform: boolean, uid: string, status: NotificationAccountStatus): Observable<NotificationAccountDto> {
    return this.http.put<NotificationAccountDto>(`${this.base(platform)}/uid/${uid}/status`, { status });
  }

  test(platform: boolean, uid: string, to: string): Observable<TestAccountResultDto> {
    return this.http.post<TestAccountResultDto>(`${this.base(platform)}/uid/${uid}/test`, { to });
  }

  chooseChannel(channel: string, mode: ChannelMode): Observable<NotificationAccountsDto> {
    return this.http.put<NotificationAccountsDto>(`${this.base(false)}/channels/${channel}`, { mode });
  }

  /** Null goes back to the default. */
  limitOwn(channel: string, dailyLimit: number | null): Observable<NotificationAccountsDto> {
    return this.http.put<NotificationAccountsDto>(`${this.base(false)}/channels/${channel}/limit`, { dailyLimit });
  }
}
