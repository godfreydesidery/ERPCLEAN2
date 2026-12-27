import { describe, it, expect, afterEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';

import { ArReconciliationComponent } from './ar-reconciliation.component';
import { ArService } from './ar.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { SessionStore } from '../../../core/auth/session.store';

const RECON = {
  companyId: '10',
  subLedgerTotal: 7000,
  glControlBalance: 7000,
  difference: 0,
  currency: 'TZS',
};

function makeBed(getReconciliation: ReturnType<typeof vi.fn>, canView = true) {
  TestBed.configureTestingModule({
    imports: [ArReconciliationComponent],
    providers: [
      { provide: ArService, useValue: { getReconciliation } },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1', id: '1', name: 'Acme' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10', name: 'Main Co' }])) } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn(() => canView),
          isAuthenticated: signal(true),
          user: signal(null),
          permissions: signal([]),
          activeBranchUid: signal(null),
        },
      },
    ],
  });
}

describe('ArReconciliationComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('loads the reconciliation for the first company and reads "Reconciled" when it ties', () => {
    const get = vi.fn(() => of(RECON));
    makeBed(get);
    const fixture = TestBed.createComponent(ArReconciliationComponent);
    fixture.detectChanges();
    expect(get).toHaveBeenCalledWith('10', fixture.componentInstance.asAt());
    expect(fixture.componentInstance.reconciled()).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Reconciled');
  });

  it('reads "Out by" with the absolute difference when the two disagree', () => {
    makeBed(vi.fn(() => of({ ...RECON, glControlBalance: 7150, difference: -150 })));
    const fixture = TestBed.createComponent(ArReconciliationComponent);
    fixture.detectChanges();
    expect(fixture.componentInstance.reconciled()).toBe(false);
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Out by TZS 150.00');
    expect(text).toContain('GL control account is higher');
  });

  it('re-reads the reconciliation as at the chosen date', () => {
    const get = vi.fn(() => of({ ...RECON, asAt: '2026-11-30' }));
    makeBed(get);
    const fixture = TestBed.createComponent(ArReconciliationComponent);
    fixture.detectChanges();
    fixture.componentInstance.onAsAtChange('2026-11-30');
    fixture.detectChanges();
    expect(get).toHaveBeenLastCalledWith('10', '2026-11-30');
    expect(fixture.nativeElement.textContent).toContain('30-Nov-2026');
    const input = fixture.nativeElement.querySelector('#arReconAsAt') as HTMLInputElement;
    expect(input).not.toBeNull();
    expect(fixture.nativeElement.querySelector('label[for="arReconAsAt"]')).not.toBeNull();
  });

  it('shows a permission message on 403 instead of an error', () => {
    makeBed(vi.fn(() => throwError(() => new HttpErrorResponse({ status: 403 }))));
    const fixture = TestBed.createComponent(ArReconciliationComponent);
    fixture.detectChanges();
    expect(fixture.componentInstance.state()).toBe('forbidden');
  });

  it('does not call the API without AR.VIEW', () => {
    const get = vi.fn(() => of(RECON));
    makeBed(get, false);
    const fixture = TestBed.createComponent(ArReconciliationComponent);
    fixture.detectChanges();
    expect(get).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain("don't have permission");
  });
});
