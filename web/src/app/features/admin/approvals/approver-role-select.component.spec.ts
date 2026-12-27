import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { Observable, of, throwError } from 'rxjs';
import { ApprovalsService } from './approvals.service';
import { ApproverRoleSelectComponent } from './approver-role-select.component';
import { ApproverRoleDto } from './models/approvals.model';

describe('ApproverRoleSelectComponent', () => {
  function open(roles: Observable<ApproverRoleDto[]>, value = '') {
    TestBed.configureTestingModule({
      imports: [ApproverRoleSelectComponent],
      providers: [{ provide: ApprovalsService, useValue: { listApproverRoles: () => roles } }],
    });
    const fixture = TestBed.createComponent(ApproverRoleSelectComponent);
    fixture.componentRef.setInput('step', '1');
    fixture.componentRef.setInput('value', value);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    return { fixture, el, select: el.querySelector('select')! };
  }
  const names = (s: HTMLSelectElement) => [...s.options].map((o) => o.textContent?.trim());
  const roles: ApproverRoleDto[] = [
    { code: 'FM', name: 'Finance Manager', active: true },
    { code: 'OLD', name: 'Old Role', active: false },
  ];

  it('offers active roles by name and gives back the code', () => {
    const { fixture, select } = open(of(roles));
    expect(names(select)).toEqual(['Choose a role', 'Finance Manager']);
    const picked = vi.fn();
    fixture.componentInstance.valueChange.subscribe(picked);
    select.value = 'FM';
    select.dispatchEvent(new Event('change'));
    expect(picked).toHaveBeenCalledWith('FM');
  });

  it('keeps the role already chosen, even when it is archived or gone', () => {
    const { select } = open(of(roles), 'OLD');
    expect(names(select)).toContain('Old Role');
    expect(select.value).toBe('OLD');
    TestBed.resetTestingModule();
    expect(open(of(roles), 'GONE').select.value).toBe('GONE');
  });

  it('says so when the list is not open to the user, and keeps the choice', () => {
    const { el, select } = open(throwError(() => new HttpErrorResponse({ status: 403 })), 'FM');
    expect(el.textContent).toContain("You don't have access to the role list");
    expect(select.value).toBe('FM');
  });
});
