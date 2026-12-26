import { inject, signal } from '@angular/core';
import { BatchContextService } from '../stock/batches/batch-context.service';

/** The company the user is working in; `start` runs `load` once it is known. */
export function injectPharmacyCompany() {
  const context = inject(BatchContextService);
  const companyId = signal('');
  return {
    companyId: companyId.asReadonly(),
    start(load: () => void, failed: (err: unknown) => void): void {
      context.company().subscribe({
        next: (company) => {
          if (!company) {
            failed(null);
            return;
          }
          companyId.set(company.id);
          load();
        },
        error: failed,
      });
    },
  };
}
