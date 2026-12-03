import { describe, it, expect, beforeEach, afterEach } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Component } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ShellComponent } from './shell.component';
import { SessionStore } from '../../core/auth/session.store';
import { AuthUser } from '../../core/auth/auth.model';

/**
 * Collapsible sidebar groups (owner, 2026-12-02: "like the pharmacy app"): an accordion that opens
 * the group holding the current page, keeps collapsed links in the DOM, and shows a one-item group
 * as a plain link.
 */

@Component({ template: '' })
class BlankPage {}

const USER: AuthUser = {
  uid: '01HZZZZZZZZZZZZZZZZZZZZZZZ',
  username: 'clerk',
  displayName: 'Clerk',
  isRoot: false,
  activeCompanyUid: '01HAAAAAAAAAAAAAAAAAAAAAAA',
  activeBranchUid: '01HBBBBBBBBBBBBBBBBBBBBBBB',
  hasBranch: true,
};

const PERMISSIONS = ['PURCHASE.ORDER.VIEW', 'PURCHASE.GOODS_RECEIPT.VIEW', 'GL.VIEW', 'STOCK.VIEW'];

function shell() {
  const session = TestBed.inject(SessionStore);
  session.setSession('access-token', 'refresh-token', USER);
  session.setPermissions([...PERMISSIONS]);
  const fixture = TestBed.createComponent(ShellComponent);
  fixture.detectChanges();
  return fixture;
}

function toggle(fixture: ReturnType<typeof shell>, label: string): HTMLButtonElement {
  const buttons: HTMLButtonElement[] = Array.from(
    fixture.nativeElement.querySelectorAll('button.nav-group-toggle'),
  );
  const found = buttons.find((b) => b.textContent?.includes(label));
  if (!found) throw new Error(`no group toggle "${label}"`);
  return found;
}

describe('ShellComponent — collapsible nav groups', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ShellComponent],
      providers: [
        provideRouter([{ path: '**', component: BlankPage }]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    TestBed.inject(SessionStore).clear();
  });

  afterEach(() => TestBed.inject(SessionStore).clear());

  it('opens the group holding the current page after navigation', async () => {
    const fixture = shell();
    await TestBed.inject(Router).navigateByUrl('/admin/purchase-orders');
    fixture.detectChanges();

    expect(fixture.componentInstance.activeGroup()).toBe('Purchasing');
    expect(toggle(fixture, 'Purchasing').getAttribute('aria-expanded')).toBe('true');
    expect(toggle(fixture, 'Accounting').getAttribute('aria-expanded')).toBe('false');
  });

  it('is an accordion: opening one group closes the other', async () => {
    const fixture = shell();
    await TestBed.inject(Router).navigateByUrl('/admin/purchase-orders');
    fixture.detectChanges();

    toggle(fixture, 'Accounting').click();
    fixture.detectChanges();

    expect(toggle(fixture, 'Accounting').getAttribute('aria-expanded')).toBe('true');
    expect(toggle(fixture, 'Purchasing').getAttribute('aria-expanded')).toBe('false');
  });

  it('closes the open group when its header is clicked again', async () => {
    const fixture = shell();
    await TestBed.inject(Router).navigateByUrl('/admin/purchase-orders');
    fixture.detectChanges();

    toggle(fixture, 'Purchasing').click();
    fixture.detectChanges();

    expect(toggle(fixture, 'Purchasing').getAttribute('aria-expanded')).toBe('false');
  });

  it('keeps collapsed links in the page but inert, so search and tests still find them', () => {
    const fixture = shell();
    const sub: HTMLElement = fixture.nativeElement.querySelector('#nav-group-accounting');
    expect(sub.classList.contains('open')).toBe(false);
    expect(sub.hasAttribute('inert')).toBe(true);
    expect(sub.querySelector('a[href="/admin/gl/trial-balance"]')).not.toBeNull();
  });

  it('an open group is not inert and carries the open (animated) state', async () => {
    const fixture = shell();
    await TestBed.inject(Router).navigateByUrl('/admin/gl/trial-balance');
    fixture.detectChanges();
    const sub: HTMLElement = fixture.nativeElement.querySelector('#nav-group-accounting');
    expect(sub.classList.contains('open')).toBe(true);
    expect(sub.hasAttribute('inert')).toBe(false);
  });

  it('wires each toggle to the list it controls', () => {
    const fixture = shell();
    const button = toggle(fixture, 'Accounting');
    expect(button.getAttribute('aria-controls')).toBe('nav-group-accounting');
  });
});
