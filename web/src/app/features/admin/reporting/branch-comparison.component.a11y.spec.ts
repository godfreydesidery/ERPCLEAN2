/**
 * Accessibility gate — BranchComparisonComponent: filters, both bar lists, the side-by-side table
 * and the notes, with a company-level column whose margin is a dash.
 */
import { TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { BranchComparisonComponent } from './branch-comparison.component';
import { makePlanningBed } from './planning.fixtures.spec-helper';

describe('BranchComparisonComponent — a11y', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('has no axe violations with a populated comparison', async () => {
    makePlanningBed(BranchComparisonComponent);
    const fixture = TestBed.createComponent(BranchComparisonComponent);
    fixture.detectChanges();
    fixture.componentInstance.run();
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
