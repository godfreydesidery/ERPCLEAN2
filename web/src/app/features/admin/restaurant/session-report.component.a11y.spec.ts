/** Accessibility gate: the session search with results, and a populated session report. */
import { TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionReportComponent } from './session-report.component';
import { SessionReportsComponent } from './session-reports.component';
import { sessionReportBed, stubSessionReportService } from './session-report.testing';

const VIEW = ['POS.SESSION.VIEW', 'REPORT.EXPORT'];

describe('Session Report screens: a11y', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('has no axe violations on the search with results', async () => {
    sessionReportBed(VIEW, stubSessionReportService());
    const fixture = TestBed.createComponent(SessionReportsComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);

  it('has no axe violations on a populated report', async () => {
    sessionReportBed(VIEW, stubSessionReportService());
    const fixture = TestBed.createComponent(SessionReportComponent);
    fixture.componentRef.setInput('uid', 'S1');
    await new Promise((r) => setTimeout(r));
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
