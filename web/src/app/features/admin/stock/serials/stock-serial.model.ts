/**
 * Stock serial number models — mirrors backend StockSerialDto exactly.
 * All Long id fields are typed `string`.
 */

export type SerialStatus = 'IN_STOCK' | 'ISSUED' | 'RETURNED';

export interface StockSerialDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  locationId: string;
  productId: string;
  serialNumber: string;
  serialStatus: SerialStatus;
  receivedDocumentUid: string | null;
  issuedDocumentUid: string | null;
  createdAt: string | null;
}

/** ADR-0078: a unit found by number, with where it came from and every sale of it, newest first. */
export interface SerialSearchDto {
  serialNumber: string;
  productUid: string;
  productId: string;
  productCode: string;
  productName: string;
  status: 'IN_STOCK' | 'SOLD';
  branchName: string;
  locationName: string | null;
  receiptNumber: string | null;
  receivedOn: string | null;
  /** Supplier and cost are null unless the user may view goods receipts. */
  supplierName: string | null;
  unitCost: number | null;
  costCurrency: string | null;
  sales: SerialSaleDto[];
}

export interface SerialSaleDto {
  documentType: 'INVOICE' | 'DELIVERY';
  documentUid: string;
  documentNumber: string | null;
  soldOn: string | null;
  branchName: string;
  customerName: string | null;
  warrantyMonths: number | null;
  warrantyUntil: string | null;
  /** Set once the unit came back. */
  releasedReason: 'VOID' | 'RETURN' | null;
  releasedOn: string | null;
}

/** ADR-0078: units of a tracked item at the active branch, with and without a number on file. */
export interface SerialStockStatusDto {
  productUid: string;
  productName: string;
  onHand: number | string;
  registered: number | string;
  unregistered: number | string;
}
