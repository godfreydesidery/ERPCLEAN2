import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Observable, of, throwError } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { todayLocal } from '../../../shared/date.util';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { ReferenceOptionsService } from '../reference-picker/reference-options.service';
import { HrPayrollService } from './hr-payroll.service';
import { LeaveRequestListComponent } from './leave-request-list.component';

function open(employees: Observable<unknown> = of({ rows: [] })) {
  const submitLeaveRequest = vi.fn(() => of({ employeeName: 'A B' }));
  TestBed.configureTestingModule({
    imports: [LeaveRequestListComponent],
    providers: [
      provideRouter([]),
      { provide: OrganisationService, useValue: { current: () => of({ uid: 'ORG1' }) } },
      { provide: CompanyService, useValue: { list: () => of([{ id: '10', uid: 'CO1', name: 'Main Co' }]) } },
      { provide: SessionStore, useValue: { hasPermission: () => true, permissions: signal([]) } },
      { provide: ReferenceOptionsService, useValue: { load: () => of([{ id: '5', uid: 'LT5', label: 'Annual leave', active: true }]) } },
      {
        provide: HrPayrollService,
        useValue: {
          submitLeaveRequest,
          listEmployees: () => employees,
          listLeaveRequests: () => of({
            rows: [], meta: { page: 0, size: 20, totalElements: 0, totalPages: 0, hasNext: false },
          }),
        },
      },
    ],
  });
  const fixture = TestBed.createComponent(LeaveRequestListComponent);
  fixture.detectChanges();
  fixture.componentInstance.toggleCreateForm();
  fixture.detectChanges();
  return { fixture, submitLeaveRequest, form: document.querySelector<HTMLFormElement>('#submitLeaveForm')! };
}

describe('LeaveRequestListComponent — new leave request', () => {
  it('starts with today and marks every missing field at once', async () => {
    const { fixture, submitLeaveRequest, form } = open();
    await fixture.whenStable();
    expect(fixture.componentInstance.fFromDate()).toBe(todayLocal());

    form.dispatchEvent(new Event('submit', { cancelable: true }));
    const messages = Array.from(form.querySelectorAll('.invalid-feedback')).map((m) => m.textContent);
    expect(messages).toEqual(['Employee is required.', 'Leave type is required.', 'Days is required.']);
    expect(submitLeaveRequest).not.toHaveBeenCalled();
  });

  it('sends the id of the chosen leave type', () => {
    const { fixture, submitLeaveRequest } = open();
    const c = fixture.componentInstance;
    c.fEmployeeUid.set('EMP1');
    c.fLeaveTypeId.set('5');
    c.fDays.set('2');
    c.submit();
    expect(submitLeaveRequest).toHaveBeenCalledWith('EMP1', expect.objectContaining({ leaveTypeId: '5', days: '2' }));
  });

  it('says the employee list is not open to this user instead of an empty picker', () => {
    const { form } = open(throwError(() => new HttpErrorResponse({ status: 403 })));
    expect(form.textContent).toContain("You don't have access to the employee list.");
  });

  it('says nothing under the picker when the list loads', () => {
    const { form } = open();
    expect(form.textContent).not.toContain('employee list');
  });
});
