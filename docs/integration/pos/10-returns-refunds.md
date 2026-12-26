# Returns & Refunds

This section explains how an external POS client handles **returns** (giving stock back and crediting the
customer) and **refunds** (paying cash back out of the till) at the POS surface, and where the back-office
return path still applies.

Read the shared contract first (envelope, auth, error table, pagination, idempotency). This page only adds
the returns/refunds specifics and references the shared contract instead of repeating it.

> **TL;DR**
> A POS sale **can** be reversed at the till: `POST /api/v1/pos/sales/uid/{uid}/reverse` (body `{ "reason": "…" }`,
> permission `POS.SALE.VOID`, **204 No Content**) performs a **whole-invoice reversal** — it reverses
> revenue/VAT/cash, reverses the stock issue and inventory valuation (DR Inventory / CR COGS), and the
> reversed sale automatically drops out of the session's expected cash at X/Z-read. Shipped in
> **commit `f08fb08` (ADR-0042 D-2)**. Preconditions: the invoice must be **POS-origin** and its
> originating **session still OPEN** (and the invoice FINALISED), else **409** — a sale whose session has
> already been closed/reconciled is handled by the back-office invoice void on `/sales-invoices`.
> **Partial / line-level refunds ship in §1b** (`POST /pos/sales/uid/{uid}/returns`, ADR-0072): cash from the drawer, same authorisation; after one the whole-sale reverse is refused.
> The order-to-cash `POST /api/v1/sales-returns` (stock-in + COGS reversal + AR credit note) still exists
> for **delivery-backed** invoices, but a pure POS cash sale has no delivery, so use the POS `/reverse`
> endpoint for those. A cash-drawer **payout** of type `REFUND`
> (`POST /api/v1/pos/sessions/uid/{uid}/payouts`) remains available for ad-hoc till cash-outs that are
> *not* tied to a specific sale (it adjusts expected cash for reconciliation but does **not** touch stock,
> GL revenue, or AR). See "What this means for a POS client" below.

---

## 1. The four things that are easy to confuse

The backend has four distinct, non-overlapping concepts. A POS client developer must keep them apart:

| Concept | Endpoint | What it actually does |
|---|---|---|
| **POS sale** | `POST /api/v1/pos/sales` | Creates + finalises a fully-paid **DIRECT** invoice tagged to the session (single CASH payment, or split/non-cash tenders — see the sale page). Server-authoritative pricing. |
| **POS sale reversal** | `POST /api/v1/pos/sales/uid/{uid}/reverse` | **The POS refund/void.** Whole-invoice reversal of a POS sale: reverses revenue/VAT/cash, reverses the stock issue + valuation (DR Inventory / CR COGS), and drops the sale out of the till's expected cash. Requires the originating session to still be OPEN. Perm `POS.SALE.VOID`. **204**. (ADR-0042 D-2, commit `f08fb08`.) |
| **Sales return / RMA** | `POST /api/v1/sales-returns` | Office-side. Returns stock, reverses COGS, raises an AR **credit note**. Requires a **delivery** + delivery lines — so it serves the order-to-cash flow, not pure POS cash sales. |
| **POS cash payout (`REFUND`)** | `POST /api/v1/pos/sessions/uid/{uid}/payouts` | A cash-drawer ledger line only, **not** tied to any sale. Adjusts the session's expected cash for X/Z reconciliation. **No stock, no GL revenue reversal, no AR, no link to any invoice or product.** Use it for ad-hoc till cash-outs, not for reversing a recorded POS receipt. |

So the POS surface **does** now have a first-class reversal: a POS `SalesInvoiceDto` (by its uid) can be
reversed via `POST /api/v1/pos/sales/uid/{uid}/reverse` (Section 1a). What is **still** missing:

- (closed by §1b — a partial / line-level POS refund now exists; it was deferred by ADR-0042 until it needed a
  credit-note-by-line path);
- a reversal of a POS sale whose **session has already closed/reconciled** — that is a back-office invoice
  void on `/sales-invoices`, where the cash difference is a reconciled-variance matter (see Section 1a
  preconditions). Its **items** can be returned on a later shift when the company allows it (Section 1b.7).

`PosSaleController` (`com.erp.api.PosSaleController`) now exposes **two** mappings: `POST /api/v1/pos/sales`
(`processSale`) and `POST /api/v1/pos/sales/uid/{uid}/reverse` (`reverseSale`). `PosSessionController`
(`com.erp.api.PosSessionController`) exposes open / get / list / **payouts** / close / x-read / reconcile.
`POST /api/v1/pos/sales` also accepts an optional `Idempotency-Key` header to safely retry (see the shared
contract — idempotency is now **provided** for the sale endpoint, ADR-0042 D-1).

