import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { forkJoin, map, Observable, of } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { BranchService } from '../branch/branch.service';
import { CompanyService } from '../company/company.service';
import { Branch } from '../models/branch.model';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { PosTillHealthDto } from './models/pos.model';
import { PosService } from './pos.service';

/** A till row with the branch it belongs to (the "All branches" view lists several). */
export interface TillHealthRow extends PosTillHealthDto {
  branchName: string;
}

/** An open shift with nothing heard from the till for this long is flagged. */
export const QUIET_AFTER_MS = 2 * 60 * 60 * 1000;

type LoadState = 'loading' | 'idle' | 'error' | 'forbidden';

/**
 * Till sync health (G-54, POS-G32): every till of a branch — or of all branches — with who is on
 * shift, when the server last heard from it, its last sale and offline upload, and the offline
 * sales still waiting on a manager. Read-only; gated by POS.TILL.VIEW (route guard + sidebar +
 * endpoint).
 */
@Component({
  selector: 'app-pos-till-health',
  imports: [AppDatePipe, FormsModule, RouterLink],
  templateUrl: './pos-till-health.component.html',
})
export class PosTillHealthComponent {
  private readonly pos = inject(PosService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly branchService = inject(BranchService);
  protected readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly branches = signal<Branch[]>([]);
  /** '' = all branches. */
  readonly selectedBranchId = signal('');

  readonly rows = signal<TillHealthRow[]>([]);
  readonly state = signal<LoadState>('loading');
  /** When the rows were read — "as of" for the relative times. */
  readonly readAt = signal<number>(Date.now());

  readonly canReview = computed(() => this.session.hasPermission('POS.OFFLINE.REVIEW'));
  readonly allBranches = computed(() => this.selectedBranchId() === '');
  readonly onShift = computed(() => this.rows().filter((r) => r.shiftOpen).length);
  // The counts arrive as text ("0"), so they are converted before adding (W5).
  readonly waiting = computed(() => this.rows().reduce((n, r) => n + Number(r.openReviewCount), 0));

  constructor() {
    this.loadCompanies();
  }

  private loadCompanies(): void {
    this.organisationService.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            if (list.length > 0) this.onCompanyChange(list[0].id);
            else this.state.set('idle');
          },
          error: () => this.state.set('error'),
        }),
      error: () => this.state.set('error'),
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    this.selectedBranchId.set('');
    this.rows.set([]);
    const company = this.companies().find((c) => c.id === id);
    if (!company) return;
    this.branchService.list(company.uid).subscribe({
      next: (list) => {
        this.branches.set(list);
        this.load();
      },
      error: () => this.state.set('error'),
    });
  }

  onBranchChange(id: string): void {
    this.selectedBranchId.set(id);
    this.load();
  }

  load(): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    const chosen = this.selectedBranchId();
    const branches = chosen ? this.branches().filter((b) => b.id === chosen) : this.branches();
    this.state.set('loading');
    const reads: Observable<TillHealthRow[]>[] = branches.map((b) =>
      this.pos.listTillHealth(companyId, b.id).pipe(
        map((rows) => rows.map((r) => ({ ...r, branchName: b.name }))),
      ),
    );
    (reads.length ? forkJoin(reads) : of([] as TillHealthRow[][])).subscribe({
      next: (perBranch) => {
        this.rows.set(perBranch.flat());
        this.readAt.set(Date.now());
        this.state.set('idle');
      },
      error: (err: unknown) =>
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
    });
  }

  /** "5 min ago", "3 h ago", "2 days ago" — relative to when the rows were read. */
  ago(iso: string | null): string {
    if (!iso) return '';
    const ms = this.readAt() - new Date(iso).getTime();
    if (!Number.isFinite(ms)) return '';
    const min = Math.max(0, Math.round(ms / 60000));
    if (min < 1) return 'just now';
    if (min < 60) return `${min} min ago`;
    const h = Math.round(min / 60);
    if (h < 48) return `${h} h ago`;
    return `${Math.round(h / 24)} days ago`;
  }

  /** On shift but nothing heard for {@link QUIET_AFTER_MS}: offline, switched off or idle. */
  isQuiet(r: PosTillHealthDto): boolean {
    if (!r.shiftOpen) return false;
    const last = r.lastContactAt ?? r.openSince;
    return !!last && this.readAt() - new Date(last).getTime() > QUIET_AFTER_MS;
  }
}
