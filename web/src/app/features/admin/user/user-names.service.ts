import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { UserService } from './user.service';

/**
 * User id to name, for screens whose data carries only the id. Empty when the signed-in user may
 * not read users, so the screen shows a dash and never the bare id.
 */
@Injectable({ providedIn: 'root' })
export class UserNamesService {
  private readonly users = inject(UserService);
  private readonly session = inject(SessionStore);

  byId(): Observable<Map<string, string>> {
    if (!this.session.hasPermission('USER.VIEW')) return of(new Map());
    return this.users.list().pipe(
      map((list) => new Map(list.map((u) => [String(u.id), u.displayName || u.username]))),
      catchError(() => of(new Map<string, string>())),
    );
  }
}
