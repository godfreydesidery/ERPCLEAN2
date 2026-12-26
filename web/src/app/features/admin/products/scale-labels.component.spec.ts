/** Scale labels (#494): reading a label like the server does, the checks, who may change them, and axe. */
import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import axe from 'axe-core';
import { of, throwError } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { ScaleLabel, ScaleLabelService } from './scale-label.service';
import { layoutProblem, readScaleLabel, usualLayout } from './scale-label.util';
import { ScaleLabelsComponent } from './scale-labels.component';

const saved: ScaleLabel = {
  id: '1', uid: 'R1', companyId: '10', code: 'EAN13-W', name: 'Meat scale', prefix: '21', valueKind: 'WEIGHT',
  itemCodeStart: 2, itemCodeLength: 5, valueStart: 7, valueLength: 5, valueDecimals: 3,
  itemMatch: 'PRODUCT_CODE', checkDigitMode: 'X', priority: 50,
};

function setup(opts: { manage?: boolean; rows?: ScaleLabel[]; listStatus?: number; confirm?: boolean; saveError?: unknown } = {}) {
  const result = opts.saveError ? () => throwError(() => opts.saveError) : () => of(saved);
  const service = {
    list: vi.fn(() => opts.listStatus
      ? throwError(() => new HttpErrorResponse({ status: opts.listStatus })) : of(opts.rows ?? [saved])),
    create: vi.fn((_r: unknown) => result()),
    update: vi.fn((_u: string, _r: unknown) => result()),
    archive: vi.fn((_u: string) => of(undefined)),
  };
  const confirm = vi.fn(async (_o: unknown) => opts.confirm ?? true);
  TestBed.configureTestingModule({
    imports: [ScaleLabelsComponent],
    providers: [
      { provide: ScaleLabelService, useValue: service },
      { provide: ConfirmService, useValue: { confirm } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: OrganisationService, useValue: { current: () => of({ uid: 'ORG' }) } },
      { provide: CompanyService, useValue: { list: () => of([{ id: '10', uid: 'CO', name: 'Main' }]) } },
      {
        provide: SessionStore,
        useValue: { hasPermission: (p: string) => p === 'PRODUCT.VIEW' || (p === 'PRODUCT.SYMBOLOGY.MANAGE' && (opts.manage ?? true)) },
      },
    ],
  });
  const fixture = TestBed.createComponent(ScaleLabelsComponent);
  fixture.detectChanges();
  return { fixture, c: fixture.componentInstance, el: fixture.nativeElement as HTMLElement, service, confirm };
}

describe('readScaleLabel (same answers as the server decode)', () => {
  const weight = usualLayout('WEIGHT');
  it('reads the item code and the weight', () => {
    expect(readScaleLabel(weight, '2101234015009')).toEqual({ ok: true, itemCode: '01234', value: '1.500' });
    expect(readScaleLabel(weight, '2101234000059')).toEqual({ ok: true, itemCode: '01234', value: '0.005' });
  });
  it('reads a price, with or without cents', () => {
    expect(readScaleLabel({ ...weight, prefix: '02', valueDecimals: 2 }, '0298765010009')).toMatchObject({ value: '10.00' });
    expect(readScaleLabel({ ...weight, valueDecimals: 0 }, '2101234015009')).toMatchObject({ value: '1500' });
  });
  it('says why a label cannot be read', () => {
    expect(readScaleLabel(weight, '9901234015009')).toMatchObject({ ok: false, reason: expect.stringContaining('start with 21') });
    expect(readScaleLabel(weight, '21012340')).toMatchObject({ ok: false, reason: expect.stringContaining('too short') });
    expect(readScaleLabel(weight, '2101234ABCDEX')).toMatchObject({ ok: false, reason: expect.stringContaining('not a number') });
  });
});

describe('layoutProblem', () => {
  const ok = usualLayout('WEIGHT');
  it('accepts the usual labels, and an item code that includes the first digits', () => {
    expect(layoutProblem(ok, 13, 'WEIGHT')).toBe('');
    expect(layoutProblem(usualLayout('PRICE'), 13, 'PRICE')).toBe('');
    expect(layoutProblem({ ...ok, itemCodeStart: 0, itemCodeLength: 7 }, 13, 'WEIGHT')).toBe('');
  });
  it('names overlaps and positions off the label, counting from 1', () => {
    expect(layoutProblem({ ...ok, itemCodeLength: 6 }, 13, 'WEIGHT')).toContain('digits 3 to 8) and the weight (digits 8 to 12)');
    expect(layoutProblem({ ...ok, valueStart: 10 }, 13, 'WEIGHT')).toContain('ends at digit 15');
    expect(layoutProblem({ ...ok, itemCodeStart: 7, valueStart: 1 }, 13, 'PRICE')).toContain('inside the first digits');
    expect(layoutProblem({ ...ok, prefix: 'A1' }, 13, 'WEIGHT')).toContain('first digits');
    expect(layoutProblem({ ...ok, valueDecimals: 6 }, 13, 'WEIGHT')).toContain('decimal places');
    expect(layoutProblem({ ...ok, valueStart: NaN }, 13, 'WEIGHT')).toContain('where the weight starts');
  });
});

