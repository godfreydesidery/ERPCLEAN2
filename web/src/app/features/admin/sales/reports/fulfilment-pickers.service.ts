import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of, switchMap } from 'rxjs';
import { UidOption } from '../../../../shared/uid-picker/uid-picker.component';
import { CustomerModel } from '../../models/party.model';
import { CustomerService } from '../../parties/customer.service';
import { ReportFilterOptionsService } from '../../reporting/report-filter-options.service';

/**
 * Filter-picker options for the fulfilment lists: the branches the caller may read (the server
 * refuses any other) and a server-side customer search. Every failure is non-fatal — an empty
 * picker means "all", the lists' default.
 */
@Injectable({ providedIn: 'root' })
export class FulfilmentPickersService {
  private readonly options = inject(ReportFilterOptionsService);
  private readonly customers = inject(CustomerService);
  branchOptions(): Observable<UidOption[]> {
    return this.options.branchOptions(this.options.company());
  }

  /** Arrow property so `this` survives being bound as the picker's [search]. */
  readonly searchCustomers = (q: string): Observable<readonly UidOption[]> =>
    this.options.company().pipe(
      switchMap((company) =>
        company
          ? this.customers.list(company.id, q, 0, 20).pipe(map((page) => page.rows))
          : of<CustomerModel[]>([]),
      ),
      map((rows) => rows.map((c) => ({ uid: c.uid, label: c.displayName, hint: c.code }))),
      catchError(() => of<UidOption[]>([])),
    );
}
