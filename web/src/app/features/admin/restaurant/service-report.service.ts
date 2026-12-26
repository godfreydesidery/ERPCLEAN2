import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { ExportFormat } from '../reporting/models/reporting.model';
import {
  DeliveriesReportDto,
  FoodCostReportDto,
  IngredientUseReportDto,
  ReservationsReportDto,
  ServiceReportFilter,
  ServiceReportKind,
  TipsReportDto,
} from './models/service-report.model';
import {
  ServiceReportView,
  deliveriesView,
  foodCostView,
  ingredientUseView,
  reservationsView,
  tipsView,
} from './service-report.view';

/** The ADR-0085 restaurant reports, each turned into the figures and tables the page shows. */
@Injectable({ providedIn: 'root' })
export class ServiceReportService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/reports/restaurant`;

  report(kind: ServiceReportKind, filter: ServiceReportFilter): Observable<ServiceReportView> {
    const get = <T>() =>
      this.http.get<T>(`${this.base}/${kind}`, { params: this.params(kind, filter) });
    switch (kind) {
      case 'tips':
        return get<TipsReportDto>().pipe(map(tipsView));
      case 'deliveries':
        return get<DeliveriesReportDto>().pipe(map(deliveriesView));
      case 'reservations':
        return get<ReservationsReportDto>().pipe(map(reservationsView));
      case 'ingredient-use':
        return get<IngredientUseReportDto>().pipe(map(ingredientUseView));
      case 'food-cost':
        return get<FoodCostReportDto>().pipe(map(foodCostView));
    }
  }

  export(kind: ServiceReportKind, filter: ServiceReportFilter, format: ExportFormat): Observable<Blob> {
    return this.http.get(`${this.base}/${kind}/export`, {
      params: this.params(kind, filter).set('format', format),
      responseType: 'blob',
    });
  }

  private params(kind: ServiceReportKind, filter: ServiceReportFilter): HttpParams {
    let params = new HttpParams().set('from', filter.from).set('to', filter.to);
    if (filter.branchUid) params = params.set('branchUid', filter.branchUid);
    if (kind === 'ingredient-use' && filter.category) params = params.set('category', filter.category);
    return params;
  }
}
