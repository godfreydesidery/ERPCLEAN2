import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { GlConfigComponent } from './gl-config.component';
import { GlService } from './gl.service';

describe('GlConfigComponent', () => {
  const setConfig = vi.fn(() => of({}));

  function open() {
    TestBed.configureTestingModule({
      imports: [GlConfigComponent],
      providers: [
        { provide: OrganisationService, useValue: { current: () => of({ uid: 'ORG1' }) } },
        { provide: CompanyService, useValue: { list: () => of([{ id: '10', uid: 'CO1', name: 'Main Co' }]) } },
        { provide: SessionStore, useValue: { hasPermission: () => true, permissions: signal([]) } },
        {
          provide: GlService,
          useValue: {
            listConfigs: () => of([{
              id: '1', uid: 'CFG1', companyId: '10', configKey: 'UNREALIZED_FX_LOSS',
              accountId: '7', accountCode: '7010', accountName: 'Currency loss',
            }]),
            listUnsetConfigKeys: () => of(['VOUCHERS_PAYABLE', 'CASH']),
            setConfig,
            listAllActiveAccounts: () => of([
              { id: '7', uid: 'ACC7', accountCode: '7010', name: 'Currency loss', accountType: 'EXPENSE', active: true },
            ]),
          },
        },
      ],
    });
    const fixture = TestBed.createComponent(GlConfigComponent);
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement };
  }

  it('adds an account for a use that has none yet (#563)', () => {
    const { fixture, el } = open();
    [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Add Posting Account'))!.click();
    fixture.detectChanges();
    const comp = fixture.componentInstance;
    const uses = [...el.querySelectorAll('#setKeyPicker option')].map((o) => o.textContent?.trim());
    expect(uses).toEqual(['— select a use —', 'Cash', 'Vouchers payable']);

    comp.saveConfig();
    expect(comp.setError()).toContain('used for');
    comp.setConfigKey.set('VOUCHERS_PAYABLE');
    comp.saveConfig();
    expect(comp.setError()).toBe('Choose an account.');
    expect(setConfig).not.toHaveBeenCalled();
    comp.setAccountUid.set('ACC7');
    comp.saveConfig();
    expect(setConfig).toHaveBeenCalledWith({ companyUid: 'CO1', configKey: 'VOUCHERS_PAYABLE', accountUid: 'ACC7' });
    expect(comp.showSetForm()).toBe(false);
  });

  it('names the use in words and opens Edit with the account already in use', () => {
    const { fixture, el } = open();
    expect(el.textContent).toContain('Unrealized FX loss');
    expect(el.textContent).not.toContain('UNREALIZED_FX_LOSS');

    el.querySelector<HTMLButtonElement>('button[aria-label^="Edit posting account"]')!.click();
    expect(fixture.componentInstance.setAccountUid()).toBe('ACC7');
  });
});
