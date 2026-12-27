import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import type { PosSessionDto } from './models/pos.model';
import { PosSessionSafeComponent } from './pos-session-safe.component';

const SESSION = { uid: 'S1', status: 'OPEN', safeAccountName: 'Main safe' } as PosSessionDto;

function setup(perms: string[], session: PosSessionDto = SESSION, topUps: object[] = []) {
  const alerts = { success: vi.fn(), error: vi.fn() };
  TestBed.configureTestingModule({
    imports: [PosSessionSafeComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(),
      { provide: AlertService, useValue: alerts },
      { provide: SessionStore, useValue: { hasPermission: (p: string) => perms.includes(p) } },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(PosSessionSafeComponent);
  fixture.componentRef.setInput('posSession', session);
  fixture.detectChanges();
  http.expectOne((r) => r.method === 'GET' && r.url.endsWith('/pos/sessions/uid/S1/top-ups')).flush(topUps);
  fixture.detectChanges();
  return { http, fixture, alerts, cmp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
}

describe('PosSessionSafeComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('sends the same key again when a safe drop is retried, and shows what the server recorded', () => {
    const { http, cmp, alerts } = setup(['POS.SESSION.OPEN']);
    let moved = 0;
    cmp.moved.subscribe(() => moved++);
    cmp.open('drop');
    cmp.amount.set(5000 as unknown as string);
    cmp.submit();
    const first = http.expectOne((r) => r.url.endsWith('/uid/S1/safe-drops'));
    expect(first.request.body).toEqual({ amount: '5000' });
    const key = first.request.headers.get('Idempotency-Key');
    expect(key).toBeTruthy();
    first.error(new ProgressEvent('error'));
    expect(cmp.formError()).toContain('will not be recorded twice');

    cmp.submit();
    const second = http.expectOne((r) => r.url.endsWith('/uid/S1/safe-drops'));
    expect(second.request.headers.get('Idempotency-Key')).toBe(key);
    second.flush({ uid: 'P1', amount: 5000 });
    expect(alerts.success).toHaveBeenCalledWith('Cash moved to the safe', '5,000.00');
    expect(moved).toBe(1);
    expect(cmp.move()).toBeNull();

    cmp.open('drop');
    cmp.amount.set('10');
    cmp.submit();
    const next = http.expectOne((r) => r.url.endsWith('/safe-drops'));
    expect(next.request.headers.get('Idempotency-Key')).not.toBe(key);
  });

  it('asks a supervisor before a cashier adds float', () => {
    const { http, fixture, cmp, el } = setup(['POS.SESSION.OPEN']);
    cmp.open('topUp');
    cmp.amount.set('2000');
    cmp.submit();
    fixture.detectChanges();
    expect(el.querySelector('app-manager-approval-dialog')).toBeTruthy();
    http.expectNone((r) => r.method === 'POST');

    cmp.onApproved({ authoriserUid: 'U9', authoriserName: 'Neema' });
    const post = http.expectOne((r) => r.method === 'POST' && r.url.endsWith('/uid/S1/top-ups'));
    expect(post.request.body).toEqual({ amount: '2000', authorisedByUid: 'U9' });
    post.flush({ uid: 'T1', amount: 2000 });
    http.expectOne((r) => r.method === 'GET' && r.url.endsWith('/top-ups')).flush([{ uid: 'T1', amount: 2000, recordedByName: 'Asha' }]);
    fixture.detectChanges();
    expect(el.textContent).toContain('Asha');
  });

  it('needs no second person when the caller may reconcile', () => {
    const { http, cmp } = setup(['POS.SESSION.OPEN', 'POS.SESSION.RECONCILE']);
    cmp.open('topUp');
    cmp.amount.set('2000');
    cmp.submit();
    http.expectOne((r) => r.method === 'POST' && r.url.endsWith('/top-ups'));
  });

  it('shows nothing for a till without a safe', () => {
    const { el } = setup(['POS.SESSION.OPEN'], { ...SESSION, safeAccountName: null });
    expect(el.textContent?.trim()).toBe('');
  });

  it('has no axe violations with the form open', async () => {
    const { fixture, cmp } = setup(['POS.SESSION.OPEN'], SESSION, [{ uid: 'T1', amount: 1000, note: 'Change', approvedByName: 'Neema' }]);
    cmp.open('drop');
    await assertA11y(fixture);
  }, 15_000);
});
