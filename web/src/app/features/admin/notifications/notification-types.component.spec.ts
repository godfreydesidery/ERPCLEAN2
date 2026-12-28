import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { environment } from '../../../../environments/environment';
import { SessionStore } from '../../../core/auth/session.store';
import { NotificationTypeDto } from './models/notifications.model';
import { NotificationTypesComponent } from './notification-types.component';

const url = `${environment.apiBaseUrl}/admin/notifications/types`;
const type = (over: Partial<NotificationTypeDto> = {}): NotificationTypeDto => ({
  id: '1', uid: 'T1', companyId: '1', typeKey: 'APPROVAL_PENDING', displayName: 'Approval required', description: '',
  audiencePermission: 'APPROVAL.DECIDE', branchScoped: false, defaultChannels: 'IN_APP,EMAIL', severity: 'HIGH',
  titleTemplate: '', bodyTemplate: '', linkRouteTemplate: '', companyEnabled: true, required: false,
  emailAvailable: true, emailRoleUids: [], emailUserUids: [],
  smsRoleUids: [], smsUserUids: [], status: 'ACTIVE', ...over,
});

describe('NotificationTypesComponent', () => {
  let fixture: ComponentFixture<NotificationTypesComponent>;
  let comp: NotificationTypesComponent;
  let http: HttpTestingController;
  const el = (): HTMLElement => fixture.nativeElement as HTMLElement;

  async function setup(rows: NotificationTypeDto[]): Promise<void> {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const session = TestBed.inject(SessionStore);
    session.clear();
    session.setPermissions(['NOTIFICATION.ADMIN']);
    fixture = TestBed.createComponent(NotificationTypesComponent);
    comp = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    await Promise.resolve();
    http.expectOne(url).flush(rows);
    fixture.detectChanges();
  }

  afterEach(() => {
    http.verify();
    TestBed.inject(SessionStore).clear();
  });

  it('sends the email to chosen people only when some are chosen', async () => {
    await setup([type()]);
    comp.openSettings(comp.rows()[0]);
    http.expectOne(`${url}/APPROVAL_PENDING/recipient-options`).flush({
      roles: [{ uid: 'R1', name: 'Manager' }],
      users: [{ uid: 'U1', name: 'Asha', hasEmail: false, hasPhone: false }],
    });
    comp.toEveryone.set(false);
    fixture.detectChanges();
    expect(el().textContent).toContain('no email address saved');
    await assertA11y(fixture);

    comp.saveSettings();
    expect(comp.formError()).toContain('Choose at least one');

    comp.toggleRecipient('emailRoleUids', 'R1');
    comp.patch({ required: true });
    comp.saveSettings();
    const put = http.expectOne(`${url}/APPROVAL_PENDING/settings`);
    expect(put.request.body).toEqual({ email: true, required: true, emailRoleUids: ['R1'], emailUserUids: [],
      sms: false, smsRoleUids: [], smsUserUids: [] });
    put.flush(type({ required: true, emailRoleUids: ['R1'] }));
    fixture.detectChanges();
    expect(comp.editing()).toBeNull();
    expect(el().textContent).toContain('Cannot be muted');
  });

  it('SMS goes only to chosen people and says who has no mobile number', async () => {
    await setup([type({ defaultChannels: 'IN_APP' })]);
    comp.openSettings(comp.rows()[0]);
    http.expectOne(`${url}/APPROVAL_PENDING/recipient-options`).flush({
      roles: [], users: [{ uid: 'U1', name: 'Asha', hasEmail: true, hasPhone: false }],
    });
    comp.patch({ sms: true });
    fixture.detectChanges();
    expect(el().textContent).toContain('no mobile number saved');
    await assertA11y(fixture);

    comp.saveSettings();
    expect(comp.formError()).toContain('for the SMS');
    comp.toggleRecipient('smsUserUids', 'U1');
    comp.saveSettings();
    const put = http.expectOne(`${url}/APPROVAL_PENDING/settings`);
    expect(put.request.body).toMatchObject({ email: false, sms: true, smsUserUids: ['U1'] });
    put.flush(type({ defaultChannels: 'IN_APP,SMS', smsUserUids: ['U1'] }));
    fixture.detectChanges();
    expect(el().textContent).toContain('In the app, SMS');
  });

  it('an alert that cannot be emailed yet says so and shows as in the app only', async () => {
    await setup([type({ typeKey: 'LOW_STOCK', emailAvailable: false })]);
    expect(el().textContent).not.toContain('In the app, Email');
    comp.openSettings(comp.rows()[0]);
    fixture.detectChanges();
    expect(el().textContent).toContain('not sent by email or SMS yet');
    comp.saveSettings();
    expect(http.expectOne(`${url}/LOW_STOCK/settings`).request.body.email).toBe(false);
  });
});
