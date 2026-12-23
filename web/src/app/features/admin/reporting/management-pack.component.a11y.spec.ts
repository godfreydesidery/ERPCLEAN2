/**
 * Accessibility gate — ManagementPackComponent: month picker, branch picker, download buttons and
 * the section list with one section left out.
 */
import { TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { ManagementPackComponent } from './management-pack.component';
import { makePlanningBed } from './planning.fixtures.spec-helper';

describe('ManagementPackComponent — a11y', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('has no axe violations', async () => {
    makePlanningBed(ManagementPackComponent, { hasPermission: (c) => c !== 'AP.VIEW' });
    const fixture = TestBed.createComponent(ManagementPackComponent);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
