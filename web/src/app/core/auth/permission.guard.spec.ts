import { TestBed } from '@angular/core/testing';
import { Router, UrlTree } from '@angular/router';
import { vi } from 'vitest';
import {
  NO_ACCESS_MESSAGE,
  NOT_IN_PLAN_ROUTE,
  requireAllPermissions,
  requireAnyPermission,
  requirePermission,
} from './permission.guard';
import { SessionStore } from './session.store';
import { LockedModuleDto } from '../../features/admin/platform/subscription.model';
import { ToastService } from '../feedback/toast.service';

describe('permission guards', () => {
  const granted = new Set<string>();
  let locked: LockedModuleDto[] = [];
  const createUrlTree = vi.fn(
    (commands: unknown[]) => ({ commands }) as unknown as UrlTree,
  );
  let info: ReturnType<typeof vi.spyOn>;

  const runReq = (code: string) =>
    TestBed.runInInjectionContext(() =>
      requirePermission(code)(null as never, null as never),
    );
  const runAny = (...codes: string[]) =>
    TestBed.runInInjectionContext(() =>
      requireAnyPermission(...codes)(null as never, null as never),
    );

  beforeEach(() => {
    granted.clear();
    locked = [];
    createUrlTree.mockClear();
    TestBed.configureTestingModule({
      providers: [
        { provide: Router, useValue: { createUrlTree } },
        {
          provide: SessionStore,
          useValue: {
            hasPermission: (c: string) => granted.has(c),
            subscription: () => ({ lockedModules: locked }),
          },
        },
      ],
    });
    info = vi.spyOn(TestBed.inject(ToastService), 'info');
  });

  it('allows the route and shows no toast when the permission is held', () => {
    granted.add('STOCK.LOCATION.VIEW');
    expect(runReq('STOCK.LOCATION.VIEW')).toBe(true);
    expect(createUrlTree).not.toHaveBeenCalled();
    expect(info).not.toHaveBeenCalled();
  });

  it('redirects home AND shows an explanatory toast when the permission is missing', () => {
    const result = runReq('STOCK.LOCATION.VIEW');
    expect(result).not.toBe(true);
    expect(createUrlTree).toHaveBeenCalledWith(['/admin/home']);
    expect(info).toHaveBeenCalledWith(NO_ACCESS_MESSAGE);
  });

  it('requireAnyPermission passes (no toast) when ANY code is held', () => {
    granted.add('AGENT.MANAGE');
    expect(runAny('AGENT.VIEW', 'AGENT.MANAGE')).toBe(true);
    expect(info).not.toHaveBeenCalled();
  });

  it('requireAnyPermission redirects + toasts when NONE is held', () => {
    expect(runAny('AGENT.VIEW', 'AGENT.MANAGE')).not.toBe(true);
    expect(createUrlTree).toHaveBeenCalledWith(['/admin/home']);
    expect(info).toHaveBeenCalledWith(NO_ACCESS_MESSAGE);
  });

  describe('modules outside the plan', () => {
    const restaurant: LockedModuleDto = {
      code: 'RESTAURANT',
      name: 'Restaurant',
      availableOn: 'Restaurant add-on',
      prefixes: ['RESTAURANT.', 'KITCHEN.'],
      codes: ['TABLE_ORDER'],
      exceptions: ['RESTAURANT.SETTINGS.VIEW'],
    };
    beforeEach(() => (locked = [restaurant]));

    it('sends the user to Not in your plan (no toast) when the missing code is in a locked module', () => {
      expect(runReq('RESTAURANT.ORDER.VIEW')).not.toBe(true);
      expect(createUrlTree).toHaveBeenCalledWith([NOT_IN_PLAN_ROUTE], { queryParams: { module: 'RESTAURANT' } });
      expect(info).not.toHaveBeenCalled();
    });

    it('matches an exact code as well as a prefix', () => {
      runReq('TABLE_ORDER');
      expect(createUrlTree).toHaveBeenCalledWith([NOT_IN_PLAN_ROUTE], { queryParams: { module: 'RESTAURANT' } });
    });

    it('an exception is NOT blamed on the plan: generic toast as before', () => {
      runReq('RESTAURANT.SETTINGS.VIEW');
      expect(createUrlTree).toHaveBeenCalledWith(['/admin/home']);
      expect(info).toHaveBeenCalledWith(NO_ACCESS_MESSAGE);
    });

    it('a code outside every locked module keeps the old behaviour', () => {
      runReq('STOCK.VIEW');
      expect(createUrlTree).toHaveBeenCalledWith(['/admin/home']);
      expect(info).toHaveBeenCalledWith(NO_ACCESS_MESSAGE);
    });

    it('a held permission still passes', () => {
      granted.add('RESTAURANT.ORDER.VIEW');
      expect(runReq('RESTAURANT.ORDER.VIEW')).toBe(true);
    });

    it('requireAnyPermission blames the plan only when every code is locked', () => {
      runAny('RESTAURANT.ORDER.VIEW', 'KITCHEN.VIEW');
      expect(createUrlTree).toHaveBeenLastCalledWith([NOT_IN_PLAN_ROUTE], { queryParams: { module: 'RESTAURANT' } });
      runAny('RESTAURANT.ORDER.VIEW', 'STOCK.VIEW');
      expect(createUrlTree).toHaveBeenLastCalledWith(['/admin/home']);
    });

    it('requireAllPermissions blames the plan for a missing locked code', () => {
      granted.add('STOCK.VIEW');
      const r = TestBed.runInInjectionContext(() =>
        requireAllPermissions('STOCK.VIEW', 'RESTAURANT.ORDER.VIEW')(null as never, null as never),
      );
      expect(r).not.toBe(true);
      expect(createUrlTree).toHaveBeenCalledWith([NOT_IN_PLAN_ROUTE], { queryParams: { module: 'RESTAURANT' } });
    });
  });
});
