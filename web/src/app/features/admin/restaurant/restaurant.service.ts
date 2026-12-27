import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import {
  CancelRestaurantOrderRequest,
  CreatePrepStationRequest,
  CreateRestaurantTableRequest,
  KitchenTicketDto,
  ModifierGroupDto,
  PrepStationCategoryDto,
  PrepStationDto,
  ReplaceCategoryRoutesRequest,
  RestaurantOrderDto,
  RestaurantOrderStatus,
  RestaurantTableDto,
  RestaurantVoidResultDto,
  SaveModifierGroupRequest,
  ServiceChargeChangeRequest,
  UpdatePrepStationRequest,
  UpdateRestaurantTableRequest,
  VoidRestaurantOrderLineRequest,
} from './models/restaurant.model';
import {
  DeliveryFilter,
  MarkSoldOutRequest,
  ReservationDto,
  ReservationFilter,
  RestaurantSettingsDto,
  RiderDto,
  RiderOwingDto,
  SaveReservationRequest,
  SaveRestaurantSettingsRequest,
  SaveRiderRequest,
  SoldOutDto,
} from './models/restaurant-service.model';

/**
 * Restaurant API client (ADR-0065). Every list is per branch: pass the branch uid, or omit it to
 * use the caller's active branch (the X-Branch-Uid header). Order taking, sending and payment
 * happen on the till (OrbixPOS); the web side sets the restaurant up and watches live orders.
 */
