/**
 * ManagementPackComponent (G-60) — key behaviour.
 *
 *  1. Download sends company, year, month, format and the picked branch.
 *  2. The list shows which sections the user's role will get, and which are left out.
 *  3. The screen needs REPORT.PL.VIEW, REPORT.BS.VIEW and REPORT.EXPORT (the endpoint's gate).
 *  4. A future month cannot be chosen.
 */
import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { throwError } from 'rxjs';
import { ManagementPackComponent } from './management-pack.component';
import { makePlanningBed } from './planning.fixtures.spec-helper';

function create() {
  const fixture = TestBed.createComponent(ManagementPackComponent);
  fixture.detectChanges();
  return fixture;
}

describe('ManagementPackComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('sends the month, the format and the branch', () => {
    const bed = makePlanningBed(ManagementPackComponent);
    const fixture = create();
    fixture.componentInstance.month.set('2026-11');
    fixture.componentInstance.onBranchChange('BR-ARU');
    fixture.componentInstance.download('XLSX');
    expect(bed.exportPackSpy).toHaveBeenCalledWith('10', 2026, 11, 'XLSX', 'BR-ARU');
  });

  it('lists the sections the role will not get', () => {
    makePlanningBed(ManagementPackComponent, { hasPermission: (c) => c !== 'AR.VIEW' });
    const fixture = create();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Debtors and creditors ageing — left out');
    expect(text).not.toContain('Cash forecast — left out');
  });

  it('needs both statements and the export right', () => {
    const bed = makePlanningBed(ManagementPackComponent, { hasPermission: (c) => c !== 'REPORT.EXPORT' });
    const fixture = create();
    fixture.componentInstance.download('PDF');
    expect(bed.exportPackSpy).not.toHaveBeenCalled();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('to export');
  });

  it('refuses a month that has not started', () => {
    const bed = makePlanningBed(ManagementPackComponent);
    const fixture = create();
    fixture.componentInstance.month.set('2999-01');
    fixture.detectChanges();
    fixture.componentInstance.download('PDF');
    expect(bed.exportPackSpy).not.toHaveBeenCalled();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('already started');
  });

  it('shows a friendly sentence when the download fails', () => {
    makePlanningBed(ManagementPackComponent, {
      exportPackSpy: vi.fn(() => throwError(() => new HttpErrorResponse({ status: 500, error: new Blob() }))),
    });
    const fixture = create();
    fixture.componentInstance.month.set('2026-11');
    fixture.componentInstance.download('PDF');
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Could not make the management pack');
  });
});
