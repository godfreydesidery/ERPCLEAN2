/**
 * PostingExceptionsComponent spec (ACC-02).
 *
 *  1. Lists the open exceptions for the active company with the default month filter.
 *  2. Apply sends the source/date/resolved filters and reloads the tie-out for the same dates.
 *  3. Re-post is offered only to GL.POST holders, sends the optional date, then refreshes.
 *  4. A refused re-post shows the server's user-safe message and keeps the panel open.
 *  5. No axe violations with rows, tie-out and the re-post panel open.
 *  6. Retry of a FAILED background event (INT-G01): confirm first, GL.POST only, toasts the outcome.
 */
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { ToastService } from '../../../core/feedback/toast.service';
import { assertA11y } from '../../../../testing/a11y.helper';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { GlService } from './gl.service';
import type { GlPostingExceptionDto } from './models/gl.model';
import { PostingExceptionsComponent } from './posting-exceptions.component';

const ROW: GlPostingExceptionDto = {
  uid: 'EX1', kind: 'SALE', sourceType: 'SALES', sourceRef: '01HZZZZZZZZZZZZZZZZZZZZZZZ',
  documentNumber: null, postingDate: '2026-01-05', amount: 118, reason: 'The fiscal period January 2026 is closed.',
  failedAt: '2026-01-05T10:00:00Z', status: 'OPEN', resolvedAt: null, resolvedBy: null, outcome: null,
  journalEntryUid: null, batchNumber: null,
};

const EVENT = {
  uid: '01HEVENTUIDXXXXXXXXXXXXXXX', eventType: 'SALE.POSTED', aggregateType: 'SALES_INVOICE',
  aggregateUid: '01HAGGXXXXXXXXXXXXXXXXXXXX', status: 'FAILED' as const, attemptCount: 5,
  occurredAt: '2026-01-05T10:00:00Z',
};

const TIE_OUT = {
  from: '2026-01-01', to: '2026-01-31', salesNet: 1000, salesVat: 180, glRevenue: 900, glVat: 162,
  revenueDifference: 100, vatDifference: 18,
};

const CATCH_ROW = {
  mirror: 'SALE', documentNumber: 'INV-0042', sourceRef: '01HSALEXXXXXXXXXXXXXXXXXXX',
  journalEntryUid: '01HJEXXXXXXXXXXXXXXXXXXXXX', cashRows: 1, outcome: 'WILL_WRITE' as const,
};
const CATCH_UP_DRY = { dryRun: true, found: 1, written: 0, failed: 0, truncated: false, rows: [CATCH_ROW] };
const CATCH_UP_RUN = {
  dryRun: false, found: 1, written: 1, failed: 0, truncated: false,
  rows: [{ ...CATCH_ROW, outcome: 'WRITTEN' as const }],
};

