import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { assertA11y } from '../../../../testing/a11y.helper';
import { environment } from '../../../../environments/environment';
import { NotificationAccountDto, NotificationAccountsDto } from './models/notifications.model';
import { NotificationAccountsComponent } from './notification-accounts.component';

const account = (over: Partial<NotificationAccountDto> = {}): NotificationAccountDto => ({
  uid: 'A1', channel: 'EMAIL', provider: 'smtp', name: 'Office mail', priority: 1, status: 'DRAFT',
  companyOnly: false, editable: true, settings: { host: 'smtp.example.com', port: '587', from: 'shop@example.com' },
  savedSecrets: { password: '••••word' }, secretsUnreadable: false, lastTestedAt: null, lastSentAt: null,
  lastFailedAt: null, lastError: null, ...over,
});

const screen = (over: Partial<NotificationAccountsDto> = {}): NotificationAccountsDto => ({
  canManageTenant: true, secretsReady: true,
  channels: [{ channel: 'EMAIL', mode: 'PLATFORM', platformReady: true }],
  providers: [{ channel: 'EMAIL', code: 'smtp', name: 'Email (SMTP)', fields: [
    { key: 'host', label: 'Mail server', secret: false, required: true },
    { key: 'port', label: 'Port', secret: false, required: true },
    { key: 'password', label: 'Password', secret: true, required: false },
    { key: 'from', label: 'Sender address', secret: false, required: true },
  ] }],
  accounts: [account()], ...over,
});

describe('NotificationAccountsComponent', () => {
  let fixture: ComponentFixture<NotificationAccountsComponent>;
  let comp: NotificationAccountsComponent;
  let http: HttpTestingController;
  let url: string;

  function setup(data: NotificationAccountsDto, platform = false): void {
    url = `${environment.apiBaseUrl}${platform ? '/platform' : ''}/notification-accounts`;
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { data: platform ? { platform: true } : {} } } }],
    });
    fixture = TestBed.createComponent(NotificationAccountsComponent);
    comp = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(url).flush(data);
    fixture.detectChanges();
  }

  const el = (): HTMLElement => fixture.nativeElement as HTMLElement;
  const radio = (mode: string): HTMLInputElement => el().querySelector(`#EMAIL-${mode}`)!;

  afterEach(() => http.verify({ ignoreCancelled: true }));

  it('lists the accounts and the channel choice accessibly', async () => {
    setup(screen());
    expect(el().textContent).toContain('Office mail');
    expect(el().textContent).toContain('Not tested');
    expect(radio('PLATFORM').checked).toBe(true);
    await assertA11y(fixture);
  });

  it('a refused choice goes back to the saved one', async () => {
    setup(screen());
    radio('OWN').click();
    await fixture.whenStable();
    http.expectOne(`${url}/channels/EMAIL`).flush(
      { errors: ['Add your own account, test it and turn it on first.'] }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(radio('PLATFORM').checked).toBe(true);
  });

  it('editing never shows the password and leaves it out when it is not typed', async () => {
    setup(screen());
    comp.openEdit(account());
    fixture.detectChanges();
    expect((el().querySelector('#acc-password') as HTMLInputElement).value).toBe('');
    expect(el().textContent).toContain('Saved: ••••word');
    await assertA11y(fixture);
    comp.save();
    const put = http.expectOne(`${url}/uid/A1`);
    expect(put.request.body.secrets).toEqual({});
    expect(put.request.body.settings).toEqual({ host: 'smtp.example.com', port: '587', from: 'shop@example.com' });
    put.flush(account({ name: 'Renamed' }));
    fixture.detectChanges();
    expect(el().textContent).toContain('Renamed');
    expect(comp.form()).toBeNull();
  });

  it('shows examples in the empty boxes and lets another port be typed', async () => {
    setup(screen({ accounts: [] }));
    comp.openAdd();
    fixture.detectChanges();
    expect((el().querySelector('#acc-host') as HTMLInputElement).placeholder).toBe('smtp.example.com');
    const port = el().querySelector('#acc-port') as HTMLSelectElement;
    port.value = '465';
    port.dispatchEvent(new Event('change'));
    expect(comp.form()!.values['port']).toBe('465');
    comp.chooseOption('port', 'other');
    fixture.detectChanges();
    const other = el().querySelector('#acc-port-other') as HTMLInputElement;
    other.value = '1027';
    other.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(comp.form()!.values['port']).toBe('1027');
    expect(el().querySelector('#acc-port-other')).not.toBeNull();
    await assertA11y(fixture);
  });

  it('choosing Gmail fills in the server and port and explains the app password', async () => {
    setup(screen({ accounts: [] }));
    comp.openAdd();
    comp.setValue('from', 'shop@example.com');
    comp.choosePreset('gmail');
    fixture.detectChanges();
    expect((el().querySelector('#acc-host') as HTMLInputElement).value).toBe('smtp.gmail.com');
    expect((el().querySelector('#acc-from') as HTMLInputElement).value).toBe('shop@example.com');
    expect(comp.form()!.values['port']).toBe('587');
    expect(el().querySelector('#preset-note')?.textContent).toContain('app password');
    await assertA11y(fixture);
  });

  it('asks for what is missing before sending anything', () => {
    setup(screen({ accounts: [] }));
    comp.openAdd();
    comp.save();
    expect(comp.formError()).toBe('Enter the account name.');
    comp.patch({ name: 'Mail' });
    comp.save();
    expect(comp.formError()).toBe('Enter the mail server.');
    http.expectNone(url);
  });

  it('shows why a test failed', () => {
    setup(screen());
    comp.openTest(account());
    comp.testTo.set('me@example.com');
    comp.sendTest();
    http.expectOne(`${url}/uid/A1/test`).flush(
      { accepted: false, error: 'The mail server refused the user name or password.', account: account() });
    fixture.detectChanges();
    expect(el().querySelector('[role="alert"]')!.textContent).toContain('refused the user name');
  });

  it('someone who manages one company can only add an account for that company', () => {
    setup(screen({ canManageTenant: false, accounts: [account({ editable: false })] }));
    expect((el().querySelector('fieldset') as HTMLFieldSetElement).disabled).toBe(true);
    expect(el().textContent).not.toContain('Send test');
    comp.openAdd();
    fixture.detectChanges();
    expect(comp.form()!.companyOnly).toBe(true);
    expect((el().querySelector('#acc-company') as HTMLInputElement).disabled).toBe(true);
  });

  it('the platform screen has no channel choice and archiving removes the row', async () => {
    setup(screen({ channels: [] }), true);
    expect(el().textContent).toContain('Platform sending accounts');
    expect(el().textContent).not.toContain('Used by');
    await comp.setStatus(account(), 'ARCHIVED');
    http.expectOne(`${url}/uid/A1/status`).flush(account({ status: 'ARCHIVED' }));
    fixture.detectChanges();
    expect(el().textContent).toContain('No accounts added yet');
  });
});
