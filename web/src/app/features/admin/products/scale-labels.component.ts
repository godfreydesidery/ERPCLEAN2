import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { switchMap } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { reasonFrom } from './product-variant.service';
import { ScaleLabel, ScaleLabelDetails, ScaleLabelService } from './scale-label.service';
import { ScaleLayout, ScaleValueKind, digits, layoutProblem, readScaleLabel, usualDecimals, usualLayout } from './scale-label.util';

/** The form. Starts count from 1 here; the API counts from 0. */
interface ScaleForm {
  name: string;
  kind: ScaleValueKind;
  prefix: string;
  /** Only used to check the positions; not stored. */
  labelLength: number;
  itemStart: number;
  itemLength: number;
  valueStart: number;
  valueLength: number;
  decimals: number;
  priority: number;
}

const USUAL_LENGTH = 13;
/** First digits of the barcodes this system makes for items that have none. */
const IN_HOUSE_PREFIX = '29';

/** Scale labels (#494): tells the till how to read the weight or price on a scale's barcode. */
@Component({
  selector: 'app-scale-labels',
  imports: [FormsModule, ModalComponent],
  templateUrl: './scale-labels.component.html',
})
export class ScaleLabelsComponent {
  private readonly service = inject(ScaleLabelService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);
  private readonly session = inject(SessionStore);

  readonly canManage = computed(() => this.session.hasPermission('PRODUCT.SYMBOLOGY.MANAGE'));
  readonly companies = signal<Company[]>([]);
  readonly companyId = signal('');
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('loading');
  readonly rows = signal<ScaleLabel[]>([]);
  readonly rowBusyUid = signal<string | null>(null);

  readonly form = signal<ScaleForm | null>(null);
  /** The label being edited; null while adding one. */
  readonly editing = signal<ScaleLabel | null>(null);
  readonly saving = signal(false);
  readonly saveError = signal('');
  readonly tryLabel = signal('');

  readonly digits = digits;

  readonly layout = computed<ScaleLayout | null>(() => {
    const f = this.form();
    return f && {
      prefix: f.prefix.trim(),
      itemCodeStart: before(f.itemStart),
      itemCodeLength: f.itemLength,
      valueStart: before(f.valueStart),
      valueLength: f.valueLength,
      valueDecimals: f.decimals,
    };
  });

  readonly problem = computed(() => {
    const f = this.form();
    const layout = this.layout();
    return f && layout ? layoutProblem(layout, f.labelLength, f.kind) : '';
  });

  /** Things that can be saved but may surprise. */
  readonly warnings = computed(() => {
    const f = this.form();
    const l = this.layout();
    if (!f || !l || this.problem()) return [];
    const out: string[] = [];
    if (f.kind === 'PRICE') {
      out.push('The till does not sell from price labels yet: it recognises the item and asks the cashier to add it by weight. If you can, set the scale to print the weight.');
    }
    const clash = this.rows().find((r) => r.uid !== this.editing()?.uid
      && (r.prefix.startsWith(l.prefix) || l.prefix.startsWith(r.prefix)));
    if (clash) {
      out.push(`"${clash.name}" already reads labels that start with ${clash.prefix}. Only one of the two will read a label: the one with the lower order number. Give them different numbers.`);
    }
    if (IN_HOUSE_PREFIX.startsWith(l.prefix) || l.prefix.startsWith(IN_HOUSE_PREFIX)) {
      out.push(`The barcodes this system makes for items start with ${IN_HOUSE_PREFIX}. It cannot make new ones while a scale label uses those digits.`);
    }
    if (l.valueStart + l.valueLength === f.labelLength) {
      out.push('The last digit of a label is usually a check digit, not part of the weight or price. Check with a real label below.');
    }
    return out;
  });

  readonly reading = computed(() => {
    const layout = this.layout();
    const label = this.tryLabel().trim();
    return layout && label && !this.problem() ? readScaleLabel(layout, label) : null;
  });

  constructor() {
    this.organisationService.current().pipe(switchMap((org) => this.companyService.list(org.uid))).subscribe({
      next: (list) => {
        this.companies.set(list);
        if (list.length > 0) this.pickCompany(list[0].id);
        else this.state.set('idle');
      },
      error: () => this.state.set('error'),
    });
  }

  pickCompany(id: string): void {
    this.companyId.set(id);
    this.rows.set([]);
    this.load();
  }

  private load(): void {
    const companyId = this.companyId();
    this.state.set('loading');
    this.service.list(companyId).subscribe({
      next: (rows) => {
        if (companyId !== this.companyId()) return;
        this.rows.set(rows);
        this.state.set('idle');
      },
      error: (err: unknown) => {
        if (companyId !== this.companyId()) return;
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error');
      },
    });
  }

