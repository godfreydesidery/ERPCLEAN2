# ADR-0084: Money and stock controls

- Status: accepted (schema V136-V138, two permissions and the six rulings approved by the owner, 2026-12-26)
- Gaps: G-07, G-23, G-24, G-25, G-27, and what was left of G-20. Builds on ADR-0022 (approvals), ADR-0083 D-6 (write-offs).

## Owner rulings

1. A cashier cannot reconcile their own shift. `pos_allow_self_reconcile` (off) lets a one-person shop do it.
2. A cash difference above `pos_variance_tolerance` (1,000) needs a reason.
3. Counting by note and coin (`pos_count_by_denomination`) is off by default.
4. Only holders of `CUSTOMER.CREDIT.MANAGE` change a credit limit or a hold. Salespeople do not hold it.
5. Damaged, expired and missing stock leaves by write-off only. Other corrections need `STOCK.COUNT.POST`.
6. Supplier payments, payment runs and manual journals wait for approval only when the company has an approval policy for that document type. After approval a person presses Post.

A customer with no credit limit still has none. Older tills must keep working: every new request field is optional.

## A. Till cash (G-07, G-27)

**A-1. Safe.** `pos_tills.safe_account_id`: an active CASH account of the same company whose GL account is not
the company CASH account. Till create/update accept `safeAccountUid` (null clears); the till DTO returns
`safeAccountUid`, `safeAccountName`. The session DTO also returns `safeAccountName` (null = no safe).

**A-2. Safe drop.** `POST /api/v1/pos/sessions/uid/{uid}/safe-drops` `{amount, note?, authorisedByUid?}`, permission and
approval exactly as a PAID_OUT. Posts DR safe / CR company CASH. A payout row of type SAFE_DROP. Refused when the
till has no safe. SAFE_DROP is refused on `/payouts`.

**A-3. Float top-up.** `POST .../top-ups`, same body, and an approver holding `POS.SESSION.RECONCILE` is required
(the caller, or `authorisedByUid`). Posts DR company CASH / CR safe. `GET .../top-ups` lists them.
Expected cash = float + top-ups + cash sales + cash debt receipts - payouts (safe drops included).

Both calls need an `Idempotency-Key` header and replay the first result (`pos_expense_idempotency`, a prefixed key).
The cash book shows both as transfers.

**A-4. X and Z reads** gain `safeDropTotal`, `topUpTotal` and `counts`. `payoutSubtotals` carries SAFE_DROP only when it
is not zero, and never top-ups: older tills print every entry there as cash out.

**A-5. Close** accepts `counts: [{tenderType, amount, denominations?: [{value, quantity}]}]`. The CASH amount must equal
`countedCashAmount`, and denominations must add up to their amount. The system amount per tender is stored beside it.
COMPLIMENTARY is not counted. A non-cash difference is shown, not posted. The server does not refuse a close without
counts, since older tills cannot send them; the new till asks for denominations when the setting is on.
The session DTO always carries `safeAccountName`, `counts` and `countByDenomination` (from the company's setting, as a
cashier cannot read the settings), even when null: the till recognises a new server by them. `systemAmount` in `counts`
is null for a caller who may not reconcile.

**A-6. Reconcile** accepts `varianceReason`. When the difference is above the tolerance a reason is required; `notes`
counts as one, for older tills. The cashier of the shift is refused unless the setting allows it (root too).
`reconciled_by` is filled. The session DTO returns `varianceReason`, `reconciledByName`, `counts`, and
`needsVarianceReason` only to callers who may reconcile. Expected and variance are hidden from callers who may not.

**A-7. A shift per cashier.** Opening a second shift while the cashier has one open on another till of the company is
refused. A shift opened offline is never refused.

**A-8. Manual REFUND payouts** are refused: a refund goes through a return, which posts.

**A-9. No double booking.** A Cash Count on an account that backs tills cannot be reconciled while closed shifts of
those tills are not reconciled.

