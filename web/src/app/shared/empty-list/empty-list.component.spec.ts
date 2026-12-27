import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { EmptyListComponent } from './empty-list.component';

@Component({
  imports: [EmptyListComponent],
  template: `<app-empty-list icon="bi-people" [filtered]="filtered()" (cleared)="filtered.set(false)"
    >No customers yet.</app-empty-list
  >`,
})
class HostComponent {
  readonly filtered = signal(false);
}

describe('EmptyListComponent', () => {
  it('shows the list text when nothing is filtered', () => {
    const f = TestBed.createComponent(HostComponent);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain('No customers yet.');
    expect(el.querySelector('i.bi.bi-people')).not.toBeNull();
    expect(el.querySelector('button')).toBeNull();
  });

  it('says nothing matches, and Clear goes back, while a filter is on', () => {
    const f = TestBed.createComponent(HostComponent);
    f.componentInstance.filtered.set(true);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Nothing matches your search.');
    expect(el.textContent).not.toContain('No customers yet.');
    el.querySelector('button')!.click();
    f.detectChanges();
    expect(el.textContent).toContain('No customers yet.');
  });
});
