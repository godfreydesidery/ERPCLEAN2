# ADR-0083: Batches follow every stock movement

- Status: accepted (schema and the four rulings approved by the owner, 2026-12-26)
- Issue: #492 (gaps G-09 batch part, G-50). Builds on ADR-0028 (inventory depth) and ADR-0078 (serials).

## Problem

A goods receipt recorded a batch and its expiry date, but nothing that took stock out ever reduced a
batch. The expiry list kept showing goods sold long ago, nobody could say who bought a batch, expired
goods could be sold, and a write-off was an ordinary adjustment.

## Decisions

**D-1. One place moves batches.** `StockPostingService.post` calls `StockBatchLedger` for every
movement, so no way of moving stock can forget its batches. Every change is a row in
`stock_batch_entries` that points at its movement. Batches plus "stock with no batch" always equal the
stock on hand, because stock with no batch is not stored: it is the difference.

**D-2. Which batch goes out**, in this order: the batch the caller names (refused if it has too little);
the batches the document planned (sale line, transfer line, the receipt line of a supplier return); what
the document itself holds at that location (goods in transit); then in-date batches, earliest expiry
first; then stock with no batch; expired batches last. A batch is good on its expiry date.

**D-3. What comes back goes where it came from.** Voids, returns, transfer receipts and reversals put
stock into the batches the original document took. A sale made before batches were kept goes to "no batch".

**D-4. Owner rulings.**
1. Expired stock: a company chooses `APPROVE` (default; someone with `SALES.EXPIRED.OVERRIDE` who is
   named on the sale) or `BLOCK`.
2. The cashier may pick a batch only when `allow_batch_choice` is on (off by default).
3. Near expiry: `near_expiry_days`, 90 by default, with an optional value per product.
4. Existing stock is not counted again. It is "no batch" until someone assigns one.

**D-5. A sale fixes its batches when it is finalised**, in `sale_line_batches`, so the receipt can print
them and the stock posting takes the same ones. A sale made on an offline till has already happened: it is
never refused, and it follows D-2.

**D-6. Write-offs are documents.** Draft, submitted, then posted or rejected by another person. Posting
uses the ordinary adjustment movement and the STOCK_ADJUSTMENT account. A supplier claim is a status and a
reference on the document; the money is a debit note, raised as today.

**D-7. A receipt and its batch are one transaction.** They used to be two (G-12). A batch number that
cannot be kept is found before anything is written and listed on Posting Exceptions, so it still cannot
undo a receipt.

**D-8. V135 also repairs `ISSUE_TO_PROJECT`**, which V59 left out when it rebuilt the list of movement
types, so every issue of stock to a project was refused by the database.

## API contract

All under `/api/v1`. Ids are strings on the wire. `lotNumber` null means stock with no batch.

