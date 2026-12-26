/**
 * Accessibility gate — SalesSettingsComponent, with every optional box on screen.
 */
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { assertA11y } from '../../../../../testing/a11y.helper';
import { AlertService } from '../../../../core/feedback/alert.service';
import { SessionStore } from '../../../../core/auth/session.store';
import { CompanyService } from '../../company/company.service';
import { OrganisationService } from '../../organisation/organisation.service';
import { SalesSettingsComponent } from './sales-settings.component';

describe('SalesSettingsComponent — a11y', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('has no axe violations with the return days and a refused save on screen', async () => {
    TestBed.configureTestingModule({
      imports: [SalesSettingsComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: OrganisationService, useValue: { current: () => of({ uid: 'ORG1', id: '1', name: 'Acme' }) } },
        { provide: CompanyService, useValue: { list: () => of([{ uid: 'CO1', id: '10', name: 'Main Co' }]) } },
        { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
        {
          provide: SessionStore,
          useValue: {
            hasPermission: vi.fn(() => true),
            isAuthenticated: signal(true),
            user: signal(null),
            permissions: signal([]),
            activeBranchUid: signal(null),
          },
        },
      ],
    });
    const fixture = TestBed.createComponent(SalesSettingsComponent);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/v1/sales-settings/by-company/CO1').flush({
      id: '1', uid: 'S1', companyId: '10',
      soApprovalEnabled: false, soApprovalThresholdAmount: 0, currency: 'TZS',
      allowNegativeStock: false, belowCostAction: 'OFF',
      discountApprovalAction: 'APPROVE', maxDiscountPercent: 5,
      posSessionLimitMode: 'HOURS', posSessionMaxOpenHours: 48,
      posSessionMaxOpenHoursEffective: 48, posSessionServerDefaultHours: 36,
      posReturnDays: 7,
    });
    fixture.detectChanges();
    fixture.componentInstance.fReturnDays.set('900');
    fixture.componentInstance.save();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]')).not.toBeNull();
    await assertA11y(fixture);
  }, 15_000);
});
