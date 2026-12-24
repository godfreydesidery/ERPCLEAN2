/**
 * Stock of one item by branch — GET /api/v1/stock/branch-availability. Mirrors BranchStockDto.
 *
 * Quantities are BigDecimal on the wire → JSON numbers, in the item's base unit. Only the branches
 * the caller may read are listed (a branch-limited user sees their own branches only).
 */
export interface BranchStockRowDto {
  branchUid: string;
  branchCode: string;
  branchName: string;
  onHand: number;
  reserved: number;
  available: number;
  inTransit: number;
  /** The branch the user is working in. */
  current: boolean;
}

export interface BranchStockDto {
  productUid: string;
  productCode: string;
  productName: string;
  unitName: string | null;
  stockable: boolean;
  rows: BranchStockRowDto[];
}
