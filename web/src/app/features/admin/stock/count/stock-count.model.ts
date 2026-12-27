/**
 * Stock Count feature models — mirrors backend DTOs exactly (ADR-0028 D-6).
 * All Long id fields are typed `string` (wire: Jackson stringifies Longs).
 * BigDecimal qty/value fields arrive as strings on the wire.
 */

// ── Enums ─────────────────────────────────────────────────────────────────────

export type StockCountStatus = 'DRAFT' | 'COUNTING' | 'POSTED' | 'CANCELLED';

// ── StockCountLineDto ─────────────────────────────────────────────────────────

export interface StockCountLineDto {
  id: string;
  uid: string;
  lineNo: number;
  productId: string;
  productCode: string;
  productName: string;
  unitName: string;
  /** Null on a blind count (the caller may not post) -- see StockCountDto.valuesHidden. */
  systemQty: string | null;
  countedQty: string | null;
  varianceQty: string | null;
  /** Null on a blind count. */
  unitCostAmount: string | null;
  varianceValue: string | null;
  reasonCode: string | null;
  movementUid: string | null;
  currency: string;
  /** Additive (STK-08) — lets the screen offer the product's pack sizes. Absent on older servers. */
  productUid?: string | null;
  /** Additive: every barcode registered for the product, primary first. Absent on older servers. */
  barcodes?: string[];
}

// ── StockCountDto ─────────────────────────────────────────────────────────────

export interface StockCountDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  countNumber: string;
  status: StockCountStatus;
  countType: string;
  locationId: string;
  countDate: string;
  frozenAt: string | null;
  postedAt: string | null;
  cancelledAt: string | null;
  varianceGlEntryUid: string | null;
  notes: string | null;
  lines: StockCountLineDto[];
  /** Additive: number of lines; the list sends no lines, only this. Absent on older servers. */
  lineCount?: number;
  /**
   * Additive: true when the caller may not post counts, so lines carry no system qty, variance
   * or cost (blind count). Absent on older servers = values shown.
   */
  valuesHidden?: boolean;
}

export interface AddStockCountLineRequest {
  productUid: string;
}

// ── Request types ─────────────────────────────────────────────────────────────

export interface CreateStockCountRequest {
  locationUid: string;
  /** ISO date yyyy-MM-dd */
  countDate: string;
  /** FULL or CYCLE */
  countType: string;
  /** For CYCLE counts: optional product uid subset. Null/empty = FULL scope. */
  productUids?: string[];
  notes?: string;
}

export interface EnterCountLineEntry {
  /** Backend Long id — typed string on the wire. */
  lineId: string;
  countedQty: string;
  reasonCode?: string;
  /** STK-08: unit `countedQty` is typed in (a pack size). Omitted = base unit. */
  unitUid?: string;
}

export interface EnterCountRequest {
  lines: EnterCountLineEntry[];
}