  // ── Add / edit ─────────────────────────────────────────────────────────────

  add(): void {
    this.open(null, usualForm('WEIGHT'));
  }

  /** Fill the form with the usual 13-digit label. */
  useUsual(kind: ScaleValueKind): void {
    this.form.set(usualForm(kind));
  }

  edit(r: ScaleLabel): void {
    this.open(r, {
      name: r.name,
      kind: r.valueKind,
      prefix: r.prefix,
      labelLength: Math.max(USUAL_LENGTH, r.itemCodeStart + r.itemCodeLength, r.valueStart + r.valueLength),
      itemStart: r.itemCodeStart + 1,
      itemLength: r.itemCodeLength,
      valueStart: r.valueStart + 1,
      valueLength: r.valueLength,
      decimals: r.valueDecimals,
      priority: r.priority,
    });
  }

  private open(editing: ScaleLabel | null, form: ScaleForm): void {
    this.editing.set(editing);
    this.form.set(form);
    this.saveError.set('');
    this.tryLabel.set('');
  }

  close(): void {
    this.form.set(null);
    this.editing.set(null);
  }

  set<K extends keyof ScaleForm>(key: K, value: ScaleForm[K]): void {
    this.form.update((f) => f && { ...f, [key]: value });
  }

  setKind(kind: ScaleValueKind): void {
    this.form.update((f) => f && { ...f, kind, decimals: usualDecimals(kind) });
  }

  save(): void {
    const f = this.form();
    const layout = this.layout();
    if (!f || !layout || this.saving()) return;
    const name = f.name.trim();
    const problem = !name ? 'Enter a name.'
      : this.problem() || (Number.isInteger(f.priority) && f.priority >= 1 ? '' : 'Enter the order: 1 or more.');
    this.saveError.set(problem);
    if (problem) return;

    const old = this.editing();
    const details: ScaleLabelDetails = {
      ...layout,
      name,
      valueKind: f.kind,
      // The till looks for the item by barcode, then by product code, whichever is stored here.
      itemMatch: old?.itemMatch ?? 'BARCODE',
      checkDigitMode: old?.checkDigitMode ?? null,
      priority: f.priority,
    };
    let request;
    if (old) {
      request = this.service.update(old.uid, details);
    } else {
      const company = this.companies().find((c) => c.id === this.companyId());
      if (!company) return;
      // Nobody needs to know the code, and an archived label keeps its own, so make a fresh one.
      const code = `SCALE-${Date.now().toString(36).toUpperCase()}`;
      request = this.service.create({ ...details, companyUid: company.uid, code });
    }
    this.saving.set(true);
    request.subscribe({
      next: (saved) => {
        this.saving.set(false);
        this.close();
        this.alerts.success('Scale label saved', saved.name);
        this.load();
      },
      error: (err: unknown) => {
        this.saving.set(false);
        this.saveError.set(reasonFrom(err, 'Could not save the scale label. Please try again.'));
      },
    });
  }

  // ── Archive ────────────────────────────────────────────────────────────────

  async archive(r: ScaleLabel): Promise<void> {
    if (this.rowBusyUid() !== null) return;
    const ok = await this.confirmDialog.confirm({
      title: `Archive ${r.name}?`,
      message: `The till will stop reading labels that start with ${r.prefix}. To use them again, add the scale label again.`,
      confirmLabel: 'Archive',
      tone: 'danger',
    });
    if (!ok) return;
    this.rowBusyUid.set(r.uid);
    this.service.archive(r.uid).subscribe({
      next: () => {
        this.rowBusyUid.set(null);
        this.rows.update((rows) => rows.filter((x) => x.uid !== r.uid));
        this.alerts.success('Scale label archived', r.name);
      },
      error: (err: unknown) => {
        this.rowBusyUid.set(null);
        this.alerts.error('Could not archive', reasonFrom(err, 'Please try again.'));
      },
    });
  }
}

/** A cleared number box is null, which must stay "missing" and not become -1. */
function before(position: number): number {
  return Number.isInteger(position) ? position - 1 : NaN;
}

function usualForm(kind: ScaleValueKind): ScaleForm {
  const l = usualLayout(kind);
  return {
    name: kind === 'WEIGHT' ? 'Weight label' : 'Price label',
    kind,
    prefix: l.prefix,
    labelLength: USUAL_LENGTH,
    itemStart: l.itemCodeStart + 1,
    itemLength: l.itemCodeLength,
    valueStart: l.valueStart + 1,
    valueLength: l.valueLength,
    decimals: l.valueDecimals,
    priority: 100,
  };
}
