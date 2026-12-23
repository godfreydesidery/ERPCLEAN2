/**
 * BranchStockComponent (G-51 / PSL-03) — stock by branch under a sales line's product picker.
 *
 *  1. Nothing is fetched or shown without STOCK.VIEW, or before a product is chosen.
 *  2. Shows each branch the server returned (the server applies the branch read guard).
 *  3. A failed lookup is a quiet line, not an error modal; axe finds no violations.
 */
import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { BranchStockComponent } from './branch-stock.component';
import { BranchStockDto } from './branch-stock.model';
import { StockService } from './stock.service';

const DTO: BranchStockDto = {
  productUid: 'P1', productCode: 'KON500', productName: 'Konyagi 500ml', unitName: 'PCS',
  stockable: true,
  rows: [
    { branchUid: 'B1', branchCode: 'HO', branchName: 'Head Office', onHand: 0, reserved: 0,
      available: 0, inTransit: 0, current: true },
    { branchUid: 'B2', branchCode: 'AR', branchName: 'Arusha', onHand: 42, reserved: 2,
      available: 40, inTransit: 6, current: false },
  ],
};

@Component({
  imports: [BranchStockComponent],
  template: `<app-branch-stock [productUid]="uid()" />`,
})
class HostComponent {
  readonly uid = signal<string | null>(null);
}

function makeBed(o: { canView?: boolean; lookup?: ReturnType<typeof vi.fn> } = {}) {
  const lookup = o.lookup ?? vi.fn(() => of(DTO));
  TestBed.configureTestingModule({
    imports: [HostComponent],
    providers: [
      { provide: StockService, useValue: { branchAvailability: lookup } },
      { provide: SessionStore, useValue: { hasPermission: vi.fn(() => o.canView ?? true) } },
    ],
  });
  const fixture = TestBed.createComponent(HostComponent);
  fixture.detectChanges();
  return { fixture, lookup };
}

describe('BranchStockComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('fetches nothing until a product is chosen, then lists each branch', () => {
    const { fixture, lookup } = makeBed();
    expect(lookup).not.toHaveBeenCalled();

    fixture.componentInstance.uid.set('P1');
    fixture.detectChanges();
    expect(lookup).toHaveBeenCalledWith('P1');
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Head Office (this branch)');
    expect(text).toContain('Arusha');
    expect(text).toContain('40');
    expect(text).toContain('+6 on the way');
  });

  it('shows and fetches nothing without STOCK.VIEW', () => {
    const { fixture, lookup } = makeBed({ canView: false });
    fixture.componentInstance.uid.set('P1');
    fixture.detectChanges();
    expect(lookup).not.toHaveBeenCalled();
    expect((fixture.nativeElement as HTMLElement).textContent?.trim()).toBe('');
  });

  it('a failed lookup is a quiet line', () => {
    const { fixture } = makeBed({ lookup: vi.fn(() => throwError(() => new Error('x'))) });
    fixture.componentInstance.uid.set('P1');
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('not available right now');
  });

  it('has no axe violations', async () => {
    const { fixture } = makeBed();
    fixture.componentInstance.uid.set('P1');
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
