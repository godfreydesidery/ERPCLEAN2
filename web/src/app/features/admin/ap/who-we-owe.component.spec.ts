import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { WhoWeOweComponent } from './who-we-owe.component';

function bed(perms: string[]) {
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: SessionStore, useValue: { hasPermission: (c: string) => perms.includes(c) } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: OrganisationService, useValue: { current: () => of({ uid: 'ORG1' }) } },
      { provide: CompanyService, useValue: { list: () => of([{ id: '7', uid: 'CO7', name: 'Shop' }]) } },
    ],
  });
  return TestBed.inject(HttpTestingController);
}

describe('WhoWeOweComponent (ADR-0093)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('lists the oldest debt first, leaves out suppliers in credit, and links to Pay', async () => {
    const http = bed(['AP.VIEW', 'AP.PAYMENT.RUN']);
    const fixture = TestBed.createComponent(WhoWeOweComponent);
    const row = (id: string, name: string, total: number, oldestBillDate: string | null) => ({
      supplierId: id, supplierUid: 'U' + id, supplierCode: 'S' + id, supplierName: name, total, currency: 'TZS', oldestBillDate,
    });
    http.expectOne((r) => r.url.includes('/ageing/by-supplier'))
      .flush([row('1', 'Alpha', 100, '2026-12-20'), row('2', 'Beta', 50, '2026-10-01'), row('3', 'Gamma', -9, null)]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const rows = [...el.querySelectorAll('tbody tr')].map((r) => r.textContent ?? '');
    expect(rows.length).toBe(2);
    expect(rows[0]).toContain('Beta');
    expect(el.querySelector('tfoot')?.textContent).toContain('150.00');
    expect(el.querySelector('tbody a')?.getAttribute('href')).toContain('supplierUid=U2');
    await assertA11y(fixture);
  });
});
