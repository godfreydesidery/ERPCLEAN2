/**
 * Accessibility gate — GrniReportComponent: the filter bar before a run, and the populated report.
 */
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { assertA11y } from '../../../../../testing/a11y.helper';
import { GrniReportComponent } from './grni-report.component';
import { grniDto, providersFor, reportServiceMock } from './purchase-report.testing';

function makeBed() {
  TestBed.configureTestingModule({
    imports: [GrniReportComponent],
    providers: providersFor(
      reportServiceMock({ grni: vi.fn(() => of(grniDto())) }),
      ['PURCHASE.GOODS_RECEIPT.VIEW', 'AP.VIEW', 'REPORT.EXPORT'],
    ),
  });
}

describe('GrniReportComponent — a11y', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('has no axe violations before a run', async () => {
    makeBed();
    const fixture = TestBed.createComponent(GrniReportComponent);
    fixture.componentInstance.report.set(null);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);

  it('has no axe violations with a populated report', async () => {
    makeBed();
    const fixture = TestBed.createComponent(GrniReportComponent);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