describe('ScaleLabelsComponent', () => {
  it('shows positions counting from 1', () => {
    const { el } = setup();
    expect(el.textContent).toContain('digits 3 to 7');
    expect(el.textContent).toContain('Weight, digits 8 to 12');
  });

  it('adds the usual weight label as it is, counting from 0 for the server', () => {
    const { c, service } = setup({ rows: [] });
    c.add();
    c.save();
    expect(service.create).toHaveBeenCalledWith(expect.objectContaining({
      companyUid: 'CO', name: 'Weight label', prefix: '21', valueKind: 'WEIGHT', itemCodeStart: 2, itemCodeLength: 5,
      valueStart: 7, valueLength: 5, valueDecimals: 3, code: expect.stringMatching(/^SCALE-\w+$/),
    }));
    expect(c.form()).toBeNull();
  });

  it('will not save overlapping, off-label or cleared positions', () => {
    const { c, service } = setup({ rows: [] });
    c.add();
    c.set('itemLength', 6);
    c.save();
    expect(c.saveError()).toContain('use the same digits');
    c.set('itemLength', null as unknown as number); // what a cleared number box gives
    c.save();
    expect(c.saveError()).toContain('item code');
    c.set('itemLength', 5);
    c.set('name', '  ');
    c.save();
    expect(c.saveError()).toBe('Enter a name.');
    expect(service.create).not.toHaveBeenCalled();
  });

  it('keeps what the form does not show when editing', () => {
    const { c, service } = setup();
    c.edit(saved);
    c.set('name', 'Fish scale');
    c.save();
    const { id, uid, companyId, code, ...details } = saved;
    expect([id, companyId, code]).toHaveLength(3);
    expect(service.update).toHaveBeenCalledWith(uid, { ...details, name: 'Fish scale' });
  });

  it('tries a label with the values in the form; Enter from a scanner does not save', () => {
    const { fixture, c, el, service } = setup({ rows: [] });
    c.add();
    c.tryLabel.set('2101234015009');
    fixture.detectChanges();
    expect(el.textContent).toContain('01234');
    expect(el.textContent).toContain('1.500');
    expect(el.querySelector('#scaleTry')!.closest('form')).toBeNull();
    c.set('decimals', 2);
    fixture.detectChanges();
    expect(el.textContent).toContain('15.00');
    expect(service.create).not.toHaveBeenCalled();
  });

  it('warns about price labels, shared first digits and in-house barcodes', () => {
    const { c } = setup();
    c.add();
    expect(c.warnings().join()).toContain('"Meat scale" already reads');
    c.useUsual('PRICE');
    expect(c.warnings().join()).toContain('does not sell from price labels');
    c.setKind('WEIGHT');
    c.set('prefix', '29');
    expect(c.warnings().join()).toContain('start with 29');
    c.edit(saved);
    expect(c.warnings()).toEqual([]);
  });

  it('shows the reason the server gives and keeps the form', () => {
    const { c } = setup({ saveError: new HttpErrorResponse({ status: 400, error: { errors: ['Give each its own digits.'] } }) });
    c.edit(saved);
    c.save();
    expect(c.saveError()).toBe('Give each its own digits.');
    expect(c.form()).not.toBeNull();
  });

  it('archives only after a yes', async () => {
    const no = setup({ confirm: false });
    await no.c.archive(saved);
    expect(no.service.archive).not.toHaveBeenCalled();
    TestBed.resetTestingModule();
    const yes = setup();
    await yes.c.archive(saved);
    expect(yes.service.archive).toHaveBeenCalledWith('R1');
    expect(yes.c.rows()).toEqual([]);
  });

  it('lets someone without the manage permission look, and nothing more', () => {
    const { el } = setup({ manage: false });
    expect(el.textContent).toContain('Meat scale');
    expect(el.querySelectorAll('button')).toHaveLength(0);
  });

  it('says so when the list is not allowed', () => {
    expect(setup({ listStatus: 403 }).el.textContent).toContain("don't have permission");
  });

  it('has no serious accessibility problems, with the form open', async () => {
    const { fixture, c, el } = setup();
    c.add();
    c.tryLabel.set('2101234015009');
    fixture.detectChanges();
    const result = await axe.run(el, { rules: { 'color-contrast': { enabled: false } } });
    expect(result.violations.filter((v) => ['serious', 'critical'].includes(v.impact ?? ''))).toEqual([]);
  });
});