---

## 1a. Reversing a POS sale at the till (the POS refund/void)

This is the POS-native way to refund or void a mis-rung sale. It is a **whole-invoice reversal** that acts
as a full refund.

### Endpoint

`POST /api/v1/pos/sales/uid/{uid}/reverse`

- **Controller:** `PosSaleController.reverseSale` → `PosSaleServiceImpl.reverseSale`.
- **Required permission:** `POS.SALE.VOID`
  (`@PreAuthorize("@perm.scoped(#uid,'invoice','POS.SALE.VOID')")` — scoped to the **invoice** uid). Seeded
  by `R__seed_permissions.sql` as *"Reverse / void a POS sale at the till (refund)"* and, like every
  permission, auto-granted to `ORG_ADMIN`.
- **Path param:** `uid` — the **POS sale invoice** uid (the `uid` of the `SalesInvoiceDto` returned by the
  sale endpoint), e.g. `INV-2026-000042`.
- **Return type:** the controller returns `void` with `@ResponseStatus(NO_CONTENT)` → **HTTP 204**, empty body.

### Request JSON (`com.erp.modules.sales.domain.dto.VoidInvoiceRequest`)

```java
public record VoidInvoiceRequest(
        @NotBlank String reason
) {}
```

```json
{ "reason": "Customer changed mind — full refund, receipt INV-2026-000042" }
```

### What it does (synchronous, single TX)

`PosSaleServiceImpl.reverseSale` re-checks scope and the POS/session preconditions, then delegates to the
invoice void (`SalesInvoiceServiceImpl.voidInvoice`). The reversal:

- reverses **revenue + VAT + cash** — because a POS sale is a cash sale (no AR leg), the cash leg is
  credited back out, so there is **no separate payout** to record;
- reverses the **stock issue** and restores inventory valuation, posting **DR Inventory / CR COGS**;
- causes the reversed sale to **automatically drop out of the session's expected cash** at X-read / Z-read
  — no `REFUND` payout entry is needed for a reversal done this way.

### Preconditions (else 409)

1. The invoice must be **POS-origin** — `origin = POS` **and** it carries a `posSessionId`. A non-POS
   invoice gets `409` ("… is not a POS sale; use the standard invoice void.").
2. The **originating session must still be OPEN** so the till absorbs the cash refund. If that session is
   already `CLOSED` / `RECONCILED`, you get `409` — reverse such a sale via the **back-office invoice void**
   on `/sales-invoices`, where the cash difference is a reconciled-variance matter, not a till refund.
3. The invoice must be **FINALISED** (a POS sale always finalises, so this normally holds).

### Partial / line-level refunds — DEFERRED

ADR-0042 explicitly **defers** partial and line-level POS refunds (they require a credit-note-by-line
path). Today only **whole-sale** reversal exists. To refund part of a basket, reverse the whole sale and
ring a fresh sale for the kept items, per your business policy.

### curl

```bash
curl -i -X POST \
  "$BASE/api/v1/pos/sales/uid/INV-2026-000042/reverse" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{ "reason": "Customer changed mind — full refund" }'
# → HTTP/1.1 204 No Content
```

### Notable errors

| Status | When |
|---|---|
| **400** | `reason` missing/blank (`@NotBlank`); malformed JSON. |
| **401** | Missing/invalid/expired bearer token, or user no longer ACTIVE. |
| **403** | Caller lacks `POS.SALE.VOID`, or is out of scope for the invoice's company. |
| **404** | `uid` does not resolve to a `SalesInvoice` — `NotFoundException.of("SalesInvoice", uid)`. |
| **409** | Invoice is not POS-origin; or its originating session is not `OPEN`; or the invoice is not `FINALISED`. |
| **415** | Wrong `Content-Type`. Always send `application/json`. |

---

## 1b. Returning items of a POS sale (refund by item)

Shipped by [ADR-0072](../../decisions/0072-pos-item-returns.md) (owner-approved 2026-11-21, migration V117).
A **partial** return of chosen lines / quantities of a finalised POS sale. The **refund is always CASH from the
till drawer**, whatever the original tender. The original invoice stays `FINALISED` and unchanged; the return is
its own document (`PRT-0001`, per company). The refund slip is **non-fiscal**. **Online only** — there is no
offline path.

All ids are JSON **strings**; decimals are JSON **numbers**; every response is wrapped in the usual
`{ "data": …, "errors": [], "meta": … }` envelope (shown below as the `data` part only).

