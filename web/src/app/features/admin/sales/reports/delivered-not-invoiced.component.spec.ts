/**
 * DeliveredNotInvoicedComponent (S-02) — behaviour.
 *
 *  1. Never calls the API without SALES.DELIVERY.VIEW; runs on open otherwise.
 *  2. Blank filters are sent as null (every outstanding delivery).
 *  3. Uninvoiced lines reach the DOM; export buttons need REPORT.EXPORT.
 */
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { DeliveredNotInvoicedComponent } from './delivered-not-invoiced.component';
import {
  deliveredNotInvoicedDto,
  fulfilmentServiceMock,
  providersFor,
} from './fulfilment-report.testing';

function create(permissions: string[], dto = deliveredNotInvoicedDto()) {
  const service = fulfilmentServiceMock({ deliveredNotInvoiced: vi.fn(() => of(dto)) });
  TestBed.configureTestingModule({
    imports: [DeliveredNotInvoicedComponent],
    providers: providersFor(service, permissions),
  });
  const fixture = TestBed.createComponent(DeliveredNotInvoicedComponent);
  fixture.detectChanges();
  return { fixture, service, comp: fixture.componentInstance };
}

describe('DeliveredNotInvoicedComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('does not run without the delivery view code', () => {
    const { service, fixture } = create(['SALES.ORDER.VIEW']);
    expect(service.deliveredNotInvoiced).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain("You don't have permission");
  });

  it('runs on open and renders the uninvoiced lines', () => {
    const { fixture, service } = create(['SALES.DELIVERY.VIEW']);
    expect(service.deliveredNotInvoiced).toHaveBeenCalledWith({
      fromDate: null, toDate: null, branchUid: null, customerUid: null,
    });
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    const rows = Array.from(el.querySelectorAll('tbody tr')) as HTMLElement[];
    expect(rows).toHaveLength(1);
    expect(rows[0].textContent).toContain('DN-0001');
    expect(rows[0].textContent).toContain('Duka la Mama');
    expect(rows[0].textContent).toContain('4');
    expect(el.textContent).not.toContain('Export Excel');
  });

  it('shows the export buttons with REPORT.EXPORT and passes the filters', () => {
    const { fixture, service, comp } = create(['SALES.DELIVERY.VIEW', 'REPORT.EXPORT']);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Export Excel');
    comp.branchUid.set('BR-A');
    comp.fromDate.set('2026-12-01');
    comp.export('XLSX');
    expect(service.exportDeliveredNotInvoiced).toHaveBeenCalledWith(
      { fromDate: '2026-12-01', toDate: null, branchUid: 'BR-A', customerUid: null },
      'XLSX',
    );
  });

  it('says so when every delivery is invoiced', () => {
    const { fixture } = create(['SALES.DELIVERY.VIEW'], deliveredNotInvoicedDto({ rows: [], deliveries: 0 }));
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Every delivery has been invoiced');
  });
});