### Batches (`StockBatchController`, `/stock-batches`)
- `GET /stock-batches/choices?productUid=&locationUid=` (`SALES.INVOICE.CREATE` or `POS.SALE.CREATE` or
  `INVENTORY.BATCH.VIEW`; location defaults to the active branch's default) →
  `{ allowChoice, expiredAction, nearExpiryDays, batches: [{ uid, lotNumber, expiryDate, qty, expired, nearExpiry }], unbatchedQty }`,
  in the order they would be used.
- `POST /stock-batches/assign` (`STOCK.ADJUST`) `{ productUid, locationUid, lotNumber, manufactureDate, expiryDate, quantity, note }`
  → the batch. Refused above the unbatched quantity. On hand does not change.
- `GET /stock-batches/report?branchUid=&productUid=&status=ALL|NEAR|EXPIRED&page=&size=` (`INVENTORY.EXPIRY.VIEW`) → page of
  `{ batchUid, productUid, productCode, productName, branchName, locationName, lotNumber, manufactureDate, expiryDate, daysLeft, qty, unitName, unitCost, value, status }`
  (`status`: `OK`, `NEAR`, `EXPIRED`), and `GET /stock-batches/report/summary` → `{ nearQtyCount, nearValue, expiredCount, expiredValue }`.
  Cost fields are null without `INVENTORY.VALUATION.VIEW`.
- `GET /stock-batches/trace?productUid=&lotNumber=` (`INVENTORY.BATCH.VIEW`) → `{ product, lotNumber, expiryDate, onHand, received,
  sold, movements: [{ occurredAt, type, documentType, documentUid, documentNumber, partyName, partyPhone, branchName, locationName, quantity }] }`.
  `product` is `{ uid, code, name, unitName }`. `partyName` is the customer of a sale or the supplier of a receipt.

### Write-offs (`StockWriteOffController`, `/stock-write-offs`)
- `GET` list `?status=&reason=&from=&to=&page=&size=`, `GET /uid/{uid}` (`INVENTORY.EXPIRY.VIEW`)
- `POST` create, `PUT /uid/{uid}` edit a draft, `POST /uid/{uid}/submit`, `POST /uid/{uid}/cancel` (`STOCK.WRITEOFF.CREATE`)
- `POST /uid/{uid}/approve`, `POST /uid/{uid}/reject` `{ note }` (`STOCK.WRITEOFF.APPROVE`; never the person who submitted it, root included)
- `PUT /uid/{uid}/claim` `{ supplierUid, status, reference }` (`STOCK.WRITEOFF.CREATE`; posted documents only)
- `GET /summary?from=&to=` → `[{ reason, documents, quantity, value }]`
- Body `{ locationUid, reason: EXPIRY|DAMAGE|RECALL|OTHER, note, lines: [{ productUid, batchUid, quantity }] }`
- Document `{ uid, number, status, reason, note, branchName, locationUid, locationName, createdAt, createdByName, submittedByName, submittedByMe,
  decidedByName, decidedAt, decisionNote, claimSupplierUid, claimSupplierName, claimStatus, claimReference, totalValue,
  lines: [{ uid, productUid, productCode, productName, unitName, batchUid, lotNumber, expiryDate, quantity, unitCost, value }] }`

### Sales
- Sales settings gain `expiredStockAction`, `allowBatchChoice`, `nearExpiryDays`; products gain `nearExpiryDays`.
- A sale line (web draft line, POS sale line, delivery line) accepts `batches: [{ lotNumber, quantity }]` (base units; null or empty =
  automatic) and `expiredAuthorisedByUid`. The line returns `batches: [{ lotNumber, expiryDate, quantity, expired }]`.
- `PUT /sales-invoices/uid/{uid}/lines/{lineUid}/batches` (`SALES.INVOICE.CREATE`) `{ batches, expiredAuthorisedByUid }` changes the
  batches of a draft line; no batches = automatic.
- Paying a restaurant order accepts `expiredAuthorisedByUid` for the whole bill.
- A till sale refused for an expired batch carries `errorCode` `EXPIRED_STOCK_APPROVAL_REQUIRED` or `EXPIRED_STOCK_BLOCKED`.
- An expired batch without approval is refused with the text "has expired" in the message; the till offers the manager step-up
  (`POST /auth/verify-authority`, permission `SALES.EXPIRED.OVERRIDE`), then resends.

### Other stock movements
- `POST` adjust stock and opening balance accept `lotNumber`, `manufactureDate`, `expiryDate` (dates only matter for a batch that is
  new at the location). A transfer line accepts and returns `lotNumber`; one product may take several lines only when each names a
  different batch. Sending more than the batch holds is refused.

### Alert
`NEAR_EXPIRY` in the notification inbox, once per batch when it enters the window and once when it expires, to holders of
`INVENTORY.EXPIRY.VIEW` at the branch.

## Known limits

- Recipe ingredients and production use D-2 on their own; nobody picks their batch.
- A stock count is per product: a shortage follows D-2, a surplus has no batch.
- Tills older than this release keep selling and follow D-2; they do not show batches.
