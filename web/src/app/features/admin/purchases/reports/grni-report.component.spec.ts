/**
 * GrniReportComponent (B-15) — behaviour.
 *
 *  1. Never calls the API without BOTH the receipt and payables view codes; runs on open otherwise.
 *  2. Blank dates are sent as null (every outstanding receipt).
 *  3. Unbilled lines reach the DOM; values are hidden when the server withholds them.
 */
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { grniDto, providersFor, reportServiceMock } from './purchase-report.testing';
import { GrniReportComponent } from './grni-report.component';

const CODES = ['PURCHASE.GOODS_RECEIPT.VIEW', 'AP.VIEW'];

function create(permissions: string[], dto = grniDto()) {
  const service = reportServiceMock({ grni: vi.fn(() => of(dto)) });
  TestBed.configureTestingModule({
    imports: [GrniReportComponent],
    providers: providersFor(service, permissions),
  });
  const fixture = TestBed.createComponent(GrniReportComponent);
  fixture.detectChanges();
  return { fixture, service, comp: fixture.componentInstance };
}

describe('GrniReportComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('does not run without both view codes', () => {
    const { service, fixture } = create(['PURCHASE.GOODS_RECEIPT.VIEW']);
    expect(service.grni).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain("You don't have permission");
  });

  it('runs on open and renders the unbilled lines with their value', () => {
    const { fixture, service } = create(CODES);
    expect(service.grni).toHaveBeenCalledWith({
      fromDate: null, toDate: null, branchUid: null, supplierUid: null,
    });
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    const rows = Array.from(el.querySelectorAll('tbody tr')) as HTMLElement[];
    expect(rows).toHaveLength(1);
    expect(rows[0].textContent).toContain('GRN-0001');
    expect(rows[0].textContent).toContain('400.00');
    expect(rows[0].textContent).toContain('Old');
    expect(el.querySelector('tfoot')?.textContent).toContain('400.00');
  });

  it('hides the value column when the server withholds values', () => {
    const hidden = grniDto({ valuesShown: false, unbilledValue: null });
    hidden.rows[0] = { ...hidden.rows[0], unitCost: null, unbilledValue: null };
    const { fixture } = create(CODES, hidden);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(el.textContent).not.toContain('Unbilled value');
    expect(el.textContent).toContain('Values are not shown');
  });
});
