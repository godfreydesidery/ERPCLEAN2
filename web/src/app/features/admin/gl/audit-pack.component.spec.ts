import { describe, it, expect, afterEach, vi } from 'vitest';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { AuditPackComponent } from './audit-pack.component';
import { GlService } from './gl.service';
import { assertA11y } from '../../../../testing/a11y.helper';

function makeBed(exportAuditPack: ReturnType<typeof vi.fn>, perms: string[]) {
  TestBed.configureTestingModule({
    imports: [AuditPackComponent],
    providers: [
      { provide: GlService, useValue: { exportAuditPack } },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1', id: '1', name: 'Acme' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10', name: 'Main Co' }])) } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn((c: string) => perms.includes(c)),
          isAuthenticated: signal(true),
          user: signal(null),
          permissions: signal([]),
          activeBranchUid: signal(null),
        },
      },
    ],
  });
}

describe('AuditPackComponent', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    TestBed.resetTestingModule();
  });

  it('downloads the workbook for the chosen company and period', () => {
    const exp = vi.fn(() => of(new Blob(['x'])));
    const create = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:mock');
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    makeBed(exp, ['GL.VIEW', 'REPORT.EXPORT']);
    const fixture = TestBed.createComponent(AuditPackComponent);
    fixture.detectChanges();
    const c = fixture.componentInstance;
    c.fromDate.set('2026-11-01');
    c.toDate.set('2026-11-30');
    c.download();
    expect(exp).toHaveBeenCalledWith('10', '2026-11-01', '2026-11-30');
    expect(create).toHaveBeenCalledWith(expect.any(Blob));
    expect(click).toHaveBeenCalled();
    expect(c.downloading()).toBe(false);
    expect(c.error()).toBeNull();
  });

  it('refuses an end date before the start date without calling the server', () => {
    const exp = vi.fn(() => of(new Blob()));
    makeBed(exp, ['GL.VIEW', 'REPORT.EXPORT']);
    const fixture = TestBed.createComponent(AuditPackComponent);
    fixture.detectChanges();
    fixture.componentInstance.fromDate.set('2026-11-30');
    fixture.componentInstance.toDate.set('2026-11-01');
    fixture.componentInstance.download();
    expect(exp).not.toHaveBeenCalled();
    expect(fixture.componentInstance.error()).toContain('on or after');
  });

  it('shows a friendly message when the export fails', () => {
    makeBed(vi.fn(() => throwError(() => new HttpErrorResponse({ status: 500 }))),
      ['GL.VIEW', 'REPORT.EXPORT']);
    const fixture = TestBed.createComponent(AuditPackComponent);
    fixture.detectChanges();
    fixture.componentInstance.download();
    expect(fixture.componentInstance.error()).toBe('The export could not be produced. Please try again.');
  });

  it('says which sections this user will not get', () => {
    makeBed(vi.fn(), ['GL.VIEW', 'REPORT.EXPORT', 'AR.VIEW']);
    const fixture = TestBed.createComponent(AuditPackComponent);
    fixture.detectChanges();
    const c = fixture.componentInstance;
    const byTitle = (t: string) => c.sections.find((s) => s.title === t)!;
    expect(c.included(byTitle('AR control reconciliation'))).toBe(true);
    expect(c.included(byTitle('AP control reconciliation'))).toBe(false);
    expect(c.included(byTitle('Payroll to GL reconciliation'))).toBe(false);
  });

  it('needs REPORT.EXPORT as well as GL.VIEW', () => {
    makeBed(vi.fn(), ['GL.VIEW']);
    const fixture = TestBed.createComponent(AuditPackComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain("don't have permission");
  });

  it('has no axe violations', async () => {
    makeBed(vi.fn(), ['GL.VIEW', 'REPORT.EXPORT']);
    const fixture = TestBed.createComponent(AuditPackComponent);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
