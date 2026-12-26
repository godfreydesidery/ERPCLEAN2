/** Offer, report, rewards and voucher shapes (ADR-0086). Field names equal the contract. */

export type OfferTarget = 'PRODUCT' | 'PRODUCTS' | 'CATEGORY' | 'ALL';
export type OfferEffect =
  | 'PERCENT_DISCOUNT'
  | 'AMOUNT_DISCOUNT'
  | 'OVERRIDE_PRICE'
  | 'BUY_X_GET_Y'
  | 'N_FOR_PRICE';
export type OfferSegment = 'RETAIL' | 'WHOLESALE' | 'GOVERNMENT' | 'OTHER';

export interface OfferProduct {
  id: string;
  uid: string;
  name: string;
}

export interface BelowCostItem {
  productId: string;
  productUid: string;
  productName: string;
  unitName: string | null;
  offerUnitPrice: number;
}

export interface PromotionDto {
  id: string;
  uid: string;
  companyId: string;
  code: string;
  name: string;
  target: OfferTarget;
  targetProductId: string | null;
  targetCategory: string | null;
  effect: OfferEffect;
  effectValue: number;
  effectiveFrom: string;
  effectiveTo: string;
  priority: number;
  targetCustomerId: string | null;
  targetBranchId: string | null;
  minThreshold: number | null;
  usageLimit: number | null;
  couponCode: string | null;
  combinable: boolean;
  status: 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';
  runDays: number;
  startTime: string | null;
  endTime: string | null;
  targetSegment: OfferSegment | null;
  unitId: string | null;
  unitUid: string | null;
  buyQty: number | null;
  getQty: number | null;
  targetProducts: OfferProduct[] | null;
  targetCustomerUid: string | null;
  targetBranchUid: string | null;
  belowCostAllowed: boolean;
  belowCostItems: BelowCostItem[] | null;
  timesUsed: number;
}

/** PUT sends every field; POST adds `companyUid` and `code`. */
export interface SaveOfferRequest {
  companyUid?: string;
  code?: string;
  name: string;
  target: OfferTarget;
  targetProductUid: string | null;
  targetProductUids: string[] | null;
  targetCategory: string | null;
  effect: OfferEffect;
  effectValue: number;
  effectiveFrom: string;
  effectiveTo: string;
  priority: number;
  targetCustomerUid: string | null;
  targetBranchUid: string | null;
  targetSegment: OfferSegment | null;
  minThreshold: number | null;
  usageLimit: number | null;
  couponCode: string | null;
  combinable: boolean;
  runDays: number;
  startTime: string | null;
  endTime: string | null;
  unitUid: string | null;
  buyQty: number | null;
  getQty: number | null;
  allowBelowCost: boolean;
}

export interface OfferReportRow {
  offerId: string;
  offerUid: string;
  code: string;
  name: string;
  timesUsed: number;
  quantity: number;
  savingAmount: number;
  salesAmount: number;
  costAmount: number | null;
  marginAmount: number | null;
}

export interface OfferReport {
  currency: string;
  rows: OfferReportRow[];
  totalSaving: number;
  totalSales: number;
  totalCost: number | null;
  totalMargin: number | null;
}