function makeBed(opts: {
  canPost?: boolean;
  repost?: () => unknown;
  replay?: () => unknown;
  summary?: { failed: number; retrying: number };
  rows?: unknown[];
  preview?: () => unknown;
  runCatchUp?: () => unknown;
} = {}) {
  const { canPost = true } = opts;
  const listSpy = vi.fn(() => of({ rows: opts.rows ?? [ROW], meta: { page: 0, size: 20, totalElements: 1, totalPages: 1, hasNext: false } }));
  const tieSpy = vi.fn(() => of(TIE_OUT));
  const summarySpy = vi.fn(() => of(opts.summary ?? { failed: 0, retrying: 0 }));
  const eventsSpy = vi.fn(() => of({ rows: [EVENT], meta: { page: 0, size: 20, totalElements: 1, totalPages: 1, hasNext: false } }));
  const repostSpy = vi.fn(opts.repost ?? (() => of({
    exceptionUid: 'EX1', outcome: 'REPOSTED', journalEntryUid: 'JE1', batchNumber: 'JB-0009', postingDate: '2026-01-05',
  })));
  const replaySpy = vi.fn(opts.replay ?? (() => of({ ...EVENT, status: 'PENDING', attemptCount: 0 })));
  const previewSpy = vi.fn(opts.preview ?? (() => of(CATCH_UP_DRY)));
  const runCatchUpSpy = vi.fn(opts.runCatchUp ?? (() => of(CATCH_UP_RUN)));
  TestBed.configureTestingModule({
    imports: [PostingExceptionsComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      {
        provide: GlService,
        useValue: {
          listPostingExceptions: listSpy, getSalesTieOut: tieSpy, repostPostingException: repostSpy,
          getFailedEventsSummary: summarySpy, listFailedEvents: eventsSpy, replayFailedEvent: replaySpy,
          previewCashBookCatchUp: previewSpy, runCashBookCatchUp: runCatchUpSpy,
        },
      },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1', id: '1', name: 'Acme' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10', name: 'Main Co' }])) } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn((code: string) => code === 'GL.VIEW' || (code === 'GL.POST' && canPost)),
          isAuthenticated: signal(true), user: signal(null), permissions: signal([]), activeBranchUid: signal(null),
        },
      },
    ],
  });
  return { listSpy, tieSpy, repostSpy, summarySpy, eventsSpy, replaySpy, previewSpy, runCatchUpSpy };
}

