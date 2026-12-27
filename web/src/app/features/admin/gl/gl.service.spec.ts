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

  it('asks the server to search, one page at a time', () => {
    let result: AccountPage | undefined;
    service.listAccounts('10', '  bank ', 1, 50).subscribe((p) => (result = p));

    http.expectOne((r) => r.params.get('q') === 'bank' && r.params.get('page') === '1').flush({
      data: [account('2', '1010', 'Main Bank')],
      errors: [],
      meta: { page: 1, size: 50, totalElements: 51, totalPages: 2, hasNext: false },
    });
    expect(result?.rows.map((a) => a.accountCode)).toEqual(['1010']);
    expect(result?.meta.totalElements).toBe(51);
  });

  it('sends no search when the box is empty', () => {
    service.listAccounts('10', ' ').subscribe();
    http.expectOne((r) => !r.params.has('q')).flush({ data: [], errors: [] });
  });
});
