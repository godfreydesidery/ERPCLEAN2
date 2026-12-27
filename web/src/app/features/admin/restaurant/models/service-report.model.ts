/** Tips, deliveries, bookings and kitchen cost reports (ADR-0085 A-5, B-5, C-5). */

export type ServiceReportKind = 'tips' | 'deliveries' | 'reservations' | 'ingredient-use' | 'food-cost';

export interface ServiceReportFilter {
  from: string;
  to: string;
  branchUid: string;
  /** A product category; ingredient use only. */
  category: string;
}

export interface TipsRowDto {
  waiterUid: string | null;
  waiterName: string | null;
  cash: number;
  mobile: number;
  card: number;
  total: number;
  paidOut: number;
  unpaid: number;
  serviceCharge: number;
}

export interface TipsReportDto {
  rows: TipsRowDto[];
  totals: TipsRowDto;
}

export interface DeliveriesReportRowDto {
  riderUid: string | null;
  riderName: string | null;
  orders: number;
  delivered: number;
  returned: number;
  fees: number;
  averageMinutes: number | null;
}

export interface DeliveriesReportDto {
  rows: DeliveriesReportRowDto[];
  totals: DeliveriesReportRowDto;
}

export interface ReservationsReportRowDto {
  date: string | null;
  booked: number;
  seated: number;
  noShow: number;
  cancelled: number;
  guests: number;
  depositsTaken: number;
  depositsUsed: number;
  depositsRefunded: number;
  depositsKept: number;
}

export interface ReservationsReportDto {
  rows: ReservationsReportRowDto[];
  totals: ReservationsReportRowDto;
}

export interface IngredientUseRowDto {
  productUid: string;
  productName: string;
  unitName: string;
  opening: number;
  received: number;
  /** In less out. */
  transfers: number;
  closing: number;
  actualUse: number;
  expectedUse: number;
  waste: number;
  staffMeals: number;
  /** Above 0 = stock is missing. */
  difference: number;
  differenceValue: number | null;
  /** A stock count fell in the period. */
  counted: boolean;
}

export interface IngredientUseReportDto {
  rows: IngredientUseRowDto[];
  totals: { differenceValue: number | null };
}

export interface FoodCostReportDto {
  sales: number;
  foodCost: number;
  foodCostPercent: number | null;
  waste: number;
  wastePercent: number | null;
  staffMeals: number;
  /** Sales whose cost is not known; the food cost percent leaves them out. */
  unknownCostSales: number;
  byCategory: {
    category: string | null;
    sales: number;
    foodCost: number | null;
    foodCostPercent: number | null;
  }[];
  byDish: {
    productUid: string;
    productName: string;
    category: string | null;
    quantity: number;
    sales: number;
    foodCost: number | null;
    foodCostPercent: number | null;
  }[];
}
