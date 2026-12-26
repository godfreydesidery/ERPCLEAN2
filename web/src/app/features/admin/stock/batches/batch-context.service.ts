import { Injectable, inject } from '@angular/core';
import { Observable, map, of, switchMap } from 'rxjs';
import { SessionStore } from '../../../../core/auth/session.store';
import { UidOption } from '../../../../shared/uid-picker/uid-picker.component';
import { CompanyService } from '../../company/company.service';
import { Company } from '../../models/company.model';
import { OrganisationService } from '../../organisation/organisation.service';
import { PRODUCT_PICKER_SEARCH_SIZE, ProductService } from '../../products/product.service';

/** Lookups shared by the batch and write-off screens. */
@Injectable({ providedIn: 'root' })
export class BatchContextService {
  private readonly organisationService = inject(OrganisationService);
  private readonly companyService = inject(CompanyService);
  private readonly productService = inject(ProductService);
  private readonly session = inject(SessionStore);

  /** The company the user is working in, else the first one. */
  company(): Observable<Company | null> {
    return this.organisationService.current().pipe(
      switchMap((org) => this.companyService.list(org.uid)),
      map((list) => list.find((c) => c.uid === this.session.user()?.activeCompanyUid) ?? list[0] ?? null),
    );
  }

  activeBranchUid(): string | null {
    return this.session.activeBranchUid() ?? this.session.user()?.activeBranchUid ?? null;
  }

  searchProducts(companyId: string, q: string): Observable<UidOption[]> {
    if (!companyId) return of([]);
    return this.productService.list(companyId, q, 0, PRODUCT_PICKER_SEARCH_SIZE).pipe(
      map(({ rows }) =>
        rows
          .filter((p) => p.status !== 'ARCHIVED')
          .map((p) => ({ uid: p.uid, label: p.name, hint: p.code })),
      ),
    );
  }

  /** Sale lines carry the product id and code only; the batch endpoints want the uid. */
  productUid(companyId: string, code: string, productId: string): Observable<string | null> {
    return this.productService
      .list(companyId, code, 0, PRODUCT_PICKER_SEARCH_SIZE)
      .pipe(map(({ rows }) => rows.find((p) => String(p.id) === String(productId))?.uid ?? null));
  }
}
