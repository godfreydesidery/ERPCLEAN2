import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { environment } from '../../../../environments/environment';
import { PlatformSendingDto, TenantSendingDto } from './models/notifications.model';
import { PlatformSendingComponent } from './platform-sending.component';

const none = { used: 0, refused: 0, heldBack: 0 };
const tenant = (over: Partial<TenantSendingDto> = {}): TenantSendingDto => ({
  organisationUid: 'T1', name: 'Duka One', stopped: false, stopReason: null, ownDailyLimit: null, dailyLimit: 200,
  platform: { used: 170, refused: 2, heldBack: 3 }, own: none, ownAccountLimit: null, last30Days: 900, credit: null, ...over,
});
const screen = (over: Partial<PlatformSendingDto> = {}): PlatformSendingDto => ({
  day: '2026-12-28', today: '2026-12-28', stopped: false, stopReason: null, defaultDailyLimit: 200,
  tenants: [tenant(), tenant({ organisationUid: 'T2', name: 'Phone Shop', ownDailyLimit: 10, dailyLimit: 10,
    platform: { used: 10, refused: 0, heldBack: 4 }, stopped: true, stopReason: 'Bounces' })],
  ...over,
});

describe('PlatformSendingComponent', () => {
  const url = `${environment.apiBaseUrl}/platform/notification-sending/EMAIL`;
  let fixture: ComponentFixture<PlatformSendingComponent>;
  let comp: PlatformSendingComponent;
  let http: HttpTestingController;

  const el = (): HTMLElement => fixture.nativeElement as HTMLElement;
  const show = (data: PlatformSendingDto, query = ''): void => {
    http.expectOne(url + query).flush(data);
    fixture.detectChanges();
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    fixture = TestBed.createComponent(PlatformSendingComponent);
    comp = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  });
  afterEach(() => http.verify());

  it('shows usage, limits and stops accessibly', async () => {
    show(screen());
    const text = el().textContent ?? '';
    expect(text).toContain('Near the limit');
    expect(text).toContain('Limit reached');
    expect(text).toContain('Bounces');
    await assertA11y(fixture);
  });

  it('SMS shows the OrbixERP account, messages left, and what went through own accounts', async () => {
    show(screen());
    comp.chooseChannel('SMS');
    http.expectOne(url.replace('EMAIL', 'SMS')).flush(screen({
      tenants: [
        tenant({ own: { used: 37, refused: 1, heldBack: 0 }, ownAccountLimit: 450, credit: 1250 }),
        tenant({ organisationUid: 'T2', name: 'Phone Shop', credit: -20, platform: none }),
        tenant({ organisationUid: 'T3', name: 'Cafe', platform: none }),
      ] }));
    fixture.detectChanges();
    const text = el().textContent ?? '';
    for (const s of ['170', '1,250', '37 of 450', '1 refused, 0 not sent', '200 SMS a day', 'None left', 'None bought', 'no messages were left']) {
      expect(text).toContain(s);
    }
    expect(text).toContain('Stop all SMS');
    await assertA11y(fixture);

    comp.open('limit', comp.data()!.tenants[0]);
    fixture.detectChanges();
    expect(el().querySelector('label[for="sending-limit"]')!.textContent).toContain('SMS a day');
    comp.setText('50');
    comp.save();
    http.expectOne(`${url.replace('EMAIL', 'SMS')}/tenants/uid/T1/limit`).flush(null);
    http.expectOne(url.replace('EMAIL', 'SMS')).flush(screen());
  });

  it('does not warn about the limit on a past day, and finds a tenant by name', () => {
    show(screen());
    comp.chooseDay('2026-12-20');
    show(screen({ day: '2026-12-20' }), '?day=2026-12-20');
    expect(el().textContent).not.toContain('Limit reached');
    comp.search.set('phone');
    fixture.detectChanges();
    expect(el().querySelectorAll('tbody tr').length).toBe(1);
  });

  it('needs a reason to stop everything, then says it is stopped', async () => {
    show(screen());
    comp.open('stop', null);
    comp.save();
    fixture.detectChanges();
    expect(el().textContent).toContain('Say why');
    await assertA11y(fixture);
    comp.setText(' Runaway alerts ');
    comp.save();
    const put = http.expectOne(`${url}/stop`);
    expect(put.request.body).toEqual({ stopped: true, reason: 'Runaway alerts' });
    put.flush(null);
    show(screen({ stopped: true, stopReason: 'Runaway alerts' }));
    expect(el().textContent).toContain('All email is stopped.');
  });

  it('an empty limit means the default for a tenant, but is refused for the default itself', () => {
    show(screen());
    comp.open('limit', null);
    comp.setText('');
    comp.save();
    expect(comp.dialogError()).toContain('whole number');
    comp.open('limit', comp.data()!.tenants[1]);
    comp.setText('');
    comp.save();
    const put = http.expectOne(`${url}/tenants/uid/T2/limit`);
    expect(put.request.body).toEqual({ dailyLimit: null });
    put.flush({ errors: ['Not allowed.'] }, { status: 403, statusText: 'Forbidden' });
    expect(comp.dialogError()).toBe('Not allowed.');
  });
});
