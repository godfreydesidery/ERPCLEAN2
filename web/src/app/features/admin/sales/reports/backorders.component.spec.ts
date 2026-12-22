/**
 * BackordersComponent (PSL-09) — behaviour.
 *
 *  1. Never calls the API without SALES.ORDER.VIEW; runs on open otherwise.
 *  2. Outstanding lines reach the DOM with a can-ship / short / drop-ship hint.
 *  3. Export needs REPORT.EXPORT and passes the filters.
 */
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { BackordersComponent } from './backorders.component';
import { backorderDto, fulfilmentServiceMock, providersFor } from './fulfilment-report.testing';

function create(permissions: string[], dto = backorderDto()) {
  const service = fulfilmentServiceMock({ backorders: vi.fn(() => of(dto)) });
  TestBed.configureTestingModule({
    imports: [BackordersComponent],
    providers: providersFor(service, permissions),
  });
  const fixture = TestBed.createComponent(BackordersComponent);
  fixture.detectChanges();
  return { fixture, service, comp: fixture.componentInstance };
}

describe('BackordersComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('does not run without the sales-order view code', () => {
    const { service, fixture } = create(['SALES.DELIVERY.VIEW']);
    expect(service.backorders).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain("You don't have permission");
  });

  it('runs on open and renders the outstanding lines with a stock hint', () => {
    const { fixture, service, comp } = create(['SALES.ORDER.VIEW']);
    expect(service.backorders).toHaveBeenCalledWith({ branchUid: null, customerUid: null });
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    const rows = Array.from(el.querySelectorAll('tbody tr')) as HTMLElement[];
    expect(rows).toHaveLength(2);
    expect(rows[0].textContent).toContain('SO-0001');
    expect(rows[0].textContent).toContain('Short');
    expect(rows[1].textContent).toContain('Drop-ship');
    expect(comp.shippableCount()).toBe(0);
    expect(el.textContent).not.toContain('Export Excel');
  });

  it('flags a line the branch can ship in full', () => {
    const dto = backorderDto();
    dto.rows[0] = { ...dto.rows[0], onHandQty: 9 };
    const { fixture, comp } = create(['SALES.ORDER.VIEW'], dto);
    fixture.detectChanges();
    expect(comp.shippableCount()).toBe(1);
    expect(fixture.nativeElement.querySelector('tbody tr')?.textContent).toContain('Can ship');
  });

  it('exports with the current filters when REPORT.EXPORT is held', () => {
    const { fixture, service, comp } = create(['SALES.ORDER.VIEW', 'REPORT.EXPORT']);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Export Excel');
    comp.customerUid.set('CUS-1');
    comp.export('PDF');
    expect(service.exportBackorders).toHaveBeenCalledWith(
      { branchUid: null, customerUid: 'CUS-1' },
      'PDF',
    );
  });
});