**A-10. Bank deposits** (cashbank module), `CASH.DEPOSIT.RECORD`:
`POST /api/v1/cash/deposits` `{depositDate, slipNumber, fromAccountUid, bankAccountUid, amount, note?, sessionUids?: []}`;
`GET /api/v1/cash/deposits?companyId&branchId?&from?&to?&page&size` and `GET .../uid/{uid}` (`CASH.VIEW` or the record permission);
`GET .../open-sessions?companyId&branchId?` = closed shifts in no deposit
`{uid, sessionNumber, tillName, cashierName, closedAt, countedCashAmount, safeDropTotal}`.
One transaction records the document, its shifts and the ordinary cash transfer. Numbers BDP-0001. The same slip
number twice on one bank account is refused.

**A-11. Settings.** Sales settings read/update gain `posCountByDenomination`, `posVarianceTolerance`, `posAllowSelfReconcile`
(absent = unchanged).

## B. A second person (G-23)

**B-1. Pending operations.** Module `approvals` owns `pending_operations`. A document module supplies a
`PendingOperationHandler` bean (type, permission, validate -> summary/amount/currency, post -> uid), so approvals never imports a
document module. Types: `SUPPLIER_PAYMENT`, `PAYMENT_RUN`, `MANUAL_JOURNAL`.
One policy, `SUPPLIER_PAYMENT`, covers both ways of paying a supplier.

- `GET /api/v1/pending-operations/required?documentType&amount&branchUid?` -> `{required}`
- `POST /api/v1/pending-operations` `{documentType, payload}`: payload is the body of the normal endpoint
- `GET /api/v1/pending-operations?companyId&status?&documentType?&page&size`, `GET .../uid/{uid}`
- `POST .../uid/{uid}/post` once the engine says APPROVED, `POST .../uid/{uid}/cancel` by the maker

Row: `{uid, documentType, summary, amount, currency, status, approvalStatus, approvalRequestUid, createdByName, createdAt, postedUid, postedByName, postedAt, payload}`.
Every call checks the handler's own permission; `GET .../uid/{uid}` also accepts `APPROVALS.DECIDE`, read only, for a request in one of the approver's branches. With an active policy matching the amount, the normal endpoint answers
409 "needs approval". Posting revalidates everything through the normal service. A rejected request marks the row REJECTED.
Posting twice returns the first result.

**B-2. Holes closed.** The submitter cannot approve their own purchase order, and the order's own approve button settles the
engine's request. A sales order over the threshold needs an APPROVED request: RECALLED or CANCELLED no longer pass, and
it can be submitted again.

**B-3. Not the maker.** One shared rule for reversing a supplier payment or a customer receipt, posting a stock count and
paying out payroll. Same root rule as payroll today.

**B-4. Report.** `GET /api/v1/reports/access/duty-conflicts?companyId` (`AUDIT.VIEW`) and `/export` (CSV): users holding both sides of
a fixed list of conflicting permissions: `{userUid, username, displayName, conflictCode, title, permissionA, permissionB, viaRoles[]}`.

**B-5. Alert.** The "approval waiting" alert goes to `APPROVALS.DECIDE`.

## C. Stock, credit, VAT (G-24, G-25, G-20)

**C-1. Adjustments.** For web, phone and import alike: a decrease with reason DAMAGE, EXPIRY, SHRINKAGE or OTHER is
refused and points to Write-offs. Serial-tracked products are exempt (write-offs do not take serials yet) but need `STOCK.COUNT.POST`.
Every other correction, up or down, needs `STOCK.COUNT.POST`. OPENING_STOCK cannot decrease and posts to opening balance
equity. `GET /api/v1/stock/adjustments/reasons` -> `[{code, allowIncrease, allowDecrease}]` for the caller.

**C-2. Write-offs** accept SHRINKAGE.

**C-3. Credit.** `PUT /api/v1/customers/uid/{uid}/credit` `{creditLimitAmount?, creditLimitCurrency?, onHold, holdReason?}` with
`CUSTOMER.CREDIT.MANAGE`; a hold needs a reason; the audit row carries old and new values. Create, update and import: a limit that differs
from the stored one needs the same permission, an unchanged one is accepted. Customer DTO gains `onHold`, `holdReason`.
A hold is checked when an invoice with an unpaid part is finalised, with the existing credit override.

**C-4. Exposure** adds confirmed orders not yet invoiced, deliveries not yet invoiced, unpaid draft invoices and finalised
invoices not yet in receivables, each counted once and never the document being checked.

**C-5. VAT.** A return cannot be opened or filed when an earlier month after the company's first return has none. The filing journal
uses the company currency.
