import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { AuthService } from '../../core/auth/auth.service';
import { assertA11y } from '../../../testing/a11y.helper';
import { ManagerApprovalDialogComponent } from './manager-approval-dialog.component';

function make(inputs: Record<string, string> = {}): ComponentFixture<ManagerApprovalDialogComponent> {
  TestBed.configureTestingModule({
    providers: [{ provide: AuthService, useValue: { verifyAuthority: vi.fn(() => of({ authorised: true })) } }],
  });
  const fixture = TestBed.createComponent(ManagerApprovalDialogComponent);
  fixture.componentRef.setInput('permissionCode', 'X.Y');
  for (const [name, value] of Object.entries(inputs)) fixture.componentRef.setInput(name, value);
  fixture.detectChanges();
  return fixture;
}

const textOf = (f: ComponentFixture<unknown>): string =>
  ((f.nativeElement as HTMLElement).textContent ?? '').replace(/\s+/g, ' ');

describe('ManagerApprovalDialogComponent wording', () => {
  it('keeps the supervisor wording and ids when nothing is passed', () => {
    const fixture = make();
    const el = fixture.nativeElement as HTMLElement;
    expect(textOf(fixture)).toContain('Supervisor username');
    expect(textOf(fixture)).toContain('Supervisor password');
    expect(textOf(fixture)).toContain('The supervisor enters their own sign-in details here — you stay signed in.');
    expect(el.querySelector('button[type="submit"]')?.textContent?.trim()).toBe('Approve');
    expect(el.querySelector('#managerApprovalUsername')).not.toBeNull();
    expect(el.querySelector('#managerApprovalPassword')).not.toBeNull();

    fixture.componentInstance.submit();
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Enter the supervisor’s username and password.');
  });

  it('uses the caller’s wording for a second person', async () => {
    const fixture = make({
      usernameLabel: "Second person's username",
      passwordLabel: "Second person's password",
      signInNote: 'They enter their own sign-in details here. You stay signed in.',
      confirmLabel: 'Sign',
      missingMessage: "Enter the second person's username and password.",
    });
    const el = fixture.nativeElement as HTMLElement;
    fixture.componentInstance.submit();
    fixture.detectChanges();

    const text = textOf(fixture);
    expect(text).toContain("Second person's username");
    expect(text).toContain("Second person's password");
    expect(text).toContain('They enter their own sign-in details here. You stay signed in.');
    expect(text).toContain("Enter the second person's username and password.");
    expect(text).not.toContain('Supervisor username');
    expect(el.querySelector('button[type="submit"]')?.textContent?.trim()).toBe('Sign');
    await assertA11y(fixture);
  });
});
