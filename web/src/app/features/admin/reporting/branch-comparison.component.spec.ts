/**
 * BranchComparisonComponent (G-60) — key behaviour.
 *
 *  1. Run sends the company and period; every branch, the company-level column and the total render.
 *  2. A margin with no revenue shows a dash — never 0.00 %.
 *  3. The screen needs REPORT.PL.VIEW (the endpoint's gate); export also REPORT.EXPORT.
 *  4. The server's refusal sentence is shown.
 */
import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { throwError } from 'rxjs';
import { BranchComparisonComponent } from './branch-comparison.component';
import { makePlanningBed } from './planning.fixtures.spec-helper';

function create() {
  const fixture = TestBed.createComponent(BranchComparisonComponent);
  fixture.detectChanges();
  return fixture;
}

describe('BranchComparisonComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('sends the company and period, and renders each column with the total', () => {
    const bed = makePlanningBed(BranchComparisonComponent);
    const fixture = create();
    fixture.componentInstance.fromDate.set('2026-11-01');
    fixture.componentInstance.toDate.set('2026-11-30');
    fixture.componentInstance.run();
    fixture.detectChanges();

    expect(bed.comparisonSpy).toHaveBeenCalledWith('10', '2026-11-01', '2026-11-30');
    const el = fixture.nativeElement as HTMLElement;
    const heads = Array.from(el.querySelectorAll('thead th')).map((th) => th.textContent?.trim());
    expect(heads).toEqual(['TZS', 'Arusha', 'Company-level (no branch)', 'Total']);
    expect(el.textContent).toContain('1,000.00');
    expect(el.textContent).toContain('60.00 %');
    expect(el.textContent).toContain('Nothing is shared out between branches.');
  });

  it('shows a dash for a margin that cannot be worked out', () => {
    makePlanningBed(BranchComparisonComponent);
    const fixture = create();
    fixture.componentInstance.run();
    fixture.detectChanges();
    const marginRow = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr'))
      .find((tr) => tr.querySelector('th')?.textContent?.includes('Gross margin'))!;
    const cells = Array.from(marginRow.querySelectorAll('td')).map((td) => td.textContent?.trim());
    expect(cells).toEqual(['60.00 %', '—', '60.00 %']);
  });

  it('needs REPORT.PL.VIEW', () => {
    const bed = makePlanningBed(BranchComparisonComponent, { hasPermission: (c) => c !== 'REPORT.PL.VIEW' });
    const fixture = create();
    fixture.componentInstance.run();
    expect(bed.comparisonSpy).not.toHaveBeenCalled();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('permission to view the Income Statement');
  });

  it('exports only with REPORT.EXPORT', () => {
    const bed = makePlanningBed(BranchComparisonComponent, { hasPermission: (c) => c !== 'REPORT.EXPORT' });
    const fixture = create();
    fixture.componentInstance.run();
    fixture.detectChanges();
    fixture.componentInstance.export('PDF');
    expect(bed.exportComparisonSpy).not.toHaveBeenCalled();
    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('Excel');
  });

  it('shows the server’s refusal sentence', () => {
    const refusal = 'Choose a period of two years or less for the branch comparison.';
    makePlanningBed(BranchComparisonComponent, {
      comparisonSpy: vi.fn(() =>
        throwError(() => new HttpErrorResponse({ status: 400, error: { errors: [refusal] } }))),
    });
    const fixture = create();
    fixture.componentInstance.run();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain(refusal);
  });
});
