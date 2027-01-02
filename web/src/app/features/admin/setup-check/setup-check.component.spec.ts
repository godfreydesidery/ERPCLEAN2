import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { ADMIN_ROUTES } from '../admin.routes';
import { SetupCheckComponent } from './setup-check.component';
import { SetupCheckItem } from './setup-check.service';
import { SETUP_CHECK_TEXTS } from './setup-check.texts';

describe('SetupCheckComponent (ADR-0094)', () => {
  let http: HttpTestingController;
  afterEach(() => { http.verify(); TestBed.resetTestingModule(); });

  function open(items: SetupCheckItem[]) {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: SessionStore, useValue: { user: () => ({ activeCompanyUid: 'CO8' }) } },
        { provide: OrganisationService, useValue: { current: () => of({ uid: 'O' }) } },
        { provide: CompanyService, useValue: { list: () => of([{ id: '7', uid: 'CO7', name: 'A' }, { id: '8', uid: 'CO8', name: 'B' }]) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SetupCheckComponent);
    const req = http.expectOne((r) => r.url.endsWith('/setup-check'));
    expect(req.request.params.get('companyId')).toBe('8'); // the company the person is working in
    req.flush(items);
    fixture.detectChanges();
    return fixture;
  }

  it('says what, why and where, and does not count a note as open', async () => {
    const fixture = open([
      { code: 'PLAN_LIMIT', count: 1, examples: ['9 of 10 products'], note: true },
      { code: 'NO_SELLING_PRICE', count: 7, examples: ['Soap', 'Rice'], note: false },
      { code: 'FROM_A_NEWER_SERVER', count: 1, examples: ['x'], note: false },
    ]);
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('1 thing to look at');
    expect(el.textContent).toContain('Soap, Rice and 5 more');
    expect([...el.querySelectorAll('li a')].map((a) => a.getAttribute('href')))
      .toEqual(['/admin/products', '/admin/my-subscription']);
    await assertA11y(fixture);
  });

  it('a company that is set up sees that nothing is left', () => {
    expect((open([]).nativeElement as HTMLElement).textContent).toContain('Nothing to put right');
  });

  it('links only to screens that exist', () => {
    open([]);
    const paths = JSON.stringify(ADMIN_ROUTES);
    for (const t of Object.values(SETUP_CHECK_TEXTS)) {
      expect(paths).toContain(`"path":"${t.route.replace('/admin/', '')}"`);
    }
  });
});
