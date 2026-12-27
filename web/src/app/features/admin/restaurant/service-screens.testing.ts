import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import type { Provider } from '@angular/core';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { AuthService } from '../../../core/auth/auth.service';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { BatchContextService } from '../stock/batches/batch-context.service';

/** What the ADR-0085 screen specs share: one branch, a non-root user, real services over mocked HTTP. */
export const alerts = { success: vi.fn(), error: vi.fn() };
export const confirmDialog = { confirm: vi.fn(() => Promise.resolve(true)) };

export function screenBed(permissions: readonly string[], extra: Provider[] = []): HttpTestingController {
  vi.clearAllMocks();
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: AlertService, useValue: alerts },
      { provide: ConfirmService, useValue: confirmDialog },
      {
        provide: AuthService,
        useValue: { myBranches: () => of([{ branchUid: 'BR1', branchName: 'Main', isDefault: true }]) },
      },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: (code: string) => permissions.includes(code),
          activeBranchUid: signal('BR1'),
          user: signal(null),
        },
      },
      { provide: BatchContextService, useValue: { company: () => of({ id: '10', uid: 'CO1' }) } },
      ...extra,
    ],
  });
  return TestBed.inject(HttpTestingController);
}

/** Answers the one waiting request to this path (query ignored) and returns it. */
export function answer(http: HttpTestingController, path: string, body: unknown, method = 'GET') {
  const call = http.expectOne((r) => r.method === method && r.url === `/api/v1${path}`);
  call.flush(body as object);
  return call.request;
}

export function textOf(fixture: { nativeElement: unknown }): string {
  return (fixture.nativeElement as HTMLElement).textContent ?? '';
}