### 1b.1 `POST /api/v1/pos/sales/uid/{invoiceUid}/returns` — return items

- **Gate:** `POS.SALE.VOID` **or** `SALES.INVOICE.VOID`, scoped to the sale's company (the reverse endpoint's
  gate; no new permission code).
- **Headers:** `Idempotency-Key: <uuid>` (**send it**, and reuse the SAME value when retrying an ambiguous
  POST — the original return is answered, the cash is not refunded twice). A key used for a different sale is a 409.
- **Success:** **201 Created** with the return.

Request (`PosSaleReturnRequest`):

```json
{
  "reason": "Customer returned the damaged bottle",
  "authorisedByUid": "01J9Z3K2M4N5P6Q7R8S9T0V1W2",
  "lines": [
    { "invoiceLineUid": "01J9Z3A1B2C3D4E5F6G7H8J9K0", "qty": 1 },
    { "invoiceLineUid": "01J9Z3A1B2C3D4E5F6G7H8J9K1", "qty": 0.5 }
  ]
}
```

| Field | Rules |
|---|---|
| `reason` | required, 3-255 chars; recorded on the return, the refund payout and the audit row |
| `authorisedByUid` | the uid returned by a manager step-up (`POST /api/v1/auth/verify-authority`, permission `SALES.INVOICE.VOID`). **Required unless the caller themselves hold `SALES.INVOICE.VOID`**; omitted/ignored for a supervisor. Re-verified server-side (real, active, different user who holds the code in the sale's company) |
| `lines[]` | required, non-empty; each **sold** line at most once; `invoiceLineUid` comes from `GET /api/v1/sales-invoices/uid/{uid}/lines` |
| `lines[].qty` | > 0, at most 6 decimals, in the **sold line's own unit**, and at most the quantity not yet returned (`quantity - qtyReturned`) |

Response `data` (`PosSaleReturnDto`):

```json
{
  "id": "812",
  "uid": "01JA0R3T4U5V6W7X8Y9Z0A1B2C",
  "returnNo": "PRT-0001",
  "companyId": "1",
  "branchId": "2",
  "sessionUid": "01J9Z0S1E2S3S4I5O6N7U8I9D0",
  "invoiceUid": "01J9Z2I1N2V3O4I5C6E7U8I9D0",
  "invoiceNumber": "INV-0042",
  "reason": "Customer returned the damaged bottle",
  "netAmount": 1000,
  "discountAmount": 0,
  "vatAmount": 180,
  "grossAmount": 1180,
  "currency": "TZS",
  "refundTender": "CASH",
  "payoutUid": "01JA0P1A2Y3O4U5T6U7I8D9Z0A",
  "authorisedBy": "Jane Manager",
  "createdByName": "Asha Cashier",
  "createdAt": "2026-11-21T09:14:03.512Z",
  "lines": [
    {
      "id": "1530",
      "uid": "01JA0L1I2N3E4U5I6D7Z8Z9A0B",
      "lineNo": 1,
      "invoiceLineUid": "01J9Z3A1B2C3D4E5F6G7H8J9K0",
      "productId": "30",
      "productCode": "SKU-001",
      "productName": "Widget",
      "unitName": "Pieces",
      "qtyReturned": 1,
      "netAmount": 1000,
      "discountAmount": 0,
      "vatAmount": 180,
      "grossAmount": 1180
    }
  ]
}
```

`grossAmount` is **the cash to hand the customer**. `authorisedBy` is null when a supervisor acted on their own
authority. Amounts are pro-rated from the sold line (net, discount, VAT); the return that takes a line's last unit
takes the exact remainder, so several partial returns always add up to what was paid.

### 1b.2 `GET /api/v1/pos/sales/uid/{invoiceUid}/returns` — the "Return items" screen and the receipt

Gate: `POS.SALE.CREATE`, `POS.SALE.VOID` or `SALES.INVOICE.VOID`, scoped to the sale's company.

```json
{
  "invoiceUid": "01J9Z2I1N2V3O4I5C6E7U8I9D0",
  "invoiceNumber": "INV-0042",
  "hasReturns": true,
  "returnedGross": 1180,
  "returnable": true,
  "returnBlockedReason": null,
  "lines": [
    {
      "invoiceLineUid": "01J9Z3A1B2C3D4E5F6G7H8J9K0",
      "lineNo": 1,
      "productId": "30",
      "productCode": "SKU-001",
      "productName": "Widget",
      "unitName": "Pieces",
      "qtySold": 3,
      "qtyReturned": 1,
      "qtyRemaining": 2,
      "grossAmount": 3540,
      "grossReturned": 1180
    }
  ],
  "returns": [ { "...": "PosSaleReturnDto, as above (payoutUid is null in this list)" } ]
}
```

`returnable=false` carries a friendly `returnBlockedReason` ("This sale was already reversed…", "…till session is
closed…", "Every item on this sale has already been returned."). It is advisory — the POST re-checks everything.

### 1b.3 `GET /api/v1/pos/returns/uid/{returnUid}` — reprint a refund slip

Same gate as 1b.2 (no invoice scope; resolved inside the caller's active company). Returns the `PosSaleReturnDto`
of 1b.1 (including `payoutUid`).

### 1b.4 What the sale / receipt DTOs now carry (for hiding *Reverse*)

`GET /api/v1/sales-invoices/uid/{uid}` and the till's list (`GET /api/v1/sales-invoices?finalisedFrom=…`) return
the usual `SalesInvoiceDto` plus two additive fields:

| Field | Meaning |
|---|---|
| `hasReturns` | `true` once **any** item return exists on the sale. **Hide *Reverse*** (the server refuses it) and offer *Return items* |
| `returnedGross` | cash refunded by item returns so far (0 when none) |

`GET /api/v1/sales-invoices/uid/{uid}/lines` returns each `SalesInvoiceLineDto` plus `qtyReturned` (0 when none);
remaining returnable = `quantity - qtyReturned`. `grossTotalAmount` is **unchanged** — net of returns is
`grossTotalAmount - returnedGross`.

### 1b.5 Errors (the message is user-safe: show `errors[0]`)

| Status | When |
|---|---|
| **400** | malformed body; `reason` shorter than 3; empty `lines`; the same sold line twice; qty <= 0 or > 6 decimals |
| **403** | a cashier returning items of **another cashier's** session without supervisor authority; or `authorisedByUid` missing / not a genuine supervisor ("This refund needs a supervisor's approval…"). Refusals are audited |
| **404** | unknown invoice uid |
| **409** | not a POS sale · sale already reversed · **session not OPEN** · a selected line not on this sale · "Only 2 of Widget can still be returned." / "Widget has already been fully returned." · AR allocations exist · sale not paid in full at the till (credit sale) · complimentary sale (nothing paid) · "There is nothing to refund for the selected items." · idempotency key in flight / used for another sale |

### 1b.6 Side effects (for the back office, all in one transaction + the outbox)

A REFUND `pos_session_payouts` row (expected cash at cash-up drops by the refund; X/Z-read shows it as a refund
payout and turnover nets it), then `POS.SALE.RETURNED` → stock put back at the original issue cost (Dr Inventory /
Cr COGS), a `SALES_REVERSAL` journal under the **return's** uid (Dr Revenue, Dr VAT, Cr Cash) and the matching
cash-book `SALE_REFUND` row. After any item return, `POST …/reverse` and the back-office void of that sale answer
**409** "Some items on this sale were already returned. Return the remaining items with Return items."

### 1b.7 Returning on a later shift, and damaged goods ([ADR-0080](../../decisions/0080-later-shift-returns-exchange-damaged.md))

A company can let a **later** shift take items back for a number of days after the sale
(`GET /api/v1/sales-settings/by-company/{uid}` → `posReturnDays`, 0 = off). Everything here is additive: leave the
new fields out and §1b.1 to §1b.6 apply unchanged.

- **`GET …/returns?sessionUid=<your open session>`**. Send it when the sale's `posSessionId` is not your own. The
  answer gains `refundSessionUid` (the session that would pay) and `damagedAllowed` (the branch has a quarantine
  location). Offer the return only when `returnable` is true and `refundSessionUid` is your own session.
- **`POST …/returns`** accepts two more optional fields: `sessionUid` (your own open session) and
  `lines[].disposition` (`SELLABLE` or `DAMAGED`, default `SELLABLE`). While the company has the setting off,
  `sessionUid` is ignored.
- The refund is paid from, and reported on, **your** session. The session that made the sale does not change.
- The return DTO gains `lines[].disposition` and `exchangeInvoiceUid`.

More **409** messages: "This sale is too old to return at the till. Items can be returned up to 7 days after the
sale." · "This sale was made at another branch. Its items can only be returned there." · "Your till session is
closed. Open a till session, then return the items." · "This branch has no quarantine location for damaged goods. …"
A session that is not your own is a **403**, for a supervisor too.

---

## 1c. Exchanging items for a new sale

`POST /api/v1/pos/sales/uid/{invoiceUid}/exchanges`: the return and the new sale are saved together or not at all.

- **Gate:** `POS.SALE.CREATE` **and** (`POS.SALE.VOID` **or** `SALES.INVOICE.VOID`), scoped to the sale's company.
- **Headers:** `Idempotency-Key`, used exactly as for a return.
- **Body:** `items` is the body of §1b.1. `sale` is the body of `POST /api/v1/pos/sales`, on the same session as the
  refund.

```json
{
  "items": {
    "reason": "Wrong size",
    "authorisedByUid": "01J9Z3K2M4N5P6Q7R8S9T0V1W2",
    "sessionUid": "01J9Z0S1E2S3S4I5O6N7U8I9D0",
    "lines": [ { "invoiceLineUid": "01J9Z3A1B2C3D4E5F6G7H8J9K0", "qty": 1 } ]
  },
  "sale": {
    "sessionUid": "01J9Z0S1E2S3S4I5O6N7U8I9D0",
    "customerId": "12",
    "currency": "TZS",
    "lines": [ { "productId": "31", "unitId": "4", "quantity": 1 } ],
    "tenders": [ { "tenderType": "CASH", "amount": 1000 } ]
  }
}
```

**`tenders` holds only what the customer pays on top.** The server counts the refund towards the new sale. Leave
`tenders` out when nothing more is due. Card and mobile money may not be more than the difference.

Response `data`: `itemReturn` (as §1b.1), `sale` (`SalesInvoiceDto`), `refundAmount`, `newSaleTotal`, `difference`
(new total less refund) and **`cashToHand`**, the cash to give the customer now.

Errors are those of the return (403, 404, 409) and of the sale (409, 410, 422 with a `code`). Whatever the error,
nothing was saved. Refused as **409**: a sale on account, a complimentary tender, another currency, another session.

---

## 2. Why you cannot run a POS sale through `/api/v1/sales-returns`

> The POS-native reversal in Section 1a is what you use for POS receipts. This section explains why the
> **office-side** `/api/v1/sales-returns` path is *not* an alternative for a pure POS cash sale — it is
> only for delivery-backed order-to-cash invoices.

`POST /api/v1/sales-returns` is the real document-level return. Its request DTO
(`com.erp.modules.sales.domain.dto.CreateSalesReturnRequest`) is:

```java
public record CreateSalesReturnRequest(
        @NotNull String deliveryUid,                 // the DELIVERY being returned (required)
        @NotNull LocalDate returnDate,
        String reason,
        @NotEmpty List<ReturnLineRequest> lines      // at least one line
) {
    public record ReturnLineRequest(
            @NotNull String deliveryLineUid,         // a DELIVERY LINE uid (required)
            @NotNull BigDecimal qtyReturned
    ) {}
}
```

Every line is keyed by a **`deliveryLineUid`**, and the header is keyed by a **`deliveryUid`**. The service
(`SalesReturnServiceImpl.create`) loads the `Delivery` and its `DeliveryLine`s, and enforces
`qtyReturned <= qtyDelivered - alreadyReturned` per delivery line (business rule BR-SO-11).

A **POS sale does not produce a delivery.** `PosSaleServiceImpl.processSale` creates the invoice via
`CreateSalesInvoiceRequest(companyUid, customerUid, null /* no SO */, currency, notes, null)`, stamps
`origin = DocumentOrigin.POS`, and finalises it as a **DIRECT** invoice. There is no `SalesOrder`,
no `Delivery`, and no `DeliveryLine`. So there is no `deliveryUid`/`deliveryLineUid` to pass — meaning a
plain POS cash sale **cannot** be returned via `/api/v1/sales-returns` at all.

> **Practical consequence:** A back-office return through `/api/v1/sales-returns` is only possible for the
> standard order-to-cash flow (Sales Order → Delivery → Invoice), **not** for POS-originated invoices. But
> that no longer leaves POS receipts without a reversal: for a POS sale whose session is still OPEN, use the
> first-class **POS reversal** `POST /api/v1/pos/sales/uid/{uid}/reverse` (Section 1a). For a POS sale whose
> session has already closed/reconciled, fall back to the **back-office invoice void** on `/sales-invoices`
> (a reconciled-variance matter). A partial/line-level refund is deferred (ADR-0042), so model that as a
> reversal-plus-fresh-sale per your business policy.

---

## 3. The other POS-side mechanism: a cash-drawer payout of type `REFUND`

The first-class way to refund a recorded POS sale is the reversal in Section 1a (it both pays the cash back
*and* reverses stock/GL). Separately, the POS session API can record a bare **payout** on the open session
— a till-cash ledger entry for reconciliation that is deliberately **not** an accounting reversal and is
**not** tied to any invoice. Use a `REFUND` payout for ad-hoc cash-outs that do **not** correspond to a
reversible POS sale (e.g. an over-the-counter goodwill cash-back, or a refund of a sale already settled in a
prior, now-closed session). Prefer the Section 1a reversal whenever the sale and its open session exist.

### Endpoint

`POST /api/v1/pos/sessions/uid/{uid}/payouts`

- **Controller:** `PosSessionController.recordPayout`
- **Required permission:** `POS.SESSION.OPEN`
  (`@PreAuthorize("@perm.scoped(#uid,'possession','POS.SESSION.OPEN')")` — scoped to the session uid).
  Note: this is the *same* permission used to open a session, **not** a dedicated refund permission.
- **Return type:** the controller method returns `void`. The body is auto-wrapped by `ApiResponseAdvice`
  into the standard envelope with `data: null` (HTTP 200). There is no payout DTO returned — the created
  payout is *not* echoed back.

### Path parameters

| Name | In | Type | Notes |
|---|---|---|---|
| `uid` | path | string | The **open** POS session uid. Must be `OPEN`, else 409 (see below). |

### Request JSON (`com.erp.modules.sales.domain.dto.PosPayoutRequest`)

```java
public record PosPayoutRequest(
        @NotNull PosPayoutType payoutType,                 // REFUND | PAID_OUT
        @NotNull @DecimalMin("0.01") BigDecimal amount,    // cash paid out, > 0
        @Size(max = 255) String reason
) {}
```

`PosPayoutType` (`com.erp.modules.sales.domain.enums.PosPayoutType`) has exactly two values:

- **`REFUND`** — cash paid out on a POS refund (cash returned to the customer).
- **`PAID_OUT`** — misc cash payout (drawer-to-safe drop / petty-cash payout).

Both types are **outflows**: at X-read / close they are *subtracted* from expected cash. The `REFUND`
type does **not** carry any product, quantity, invoice, or customer reference — the persisted entity
(`PosSessionPayout`) stores only `payoutType`, `amount`, `reason`, the session id, company/branch, and audit
columns. There is **no** stock movement, **no** GL journal, and **no** AR credit produced by a payout.

### Example request

```json
{
  "payoutType": "REFUND",
  "amount": 25000.00,
  "reason": "Customer returned 2x SKU-1180, cash refund (receipt INV-0042)"
}
```

### Success response

The method returns `void`, so the success body is the empty-data envelope (HTTP 200):

```json
{ "data": null, "errors": [], "meta": null }
```

> **Tip:** because nothing is echoed, record the receipt/reason yourself client-side. The payout *is*
> auditable server-side (audit action `POS.SESSION.PAYOUT`), but the API gives you no payout uid in the
> response.

### curl

```bash
curl -i -X POST \
  "$BASE/api/v1/pos/sessions/uid/01HZX9Q7M3K2J8VN4C6B1TFD5R/payouts" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -H "X-Request-Id: $(uuidgen)" \
  -d '{
        "payoutType": "REFUND",
        "amount": 25000.00,
        "reason": "Cash refund for returned goods, ref INV-0042"
      }'
```

### Notable errors

| Status | When |
|---|---|
| **400** | `payoutType` missing/invalid enum value; `amount` null or `< 0.01` (`@DecimalMin("0.01")`); `reason` longer than 255 chars; malformed JSON. Field errors come back as `"field: message"`. |
| **401** | Missing/invalid/expired bearer token, or user no longer ACTIVE. |
| **403** | Caller lacks `POS.SESSION.OPEN`, or is acting outside the session's company scope, or a rejected `X-Branch-Uid`. Generic message — the missing permission is never named. |
| **404** | `uid` does not resolve to a session — `NotFoundException.of("PosSession", uid)`. |
| **409** | Session is not `OPEN` — `ConflictException("Session <number> is not OPEN.")`. You cannot record a payout against a `CLOSED` or `RECONCILED` session. |
| **415** | Wrong `Content-Type`. Always send `application/json`. |

---

## 4. How a `REFUND` payout affects reconciliation (X-read / Z-read)

Payouts only matter at session settlement. From `PosSessionServiceImpl`:

- **Expected cash** at close = `openingFloatAmount + cashSalesTotal − totalPayouts`, where `totalPayouts`
  is the sum of **all** payouts on the session (both `REFUND` and `PAID_OUT` — they are treated identically
  as outflows; `PosSessionPayoutRepository.totalPayoutsForSession`).
- **X-read** (`GET /api/v1/pos/sessions/uid/{uid}/x-read`, perm `POS.SESSION.VIEW`) returns `XReadDto` with
  `totalPayoutsNetAmount` and `expectedCashAmount` reflecting payouts mid-session.
- **Close** (`POST /api/v1/pos/sessions/uid/{uid}/close`, perm `POS.SESSION.CLOSE`) computes
  `varianceAmount = countedCashAmount − expectedCashAmount`.
- **Reconcile / Z-read** (`POST /api/v1/pos/sessions/uid/{uid}/reconcile`, perm `POS.SESSION.RECONCILE`)
  posts only the *variance* journal (POS_CASH_OVER / POS_CASH_SHORT). A `REFUND` payout itself never posts
  revenue/COGS/AR reversal — it just reduces the cash the till is expected to hold.

So a `REFUND` payout keeps the cash drawer honest at Z-read, but the *merchandise/accounting* side of the
refund (stock back in, revenue/VAT reversal) is **not** handled by it. If you need those effects for a POS
receipt, use the **POS reversal** (Section 1a) — it handles cash *and* stock/GL, and the reversed sale drops
out of expected cash on its own (so you do **not** also record a `REFUND` payout for it). The back-office
return path (Section 5) remains for order-to-cash deliveries only, and is unavailable for pure POS invoices
(Section 2).

---

## 5. For reference: the office-side return for order-to-cash deliveries

This is the document-level return for the **order-to-cash** flow (Sales Order → Delivery → Invoice). It is
documented here so you know what exists and why a POS client cannot drive it for POS-originated invoices
(which have no delivery — see Section 2). For POS receipts, use the POS reversal in Section 1a instead. Use
this endpoint only for order-to-cash deliveries.

### Endpoint

`POST /api/v1/sales-returns`

- **Controller:** `SalesReturnController.create`
- **Required permission:** `SALES.RETURN.CREATE`
  (`@PreAuthorize("@perm.scoped(#request.deliveryUid(),'delivery','SALES.RETURN.CREATE')")` — scoped to the
  delivery uid). Seeded as *"Create a sales return against a delivery (stock back in + credit note)"*.
- **HTTP status:** `201 Created`.
- **Returns:** `SalesReturnDto` (wrapped in the envelope).

### Request JSON

```json
{
  "deliveryUid": "DLV-2026-000118",
  "returnDate": "2026-06-19",
  "reason": "Damaged on arrival",
  "lines": [
    { "deliveryLineUid": "DLVL-2026-000231", "qtyReturned": 2 }
  ]
}
```

### What it does (synchronous, single TX)

`SalesReturnServiceImpl.create`:

1. Resolves the `Delivery` by `deliveryUid` and `ScopeGuard.assertCanActIn(...)` on its company.
2. Validates each line: `deliveryLineUid` must belong to the delivery; `qtyReturned > 0`; and
   `qtyReturned <= qtyDelivered − alreadyReturned` (BR-SO-11).
3. Creates a `SalesReturn` header directly in **`CONFIRMED`** status with a `RET-####` number
   (`SalesReturnStatus` has `DRAFT` and `CONFIRMED`, but v1 always creates `CONFIRMED`).
4. Publishes a `DELIVERY.RETURNED` outbox event **in the same TX** → stock-in + COGS reversal happen
   **asynchronously** via the outbox poller (same eventual-consistency model as a POS sale's stock/GL).
5. Raises an AR **credit note** *synchronously* (`ArCreditNoteOrigin.RETURN`), unapplied by default, and
   stamps `creditNoteUid` on the return.

### Success response (envelope)

```json
{
  "data": {
    "id": 5012,
    "uid": "SR-2026-000044",
    "companyId": 1,
    "branchId": 3,
    "returnNumber": "RET-0001",
    "status": "CONFIRMED",
    "deliveryId": 9001,
    "deliveryUid": "DLV-2026-000118",
    "salesOrderUid": "SO-2026-000077",
    "customerId": 420,
    "returnDate": "2026-06-19",
    "creditNoteUid": "CN-2026-000019",
    "cogsReversalGlEntryUid": null,
    "reason": "Damaged on arrival",
    "netAmount": 50000.0000,
    "vatAmount": 9000.0000,
    "grossAmount": 59000.0000,
    "currency": "TZS",
    "lines": [
      {
        "id": 7301,
        "uid": "SRL-2026-000061",
        "salesReturnId": 5012,
        "deliveryLineId": 12044,
        "deliveryLineUid": "DLVL-2026-000231",
        "lineNo": 1,
        "productId": 1180,
        "productCode": "SKU-1180",
        "productName": "Widget, large",
        "unitId": 7,
        "unitName": "EA",
        "qtyReturned": 2.0000,
        "qtyReturnedBase": 2.0000,
        "unitPriceAmount": 25000.0000,
        "lineDiscountAmount": 0.0000,
        "lineDiscountPercent": null,
        "vatStatus": "STANDARD",
        "vatRate": 18.00,
        "netAmount": 50000.0000,
        "vatAmount": 9000.0000,
        "grossAmount": 59000.0000,
        "currency": "TZS"
      }
    ]
  },
  "errors": [],
  "meta": null
}
```

### curl

```bash
curl -i -X POST \
  "$BASE/api/v1/sales-returns" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
        "deliveryUid": "DLV-2026-000118",
        "returnDate": "2026-06-19",
        "reason": "Damaged on arrival",
        "lines": [
          { "deliveryLineUid": "DLVL-2026-000231", "qtyReturned": 2 }
        ]
      }'
```

### Read paths (for completeness, perm `SALES.RETURN.VIEW`)

| Method + path | Permission | Returns |
|---|---|---|
| `GET /api/v1/sales-returns/uid/{uid}` | `SALES.RETURN.VIEW` (scoped to the return) | single `SalesReturnDto` |
| `GET /api/v1/sales-returns?companyId={id}&page=&size=&sort=` | `SALES.RETURN.VIEW` | paged `List<SalesReturnDto>` (envelope `meta` populated) |
| `GET /api/v1/sales-returns/for-delivery/{deliveryUid}` | `SALES.RETURN.VIEW` (scoped to the delivery) | paged `List<SalesReturnDto>` for that delivery |

### Notable errors (create)

| Status | When |
|---|---|
| **400** | `deliveryUid` / `returnDate` null; `lines` empty (`@NotEmpty`); a line's `deliveryLineUid`/`qtyReturned` null; a line's `deliveryLineUid` does not belong to the delivery; `qtyReturned <= 0`. |
| **401 / 403** | Auth as per shared contract; 403 if missing `SALES.RETURN.CREATE` or out of scope for the delivery's company. |
| **404** | Unknown `deliveryUid` (`Delivery` not found), unknown `deliveryLineUid`, or the delivery's SO/customer/company missing. |
| **409** | `qtyReturned` exceeds returnable qty on a delivery line (BR-SO-11) → `IllegalStateException`. |
| **415** | Wrong `Content-Type`. |

---

## 6. What this means for a POS client (decision guide)

- **Refund / void a recorded POS sale, session still open:** call
  `POST /api/v1/pos/sales/uid/{uid}/reverse` with `{ "reason": "…" }` (perm `POS.SALE.VOID`, **204**). This
  is the full reversal — cash back **and** stock back in **and** revenue/VAT/COGS reversal — and the
  reversed sale drops out of the drawer's expected cash on its own. Do **not** also record a `REFUND`
  payout for it (Section 1a).
- **Customer wants ad-hoc cash back that is *not* a reversible sale** (goodwill cash-out, or a refund of a
  sale settled in an already-closed session): record a `POST .../payouts` with `payoutType: "REFUND"` so the
  drawer reconciles. Understand this is **cash-only bookkeeping** — it does *not* put stock back, reverse
  VAT/revenue, or credit any AR ledger, and is not linked to any invoice.
- **Refund only part of a POS basket:** there is **no partial / line-level POS refund** — ADR-0042 defers
  it. Reverse the whole sale (above) and ring a fresh sale for the kept items.
- **Reverse a POS sale whose session is already closed/reconciled:** the POS `/reverse` endpoint returns
  `409` in that case. Use the **back-office invoice void** on `/sales-invoices` (a reconciled-variance
  matter), not a till refund.
- **You are doing standard order-to-cash (SO → delivery → invoice), not POS:** use `POST /api/v1/sales-returns`
  with the delivery + delivery-line uids (Section 5). This is the document-level return for delivery-backed
  invoices; it cannot be used for POS invoices (no delivery).
- **Retry safety:** `POST /api/v1/pos/sales` now accepts an optional `Idempotency-Key` header — **always
  send it** and reuse the SAME value on a retry, and the original sale is returned instead of double-posting
  (ADR-0042 D-1; see the sale page / shared contract). A blind retry **without** the header still creates a
  duplicate sale. `POST .../payouts` has **no** idempotency, so a blind payout retry can still duplicate —
  dedupe those client-side. `X-Request-Id` is correlation/logging only and is **not** used for deduplication.
