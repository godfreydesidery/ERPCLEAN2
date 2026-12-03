/**
 * DepreciationPostComponent — the post step asks "are you sure?" first.
 *  1. postRun() posts after the user confirms.
 *  2. postRun() does NOT call the service when the user answers no.
 *  3. postRun() does not even ask while the form is incomplete.
 */
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { SessionStore } from '../../../core/auth/session.store';
import { CompanyService } from '../company/company.service';
import { GlService } from '../gl/gl.service';
import { OrganisationService } from '../organisation/organisation.service';
import { DepreciationPostComponent } from './depreciation-post.component';
import { FixedAssetsService } from './fixed-assets.service';

function makeBed() {
  const postRun = vi.fn(() => of({ uid: 'RUN-1', runNumber: 'DEP-0001' }));
  TestBed.configureTestingModule({
    imports: [DepreciationPostComponent],
    providers: [
      provideRouter([]),
      { provide: FixedAssetsService, useValue: { postRun, previewRun: vi.fn(() => of(null)) } },
      { provide: GlService, useValue: { listPeriods: vi.fn(() => of([])) } },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1', id: '1', name: 'Org' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([])) } },
      {
        provide: SessionStore,
        useValue: { hasPermission: () => true, permissions: signal(['FA.DEPRECIATE']) },
      },
    ],
  });
  const comp = TestBed.createComponent(DepreciationPostComponent).componentInstance;
  comp.selectedCompanyId.set('10');
  comp.fFiscalPeriodUid.set('PER-1');
  comp.fPostingDate.set('2026-12-31');
  return { comp, postRun };
}

describe('DepreciationPostComponent — post confirmation', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('posts the run after the user confirms', async () => {
    const { comp, postRun } = makeBed();
    const confirmSpy = vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(true);

    await comp.postRun();

    expect(confirmSpy).toHaveBeenCalledOnce();
    expect(postRun).toHaveBeenCalledWith({ companyId: '10', fiscalPeriodUid: 'PER-1', postingDate: '2026-12-31' });
  });

  it('does NOT post the run when the user answers no', async () => {
    const { comp, postRun } = makeBed();
    vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(false);

    await comp.postRun();

    expect(postRun).not.toHaveBeenCalled();
    expect(comp.posting()).toBe(false);
    expect(comp.postedRun()).toBeNull();
  });

  it('does not ask while the form is incomplete', async () => {
    const { comp, postRun } = makeBed();
    comp.fPostingDate.set('');
    const confirmSpy = vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(true);

    await comp.postRun();

    expect(confirmSpy).not.toHaveBeenCalled();
    expect(postRun).not.toHaveBeenCalled();
    expect(comp.postError()).toBe('Posting date is required.');
  });
});