@Injectable({ providedIn: 'root' })
export class RestaurantService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/restaurant`;

  // ── Tables ────────────────────────────────────────────────────────────────

  listTables(branchUid?: string): Observable<RestaurantTableDto[]> {
    return this.http.get<RestaurantTableDto[]>(`${this.base}/tables`, { params: branch(branchUid) });
  }

  createTable(request: CreateRestaurantTableRequest): Observable<RestaurantTableDto> {
    return this.http.post<RestaurantTableDto>(`${this.base}/tables`, request);
  }

  updateTable(uid: string, request: UpdateRestaurantTableRequest): Observable<RestaurantTableDto> {
    return this.http.put<RestaurantTableDto>(`${this.base}/tables/uid/${uid}`, request);
  }

  // ── Prep stations ─────────────────────────────────────────────────────────

  listStations(branchUid?: string): Observable<PrepStationDto[]> {
    return this.http.get<PrepStationDto[]>(`${this.base}/prep-stations`, { params: branch(branchUid) });
  }

  createStation(request: CreatePrepStationRequest): Observable<PrepStationDto> {
    return this.http.post<PrepStationDto>(`${this.base}/prep-stations`, request);
  }

  updateStation(uid: string, request: UpdatePrepStationRequest): Observable<PrepStationDto> {
    return this.http.put<PrepStationDto>(`${this.base}/prep-stations/uid/${uid}`, request);
  }

  // ── Category routing ──────────────────────────────────────────────────────

  listCategoryRoutes(branchUid?: string): Observable<PrepStationCategoryDto[]> {
    return this.http.get<PrepStationCategoryDto[]>(`${this.base}/category-routes`, {
      params: branch(branchUid),
    });
  }

  replaceCategoryRoutes(request: ReplaceCategoryRoutesRequest): Observable<PrepStationCategoryDto[]> {
    return this.http.put<PrepStationCategoryDto[]>(`${this.base}/category-routes`, request);
  }

  /**
   * Sets where ONE department prints in the active branch, leaving the rest of the routing alone
   * (the product form). Without RESTAURANT.SETUP.MANAGE only a department with no route yet can
   * be routed; the server refuses a move with a message saying so.
   */
  setCategoryRoute(
    category: string,
    prepStationUid: string,
    branchUid?: string,
  ): Observable<PrepStationCategoryDto> {
    return this.http.put<PrepStationCategoryDto>(`${this.base}/category-routes/one`, {
      branchUid: branchUid || null,
      category,
      prepStationUid,
    });
  }

  /** The product categories in use in the company — the rows of the routing screen. */
  listProductCategories(): Observable<string[]> {
    return this.http.get<string[]>(`${this.base}/product-categories`);
  }

  // ── Choices & add-ons (ADR-0066 D-4) ─────────────────────────────────────

  listModifierGroups(): Observable<ModifierGroupDto[]> {
    return this.http.get<ModifierGroupDto[]>(`${this.base}/modifier-groups`);
  }

  createModifierGroup(request: SaveModifierGroupRequest): Observable<ModifierGroupDto> {
    return this.http.post<ModifierGroupDto>(`${this.base}/modifier-groups`, request);
  }

  updateModifierGroup(uid: string, request: SaveModifierGroupRequest): Observable<ModifierGroupDto> {
    return this.http.put<ModifierGroupDto>(`${this.base}/modifier-groups/uid/${uid}`, request);
  }

  // ── Kitchen display (ADR-0066 D-6) ────────────────────────────────────────

  kitchenTickets(stationUid: string): Observable<KitchenTicketDto[]> {
    return this.http.get<KitchenTicketDto[]>(`${this.base}/kitchen`, {
      params: new HttpParams().set('stationUid', stationUid),
    });
  }

  kitchenReady(lineUids: string[]): Observable<void> {
    return this.http.post<void>(`${this.base}/kitchen/ready`, { lineUids });
  }

  kitchenRecall(lineUids: string[]): Observable<void> {
    return this.http.post<void>(`${this.base}/kitchen/recall`, { lineUids });
  }

  // ── Orders ────────────────────────────────────────────────────────────────

  /** Live orders (OPEN, BILLED) unless other statuses are named. */
  listOrders(branchUid?: string, statuses: RestaurantOrderStatus[] = []): Observable<RestaurantOrderDto[]> {
    let params = branch(branchUid);
    for (const s of statuses) params = params.append('status', s);
    return this.http.get<RestaurantOrderDto[]>(`${this.base}/orders`, { params });
  }

  cancelOrder(uid: string, request: CancelRestaurantOrderRequest): Observable<RestaurantVoidResultDto> {
    return this.http.post<RestaurantVoidResultDto>(`${this.base}/orders/uid/${uid}/cancel`, request);
  }

  voidLine(
    uid: string,
    lineUid: string,
    request: VoidRestaurantOrderLineRequest,
  ): Observable<RestaurantVoidResultDto> {
    return this.http.post<RestaurantVoidResultDto>(
      `${this.base}/orders/uid/${uid}/lines/uid/${lineUid}/void`,
      request,
    );
  }

  removeServiceCharge(uid: string, request: ServiceChargeChangeRequest): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/orders/uid/${uid}/service-charge/remove`, request);
  }

  restoreServiceCharge(uid: string, request: ServiceChargeChangeRequest): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/orders/uid/${uid}/service-charge/restore`, request);
  }

  // ── Service charge and delivery fee (ADR-0085 A-2) ────────────────────────

  settings(branchUid?: string): Observable<RestaurantSettingsDto> {
    return this.http.get<RestaurantSettingsDto>(`${this.base}/settings`, { params: branch(branchUid) });
  }

  saveSettings(
    request: SaveRestaurantSettingsRequest,
    branchUid?: string,
  ): Observable<RestaurantSettingsDto> {
    return this.http.put<RestaurantSettingsDto>(`${this.base}/settings`, request, {
      params: branch(branchUid),
    });
  }

  // ── Sold out today (ADR-0085 A-1) ─────────────────────────────────────────

  listSoldOut(branchUid?: string): Observable<SoldOutDto[]> {
    return this.http.get<SoldOutDto[]>(`${this.base}/sold-out`, { params: branch(branchUid) });
  }

  markSoldOut(request: MarkSoldOutRequest): Observable<unknown> {
    return this.http.put<unknown>(`${this.base}/sold-out`, request);
  }

  makeAvailable(productUid: string, branchUid?: string): Observable<unknown> {
    return this.http.delete<unknown>(`${this.base}/sold-out/product/uid/${productUid}`, {
      params: branch(branchUid),
    });
  }

  // ── Riders and deliveries (ADR-0085 C-3, C-4) ─────────────────────────────

  listRiders(branchUid?: string): Observable<RiderDto[]> {
    return this.http.get<RiderDto[]>(`${this.base}/riders`, { params: branch(branchUid) });
  }

  createRider(request: SaveRiderRequest): Observable<RiderDto> {
    return this.http.post<RiderDto>(`${this.base}/riders`, request);
  }

  updateRider(uid: string, request: SaveRiderRequest): Observable<RiderDto> {
    return this.http.put<RiderDto>(`${this.base}/riders/uid/${uid}`, request);
  }

  ridersOwing(branchUid?: string): Observable<RiderOwingDto[]> {
    return this.http.get<RiderOwingDto[]>(`${this.base}/riders/owing`, { params: branch(branchUid) });
  }

  listDeliveries(filter: DeliveryFilter): Observable<RestaurantOrderDto[]> {
    return this.http.get<RestaurantOrderDto[]>(`${this.base}/deliveries`, { params: present(filter) });
  }

  deliveryOut(orderUid: string, riderUid: string): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/orders/uid/${orderUid}/delivery/out`, { riderUid });
  }

  deliveryDelivered(orderUid: string): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/orders/uid/${orderUid}/delivery/delivered`, {});
  }

  deliveryReturned(orderUid: string, reason: string): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/orders/uid/${orderUid}/delivery/returned`, { reason });
  }

  // ── Bookings (ADR-0085 C-1) ───────────────────────────────────────────────

  listReservations(filter: ReservationFilter): Observable<ReservationDto[]> {
    return this.http.get<ReservationDto[]>(`${this.base}/reservations`, { params: present(filter) });
  }

  createReservation(request: SaveReservationRequest): Observable<ReservationDto> {
    return this.http.post<ReservationDto>(`${this.base}/reservations`, request);
  }

  updateReservation(uid: string, request: SaveReservationRequest): Observable<ReservationDto> {
    return this.http.put<ReservationDto>(`${this.base}/reservations/uid/${uid}`, request);
  }

  seatReservation(
    uid: string,
    request: { tableUid: string | null; waiterUid: string | null },
  ): Observable<RestaurantOrderDto> {
    return this.http.post<RestaurantOrderDto>(`${this.base}/reservations/uid/${uid}/seat`, request);
  }

  cancelReservation(uid: string, reason: string): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/reservations/uid/${uid}/cancel`, { reason });
  }

  noShowReservation(uid: string): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/reservations/uid/${uid}/no-show`, {});
  }

  /** The guest did not come and the held deposit is not given back (ADR-0085 C-2). */
  keepDeposit(uid: string, request: { reason: string; authorisedByUid?: string }): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/reservations/uid/${uid}/deposits/keep`, request);
  }
}

/** The filters that are set, as query parameters. */
function present(filter: object): HttpParams {
  let params = new HttpParams();
  for (const [key, value] of Object.entries(filter)) {
    if (value) params = params.set(key, String(value));
  }
  return params;
}

function branch(branchUid?: string): HttpParams {
  return branchUid ? new HttpParams().set('branchUid', branchUid) : new HttpParams();
}