describe('PostingExceptionsComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('shows "Not needed" for an exception closed because its sale was voided', () => {
    makeBed({ rows: [{ ...ROW, status: 'RESOLVED', outcome: 'NOT_NEEDED', resolvedAt: '2026-01-06T10:00:00Z', resolvedBy: 'root' }] });
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Not needed');
    expect(text).not.toContain('Re-posted');
  });

  it('lists open exceptions and the tie-out for the active company', () => {
    const { listSpy, tieSpy } = makeBed();
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    expect(listSpy).toHaveBeenCalledWith('10', expect.objectContaining({ includeResolved: false }), 0, 20);
    expect(tieSpy).toHaveBeenCalled();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('is closed');
    expect(text).toContain('118.00');
    expect(fixture.componentInstance.tieOutBalanced()).toBe(false);
  });

  it('applies the filters to the list and the tie-out', () => {
    const { listSpy, tieSpy } = makeBed();
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    const c = fixture.componentInstance;
    c.sourceType.set('COGS');
    c.from.set('2026-02-01');
    c.to.set('2026-02-28');
    c.includeResolved.set(true);
    c.refresh();
    expect(listSpy).toHaveBeenLastCalledWith('10',
      { sourceType: 'COGS', from: '2026-02-01', to: '2026-02-28', includeResolved: true }, 0, 20);
    expect(tieSpy).toHaveBeenLastCalledWith('10', '2026-02-01', '2026-02-28');
  });

  it('re-posts with the chosen date and refreshes', () => {
    const { repostSpy, listSpy } = makeBed();
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    const c = fixture.componentInstance;
    c.openRepost(ROW);
    c.repostDate.set('2026-02-03');
    c.confirmRepost();
    expect(repostSpy).toHaveBeenCalledWith('10', 'EX1', '2026-02-03');
    expect(c.repostTarget()).toBeNull();
    expect(c.notice()).toContain('JB-0009');
    expect(listSpy).toHaveBeenCalledTimes(2);
  });

  it('hides the re-post action without GL.POST', () => {
    makeBed({ canPost: false });
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    const buttons = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button'))
      .filter((b) => (b.textContent ?? '').includes('Re-post'));
    expect(buttons.length).toBe(0);
  });

  it('shows the refusal and keeps the panel open', () => {
    makeBed({
      repost: () => throwError(() => new HttpErrorResponse({
        status: 409, error: { errors: ['The posting still fails: the period is closed.'] },
      })),
    });
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    const c = fixture.componentInstance;
    c.openRepost(ROW);
    c.confirmRepost();
    expect(c.repostError()).toContain('still fails');
    expect(c.repostTarget()).not.toBeNull();
  });

  it('has no axe violations with the re-post panel open', async () => {
    makeBed();
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    fixture.componentInstance.openRepost(ROW);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);

  it('reports that every background update was delivered when none failed (INT-G01)', () => {
    const { summarySpy, eventsSpy } = makeBed();
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    expect(summarySpy).toHaveBeenCalledWith('10');
    expect(eventsSpy).not.toHaveBeenCalled();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('have been delivered');
  });

  it('shows the failed count and lists the events read-only on request (INT-G01)', () => {
    const { eventsSpy } = makeBed({ summary: { failed: 3, retrying: 1 } });
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    const c = fixture.componentInstance;
    expect(c.eventTotal()).toBe(4);
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('3 failed');
    expect(el.textContent).toContain('1 retrying');
    c.loadEvents(0);
    fixture.detectChanges();
    expect(eventsSpy).toHaveBeenCalledWith('10', true, 0, 20);
    expect(el.textContent).toContain('Sale posted');
    expect(el.textContent).toContain('01HEVENTUIDXXXXXXXXXXXXXXX');
  });

  function openEventList(opts: Parameters<typeof makeBed>[0] = {}) {
    const spies = makeBed({ summary: { failed: 1, retrying: 0 }, ...opts });
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    fixture.componentInstance.loadEvents(0);
    fixture.detectChanges();
    const retryButton = () =>
      Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button'))
        .find((b) => (b.textContent ?? '').trim() === 'Retry') as HTMLButtonElement | undefined;
    return { ...spies, fixture, retryButton };
  }

  it('retries a failed event after confirming, toasts and refreshes (INT-G01)', async () => {
    const { fixture, retryButton, replaySpy, summarySpy, eventsSpy } = openEventList();
    const confirmSpy = vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(true);
    const toastSpy = vi.spyOn(TestBed.inject(ToastService), 'success');
    expect(retryButton()?.disabled).toBe(false);

    await fixture.componentInstance.retryEvent(EVENT);

    expect(confirmSpy).toHaveBeenCalledWith(expect.objectContaining({ confirmLabel: 'Retry' }));
    expect(replaySpy).toHaveBeenCalledWith('10', EVENT.uid);
    expect(toastSpy).toHaveBeenCalledWith(expect.stringContaining('queued again'));
    expect(summarySpy).toHaveBeenCalledTimes(2);
    expect(eventsSpy).toHaveBeenCalledTimes(2);
    expect(fixture.componentInstance.retryingUid()).toBeNull();
  });

  it('does nothing when the retry is not confirmed', async () => {
    const { fixture, replaySpy } = openEventList();
    vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(false);

    await fixture.componentInstance.retryEvent(EVENT);

    expect(replaySpy).not.toHaveBeenCalled();
  });

  it('toasts the server refusal when the event can no longer be retried', async () => {
    const { fixture } = openEventList({
      replay: () => throwError(() => new HttpErrorResponse({
        status: 409, error: { errors: ['Only a failed update can be retried. This one is already queued.'] },
      })),
    });
    vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(true);
    const errorSpy = vi.spyOn(TestBed.inject(ToastService), 'error');

    await fixture.componentInstance.retryEvent(EVENT);

    expect(errorSpy).toHaveBeenCalledWith('Only a failed update can be retried. This one is already queued.');
    expect(fixture.componentInstance.retryingUid()).toBeNull();
  });

  it('disables Retry without GL.POST and never calls the server', async () => {
    const { fixture, retryButton, replaySpy } = openEventList({ canPost: false });
    expect(retryButton()?.disabled).toBe(true);

    await fixture.componentInstance.retryEvent(EVENT);

    expect(replaySpy).not.toHaveBeenCalled();
  });

  it('offers Retry only on failed events, not ones still retrying', () => {
    makeBed({ summary: { failed: 0, retrying: 1 } });
    TestBed.overrideProvider(GlService, {
      useValue: {
        listPostingExceptions: vi.fn(() => of({ rows: [], meta: { page: 0, size: 20, totalElements: 0, totalPages: 0, hasNext: false } })),
        getSalesTieOut: vi.fn(() => of(TIE_OUT)),
        getFailedEventsSummary: vi.fn(() => of({ failed: 0, retrying: 1 })),
        listFailedEvents: vi.fn(() => of({
          rows: [{ ...EVENT, status: 'PENDING' as const, attemptCount: 2 }],
          meta: { page: 0, size: 20, totalElements: 1, totalPages: 1, hasNext: false },
        })),
        replayFailedEvent: vi.fn(),
      },
    });
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    fixture.componentInstance.loadEvents(0);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Retrying');
    expect(Array.from(el.querySelectorAll('button')).some((b) => (b.textContent ?? '').trim() === 'Retry')).toBe(false);
  });

  it('has no axe violations with the background-updates list open', async () => {
    makeBed({ summary: { failed: 1, retrying: 0 } });
    const fixture = TestBed.createComponent(PostingExceptionsComponent);
    fixture.detectChanges();
    fixture.componentInstance.loadEvents(0);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);

  describe('cash book catch-up (G-14)', () => {
    function open(opts: Parameters<typeof makeBed>[0] = {}) {
      const spies = makeBed(opts);
      const fixture = TestBed.createComponent(PostingExceptionsComponent);
      fixture.detectChanges();
      return { ...spies, fixture, el: fixture.nativeElement as HTMLElement };
    }

    it('dry run lists the missing documents without writing anything', () => {
      const { fixture, previewSpy, runCatchUpSpy, el } = open();
      fixture.componentInstance.checkCashBook();
      fixture.detectChanges();

      expect(previewSpy).toHaveBeenCalledWith('10');
      expect(runCatchUpSpy).not.toHaveBeenCalled();
      expect(el.textContent).toContain('INV-0042');
      expect(el.textContent).toContain('Will be written');
      expect(el.textContent).toContain('Write 1 to the cash book');
    });

    it('runs after confirming and toasts the count', async () => {
      const { fixture, runCatchUpSpy } = open();
      fixture.componentInstance.checkCashBook();
      const confirmSpy = vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(true);
      const toastSpy = vi.spyOn(TestBed.inject(ToastService), 'success');

      await fixture.componentInstance.runCashBookCatchUp();

      expect(confirmSpy).toHaveBeenCalledWith(expect.objectContaining({ confirmLabel: 'Write rows' }));
      expect(runCatchUpSpy).toHaveBeenCalledWith('10');
      expect(toastSpy).toHaveBeenCalledWith(expect.stringContaining('1 document added'));
      expect(fixture.componentInstance.catchUp()?.dryRun).toBe(false);
    });

    it('does not run when the confirmation is declined', async () => {
      const { fixture, runCatchUpSpy } = open();
      fixture.componentInstance.checkCashBook();
      vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(false);

      await fixture.componentInstance.runCashBookCatchUp();

      expect(runCatchUpSpy).not.toHaveBeenCalled();
    });

    it('says so when nothing is missing', () => {
      const { fixture, el } = open({
        preview: () => of({ dryRun: true, found: 0, written: 0, failed: 0, truncated: false, rows: [] }),
      });
      fixture.componentInstance.checkCashBook();
      fixture.detectChanges();
      expect(el.textContent).toContain('Nothing to catch up');
    });

    it('is hidden without GL.POST and never calls the server', () => {
      const { fixture, previewSpy, el } = open({ canPost: false });
      fixture.componentInstance.checkCashBook();
      fixture.detectChanges();
      expect(previewSpy).not.toHaveBeenCalled();
      expect(el.textContent).not.toContain('Cash book catch-up');
    });

    it('shows the server refusal', () => {
      const { fixture } = open({
        preview: () => throwError(() => new HttpErrorResponse({
          status: 409, error: { errors: ['The cash book could not be read right now.'] },
        })),
      });
      fixture.componentInstance.checkCashBook();
      expect(fixture.componentInstance.catchUpError()).toBe('The cash book could not be read right now.');
    });
  });
});
