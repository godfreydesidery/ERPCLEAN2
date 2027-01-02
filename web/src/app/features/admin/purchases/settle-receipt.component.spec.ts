import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { GoodsReceiptDto } from '../models/purchases.model';
import { SettleReceiptComponent } from './settle-receipt.component';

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

describe('SettleReceiptComponent (ADR-0093)', () => {
  let http: HttpTestingController;
  afterEach(() => { http.verify(); TestBed.resetTestingModule(); });

  function open(billed: string[] = [], perms = ['AP.BILL.ENTER', 'AP.BILL.MATCH', 'AP.PAYMENT.RUN']) {
    http = bed(perms);
    const fixture = TestBed.createComponent(SettleReceiptComponent);
    fixture.componentRef.setInput('receipt', { uid: 'GR1' } as GoodsReceiptDto);
    fixture.detectChanges();
    http.match((r) => r.url.endsWith('/for-receipt')).forEach((r) => r.flush(billed));
    fixture.detectChanges();
    return fixture;
  }
  const bill = (extra = {}) => ({
    uid: 'B1', supplierInvoiceNo: 'INV-1', currency: 'TZS', grossAmount: 1000, status: 'MATCHED', directReceiptRatification: 'NOT_APPLICABLE', ...extra,
  });
  const text = (f: ReturnType<typeof open>) => (f.nativeElement as HTMLElement).textContent ?? '';

  it('Paid now enters the bill, then opens the ordinary payment screen on it', async () => {
    const fixture = open();
    await assertA11y(fixture);
    const go = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture.componentInstance.record(true);
    const req = http.expectOne((r) => r.url.endsWith('/from-receipt'));
    expect(req.request.body.goodsReceiptUid).toBe('GR1');
    req.flush(bill());
    expect(go).toHaveBeenCalledWith(['/admin/ap/payments/record'], { queryParams: { billUid: 'B1', tender: 'CASH' } });
  });

  it('a delivery a manager has not approved is owed, but is not taken to payment', () => {
    const fixture = open();
    const go = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture.componentInstance.record(true);
    http.expectOne((r) => r.url.endsWith('/from-receipt')).flush(bill({ directReceiptRatification: 'AWAITING_RATIFICATION' }));
    fixture.detectChanges();
    expect(go).not.toHaveBeenCalled();
    expect(text(fixture)).toContain('once a manager has approved');
  });

  it('does not ask again when the goods are billed, nor ask a person who may not enter bills', () => {
    expect(text(open(['INV-9']))).toContain('Supplier bill: INV-9');
    TestBed.resetTestingModule();
    expect(text(open([], ['PURCHASE.GOODS_RECEIPT.VIEW'])).trim()).toBe('');
  });
});
