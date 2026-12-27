import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { AlertService } from '../../../core/feedback/alert.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { DutyConflictsReportComponent } from './duty-conflicts-report.component';

const ROWS = [
  { userUid: 'U1', username: 'asha', displayName: 'Asha', conflictCode: 'BILL_PAY', title: 'Can enter a supplier bill and pay it', permissionA: 'AP.BILL.ENTER', permissionB: 'AP.PAYMENT.RUN', viaRoles: ['Accountant'] },
  { userUid: 'U2', username: 'juma', displayName: null, conflictCode: 'COUNT_POST', title: 'Can count stock and post the count', permissionA: 'STOCK.COUNT.CREATE', permissionB: 'STOCK.COUNT.POST', viaRoles: ['Storekeeper', 'Branch manager'] },
];

function setup() {
  const alerts = { success: vi.fn(), error: vi.fn() };
  TestBed.configureTestingModule({
    imports: [DutyConflictsReportComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(),
      { provide: OrganisationService, useValue: { current: () => of({ uid: 'O1' }) } },
      { provide: CompanyService, useValue: { list: () => of([{ uid: 'CO1', id: '10', name: 'Shop' }]) } },
      { provide: AlertService, useValue: alerts },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(DutyConflictsReportComponent);
  const load = http.expectOne((r) => r.url.endsWith('/reports/access/duty-conflicts'));
  return { http, fixture, load, alerts, cmp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
}

describe('DutyConflictsReportComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('lists people in plain words, without permission codes, and searches them', async () => {
    const { fixture, load, cmp, el } = setup();
    expect(load.request.params.get('companyId')).toBe('10');
    load.flush(ROWS);
    fixture.detectChanges();
    expect(el.textContent).toContain('2 people, 2 conflicts');
    expect(el.textContent).toContain('Can enter a supplier bill and pay it');
    expect(el.textContent).not.toContain('AP.PAYMENT.RUN');
    await assertA11y(fixture);

    cmp.search.set('storekeeper');
    expect(cmp.visible().map((r) => r.userUid)).toEqual(['U2']);
  }, 15_000);

  it('downloads the CSV, and says so when it fails', async () => {
    const { http, load, cmp, alerts } = setup();
    load.flush(ROWS);
    cmp.exportCsv();
    const req = http.expectOne((r) => r.url.endsWith('/duty-conflicts/export'));
    expect(req.request.params.get('companyId')).toBe('10');
    expect(req.request.responseType).toBe('blob');
    req.error(new ProgressEvent('error'));
    await vi.waitFor(() => expect(alerts.error).toHaveBeenCalled());
    expect(cmp.exporting()).toBe(false);
  });

  it('shows a calm message without access', () => {
    const { fixture, load, el } = setup();
    load.flush(null, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();
    expect(el.textContent).toContain("You don't have permission to view this report.");
  });
});
