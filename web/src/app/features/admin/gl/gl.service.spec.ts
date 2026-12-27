import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AccountDto } from './models/gl.model';
import { AccountPage, GlService } from './gl.service';

const account = (id: string, accountCode: string, name: string): AccountDto => ({
  id, uid: `ACC${id}`, companyId: '10', accountCode, name, accountType: 'ASSET',
  normalBalance: 'DEBIT', active: true, status: 'ACTIVE',
} as AccountDto);

describe('GlService.listAccounts', () => {
  let http: HttpTestingController;
  let service: GlService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    service = TestBed.inject(GlService);
  });
  afterEach(() => http.verify());

  it('searches the code and name over every page, because the server list has no search', () => {
    let result: AccountPage | undefined;
    service.listAccounts('10', 'bank').subscribe((p) => (result = p));

    http.expectOne((r) => r.params.get('page') === '0' && !r.params.has('q')).flush({
      data: [account('1', '1000', 'Cash')],
      errors: [],
      meta: { page: 0, size: 500, totalElements: 2, totalPages: 2, hasNext: true },
    });
    http.expectOne((r) => r.params.get('page') === '1').flush({
      data: [account('2', '1010', 'Main Bank')],
      errors: [],
      meta: { page: 1, size: 500, totalElements: 2, totalPages: 2, hasNext: false },
    });

    expect(result?.rows.map((a) => a.accountCode)).toEqual(['1010']);
    expect(result?.meta.totalElements).toBe(1);
    expect(result?.meta.hasNext).toBe(false);
  });
});
