import { Injectable, inject } from '@angular/core';
import { EMPTY, Observable, expand, map, of, reduce, switchMap } from 'rxjs';
import { PageMeta } from '../../../core/api/api-response.model';
import { formatDate } from '../../../shared/date.util';
import { enumLabel } from '../../../shared/enum-label.pipe';
import { BranchService } from '../branch/branch.service';
import { CashbankService } from '../cashbank/cashbank.service';
import { CompanyService } from '../company/company.service';
import { CostCentreService } from '../cost-centre/cost-centre.service';
import { FiscalPeriodDto } from '../gl/models/gl.model';
import { GlService } from '../gl/gl.service';
import { HrPayrollService } from '../hr-payroll/hr-payroll.service';
import { BomService } from '../manufacturing/bom/bom.service';
import { OrganisationService } from '../organisation/organisation.service';
import { UserService } from '../user/user.service';

export type ReferenceKind =
  | 'account'
  | 'branch'
  | 'cashAccount'
  | 'costCentre'
  | 'dimensionValue'
  | 'fiscalPeriod'
  | 'leaveType'
  | 'recipe'
  | 'user';

/** One thing a form can point at: both identities, so a form can send whichever its request wants. */
export interface ReferenceOption {
  readonly id: string;
  readonly uid: string;
  readonly label: string;
  readonly hint?: string;
  /** False = offered only where it is already the chosen value. */
  readonly active: boolean;
}

export interface ReferenceQuery {
  readonly kind: ReferenceKind;
  readonly companyId: string;
  /** What the list hangs off: the dimension (dimensionValue) or the finished product (recipe). */
  readonly parentUid: string;
  /** The finished product's numeric id (recipe), for a screen that knows no product uid. */
  readonly parentId: string;
}

interface Page<T> {
  rows: T[];
  meta: PageMeta;
}

const PAGE_SIZE = 500;

/** Every page of a paged list, so a picker never hides the rows after the first page. */
function allRows<T>(fetch: (page: number) => Observable<Page<T>>): Observable<T[]> {
  return fetch(0).pipe(
    expand((p) => (p.meta.hasNext ? fetch(p.meta.page + 1) : EMPTY)),
    reduce((all, p) => [...all, ...p.rows], [] as T[]),
  );
}

export function periodName(p: FiscalPeriodDto): string {
  return `Period ${p.periodNo}: ${formatDate(p.startDate)} to ${formatDate(p.endDate)}`;
}

/** Loads the full list behind a {@link ReferencePickerComponent}. Errors reach the caller. */
@Injectable({ providedIn: 'root' })
export class ReferenceOptionsService {
  private readonly gl = inject(GlService);
  private readonly hr = inject(HrPayrollService);
  private readonly costing = inject(CostCentreService);
  private readonly boms = inject(BomService);
  private readonly cash = inject(CashbankService);
  private readonly users = inject(UserService);
  private readonly branches = inject(BranchService);
  private readonly companies = inject(CompanyService);
  private readonly organisation = inject(OrganisationService);

  load(q: ReferenceQuery): Observable<ReferenceOption[]> {
    switch (q.kind) {
      case 'account':
        return allRows((page) => this.gl.listAccounts(q.companyId, undefined, page, PAGE_SIZE)).pipe(
          map((rows) => rows.map((a) => ({
            id: a.id, uid: a.uid, label: `${a.accountCode} ${a.name}`, hint: enumLabel(a.accountType),
            active: a.active,
          }))),
        );
      case 'fiscalPeriod':
        return this.gl.listPeriods(q.companyId).pipe(
          map((rows) => [...rows]
            .sort((a, b) => b.startDate.localeCompare(a.startDate))
            .map((p) => ({ id: p.id, uid: p.uid, label: periodName(p), hint: enumLabel(p.status), active: true }))),
        );
      case 'leaveType':
        return this.hr.listLeaveTypes(q.companyId).pipe(
          map((rows) => rows.map((t) => ({ id: t.id, uid: t.uid, label: t.name, hint: t.code, active: t.active }))),
        );
      case 'cashAccount':
        return this.cash.listAccountOptions(q.companyId).pipe(
          map((rows) => rows.map((a) => ({ id: a.id, uid: a.uid, label: `${a.code} ${a.name}`, active: true }))),
        );
      case 'costCentre':
        return this.costing.listDimensions(q.companyId).pipe(
          switchMap((dims) => {
            const cc = dims.find((d) => d.slot === 'COST_CENTRE');
            return cc ? this.dimensionValues(cc.uid) : of([]);
          }),
        );
      case 'dimensionValue':
        return this.dimensionValues(q.parentUid);
      case 'recipe':
        return allRows((page) => this.boms.list(q.companyId, page, PAGE_SIZE, q.parentUid || undefined)).pipe(
          map((rows) => rows.filter((b) => !q.parentId || b.parentProductId === q.parentId).map((b) => ({
            id: b.id, uid: b.uid, label: `Version ${b.versionNo}`, hint: enumLabel(b.status),
            active: b.status !== 'ARCHIVED',
          }))),
        );
      case 'user':
        return this.users.list().pipe(
          map((rows) => rows.map((u) => ({
            id: u.id, uid: u.uid, label: u.displayName, hint: u.username, active: u.status === 'ACTIVE',
          }))),
        );
      case 'branch':
        return this.organisation.current().pipe(
          switchMap((org) => this.companies.list(org.uid)),
          switchMap((list) => {
            const company = list.find((c) => c.id === q.companyId);
            return company ? this.branches.list(company.uid) : of([]);
          }),
          map((rows) => rows.map((b) => ({
            id: b.id, uid: b.uid, label: b.name, hint: b.code, active: b.status === 'ACTIVE',
          }))),
        );
    }
  }

  private dimensionValues(dimensionUid: string): Observable<ReferenceOption[]> {
    return allRows((page) => this.costing.listValues(dimensionUid, page, PAGE_SIZE)).pipe(
      map((rows) => rows.map((v) => ({
        id: v.id, uid: v.uid, label: `${v.code} ${v.name}`, active: v.active && v.status === 'ACTIVE',
      }))),
    );
  }
}
