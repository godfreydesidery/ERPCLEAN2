# ADR-0086: Offers, bill discount, customer points and gift vouchers

Status: Accepted (owner approval 2026-12-26). Migrations V144 to V146. Issue #495.

This is the contract between server, web and till. Anything a client omits keeps today's behaviour; response fields are only
added. Quantities and money are JSON numbers, ids are strings, entities are addressed by uid. A money action and its journal
commit together or not at all. Every write is audited. Company and branch are proven from the loaded row, never from a parameter.
The server builder records exact field names in the last section in its FIRST commit; web and till build on them.

## Rulings

1. Offers and bill discount are built first, then points and vouchers.
2. One offer per item, the cheapest for the customer. Offers never add up and never come on top of a customer's own price.
   This replaces the ADR-0029 rule that a promotion always beat a quantity price.
3. Without internet only simple price-offs on one item apply.
4. An offer below cost is allowed once by a manager (`SALES.BELOW_COST.OVERRIDE`) when it is saved.
5. Money paid by voucher or points never comes back as cash. Giving refunds as a voucher is a company choice, off by default.
   This changes ADR-0072 ruling 1 for those tenders only.
6. 1 point per 1,000 spent, worth 10; points lapse after 12 months without a purchase, vouchers after 12 months. All three are settings.
   VAT on points and vouchers is to be confirmed by an accountant before a shop switches them on.

## Design

**Offer types** (all in `promotions`)
1. Percent off, amount off, or special price (exist).
2. Buy X get Y: cheapest units free or part-off.
3. N for a price, mix and match.
4. "Spend 50,000, get 5%": type 1 with the existing `min_threshold`, measured on the qualifying goods in the basket.

**When they apply.** Dates, weekdays and hours in the company's time zone. An offer past midnight belongs to the day it started. One branch or all, one customer or all, one group or all. Coupon offers are skipped.

**Quantity prices.** A tier is a list price (source `TIER`). It counts base units, respects `max_qty`, and applies only when that price list priced the line. It never undercuts a branch price.

**Which offer wins: one offer per item, and offers never add up.**
- A customer's contract price or own price list stands; no offer is added.
- Otherwise the customer gets the cheapest of list/branch price, quantity price, or one offer.
- Pick the best single-item offer per line first. A multi-buy replaces those only if it saves more on the whole group.
- Ties: higher priority, then lowest uid.
- Lines with a manager-changed price, service charge and delivery fee never get offers.
- A manual or whole-bill discount comes after offers. The discount limit judges only the manual part.

**Storing it.** Unit price stays the list price. The saving goes into `line_discount_amount`, with the offer's share, id and name in new columns. Multi-buy savings are spread by value over every item in the group, so no line falls to zero.

**Rounding and VAT.** Savings round half-up to the currency; the last line with value takes the remainder. The discount comes off before VAT, as now. Special prices use the price list's VAT basis, and the form says which.

**Whole-bill discount.** Reuse `RestaurantDiscount.spread`, plus a reason. Do not use the invoice's document discount: it has no approval check, and `InvoiceTotalsCalculator:108-121` loses the rounding remainder when the last line is zero.

**Sold by amount.** "Sugar for 500" still charges 500; a single-item offer gives more sugar. No tiers or multi-buy for weighed goods.

**Till flow and old clients**
- New `POST /pos/sales/quote` returns lines, savings, total and `pricedAt`.
- The sale sends `offersVersion`, `expectedTotal` and `pricedAt`. The server honours `pricedAt` for 15 minutes, re-prices, and refuses with `PRICE_CHANGED` if the total differs.
- Clients without `offersVersion` (old tills, old web POS, OrbixHQ quick sale) keep today's prices, so screen and receipt still match.
- Everything sits behind a company switch, off by default. Before switching on, list saved tiers and promotions with the client; they would become live.

**Web invoices.** Offers recompute on each line change. Finalise stops with a message if the total would change. Orders and quotations get quantity prices only.

**Below cost.** Saving an offer lists the items it takes below cost. A holder of `SALES.BELOW_COST.OVERRIDE` may allow it there. Those lines pass at the till only if no manual discount was added.

**Returns.** Refund what was paid for that item. With buy 2 get 1 free, each item is worth two thirds. Points and voucher money go back to points and voucher first; only the rest is cash. Earned points are taken back pro rata.

**Offline.** The price download carries single-item offers with their hours. The till uses its own clock and sends the offer id. Sync re-checks at `soldAt` and flags `PRICE_DIFFERENCE` if wrong. Multi-buy, spend-over, limited offers, points and vouchers need internet, and the till says so.

**Restaurant.** Happy hour goes by the time the item was ordered (the order line's `created_at`), so the bill does not change at 19:00. `combine()` (line 1699) must stop merging items ordered inside and outside the window. Service charge stays on the food total after discount. Old tills are safe here because the server prices the bill.

**Receipts and reports.** Receipt: offer name, "You saved", points earned and balance. New report: offer, times used, saving given, margin, net of returns. The cashier-exceptions and leakage reports must exclude the offer part, or cashiers will be blamed for offers.

**Points (money owed)**
- Named customers only. Earned on money paid, not on points, vouchers, service charge or credit until paid.
- Earning: debit Loyalty Expense, credit Points Owed. Spending is a tender that debits Points Owed, so VAT stays on the full sale. Expiry reverses the expense.
- Expiry: the whole balance lapses after N months without a purchase.

**Vouchers (money owed)**
- Selling one is not a sale and carries no VAT. Debit cash, credit Vouchers Owed, copying `RestaurantDepositServiceImpl.take`. VAT falls due when it is spent.
- Part-use keeps a balance. Only a hash of the code is stored. Expiry moves the balance to income.

## Endpoints

| Call | Permission | Use |
|---|---|---|
| Existing promotions and price-level calls, extended | `SALES.PRICING.RULE.VIEW` / `.MANAGE` | Create, change, stop, list offers; saving answers the items it takes below cost |
| `PUT` sales settings: `offersEnabled` | as sales settings today | Company switch, off by default |
| `POST /api/v1/pos/sales/quote` | `POS.SALE.CREATE` | Lines, savings, total, `pricedAt`; also used by the web POS |
| `POST /api/v1/pos/sales` + `offersVersion`, `expectedTotal`, `pricedAt`, `billDiscount` | as today | Refused with `PRICE_CHANGED` when the total differs |
| Offers report | as the sales reports | Offer, times used, saving, margin, net of returns |
| Customer rewards settings and point corrections | `CUSTOMER.POINTS.MANAGE` | Second part |
| Sell a voucher at the till | `POS.VOUCHER.SELL` | Second part |
| List and cancel vouchers | `SALES.VOUCHER.MANAGE` | Second part |

## Left out for now

- **Coupon codes, "buy A get B", several branches per offer:** a product list and one offer per branch cover most needs.
- **Offers on orders and quotations:** customer and quantity prices cover them.
- **Free-form customer groups and member levels:** `segment` is enough to start.
- **Points per item, points or vouchers offline:** double spending cannot be prevented offline.
- **Stacking offers:** hard to explain, easy to get wrong.

## Exact fields (server builder, first commit)

Money fields are JSON numbers; ids are JSON strings; times are company time (`"17:00"` accepted,
`"17:00:00"` returned); instants are ISO-8601 UTC. Every response is inside `ApiResponse`.
Worked baskets: [0086-offer-samples.json](0086-offer-samples.json) (a server test runs them).

### Switch
`GET/PUT /api/v1/sales-settings`: `offersEnabled` (boolean; absent on PUT = leave alone). It covers
offers, quantity prices and the whole-bill discount. `offersVersion` is `1` everywhere.

### Offers (`/api/v1/pricing-rules/promotions`)
`POST` create, `PUT /uid/{uid}` change (send every field; no `companyUid`, `code`), `DELETE /uid/{uid}`
stop, `GET`, `GET /uid/{uid}`.

Request: `companyUid`, `code`(30), `name`(120), `target`, `targetProductUid`, `targetProductUids[]`,
`targetCategory`, `effect`, `effectValue`, `effectiveFrom`, `effectiveTo`, `priority`,
`targetCustomerUid`, `targetBranchUid`, `targetSegment`, `minThreshold`, `usageLimit`, `couponCode`,
`combinable`, `runDays`, `startTime`, `endTime`, `unitUid`, `buyQty`, `getQty`, `allowBelowCost`.

Response adds: `runDays`, `startTime`, `endTime`, `targetSegment`, `unitId`, `unitUid`, `buyQty`,
`getQty`, `targetProducts[{id,uid,name}]`, `targetCustomerUid`, `targetBranchUid`,
`belowCostAllowed`, `belowCostItems[{productId,productUid,productName,unitName,offerUnitPrice}]`
(create, change, get one; at most 50), `timesUsed`.

| Enum | Values |
|---|---|
| `target` | `PRODUCT`, `PRODUCTS`, `CATEGORY`, `ALL` |
| `effect` | `PERCENT_DISCOUNT`, `AMOUNT_DISCOUNT`, `OVERRIDE_PRICE`, `BUY_X_GET_Y`, `N_FOR_PRICE` |
| `targetSegment` | `RETAIL`, `WHOLESALE`, `GOVERNMENT`, `OTHER` |
| `runDays` | bits: 1 Monday, 2 Tuesday, 4 Wednesday, 8 Thursday, 16 Friday, 32 Saturday, 64 Sunday |

- `effectValue`: percent for `PERCENT_DISCOUNT` and `BUY_X_GET_Y` (100 = free); money per unit for
  `AMOUNT_DISCOUNT` and `OVERRIDE_PRICE`; the price of `buyQty` units for `N_FOR_PRICE`.
- `unitUid` absent = the base unit; for `PERCENT_DISCOUNT` absent = any unit.
- `minThreshold` is allowed with `PERCENT_DISCOUNT` only.
- Hours: `startTime` is included, `endTime` is not. End before start runs past midnight and belongs to
  the start day (dates and `runDays`).
- Money-based offers (and `minThreshold`) apply only to sales in the company currency.
- Errors: 400 with the reason in `errors[]`; 403 when `allowBelowCost` needs
  `SALES.BELOW_COST.OVERRIDE`; 409 for a code already used.

Quantity prices: `POST /api/v1/pricing-rules/tiers` also takes `maxQty` (base units).

### Pricing rules every client relies on
- One offer per line. A contract price, a customer's own price list or a changed price gets none.
- A quantity price replaces `unitPrice` (`priceSource` = `TIER`); an offer never does: `unitPrice`
  stays the list price and the saving is `offerDiscount`, part of `lineDiscountAmount`.
- A multi-buy replaces the best per-line prices only when it saves strictly more; its saving is spread
  by value over every matching line.
- Savings round half-up to the currency; the last line with value takes the remainder.
- Order: offer, then the line discount typed by the cashier, then the bill discount.

### Till
`POST /api/v1/pos/sales/quote` (`POS.SALE.CREATE`), records nothing.
Request: `sessionUid`, `customerId`, `currency`, `lines[]` (exactly the sale's lines),
`billDiscount?`.
Response: `offersEnabled`, `offersVersion`, `pricedAt`, `currency`,
`lines[{lineNo, productId, unitId, productName, unitName, quantity, unitPrice, priceInclusive,
priceSource, offerId, offerName, offerDiscount, lineDiscount, net, vat, gross}]`, `offerSaving`,
`billDiscountAmount`, `net`, `vat`, `gross`. `offerSaving` and `billDiscountAmount` include VAT;
`unitPrice`, `offerDiscount`, `lineDiscount` are in the price's own VAT basis.

`POST /api/v1/pos/sales` also takes `offersVersion`, `expectedTotal` (the quote's `gross`),
`pricedAt` (honoured for 15 minutes), `billDiscount`.
`billDiscount`: `{percent? | amount?, reason, authorisedByUid?}`; `amount` includes VAT; `reason` is
`DAMAGED`, `LOYAL_CUSTOMER`, `BULK_BUY`, `PRICE_MATCH`, `ROUNDING` or `OTHER`.
Without `offersVersion` there are no offers, no quantity prices, and `billDiscount` is refused.

Refusals use the sale's existing 422 body; `data.errorCode`:

| Code | Meaning |
|---|---|
| `PRICE_CHANGED` | The total differs from `expectedTotal`, or an offer just reached its limit. Quote again. |
| `DISCOUNT_APPROVAL_REQUIRED`, `DISCOUNT_APPROVAL_NOT_ACCEPTED`, `DISCOUNT_ABOVE_CEILING` | As for a line discount; also judged for the bill discount |
| `OFFERS_OFF` | `billDiscount` sent while the company switch is off |

Sale and invoice responses add `billDiscountAmount`, `billDiscountReason`, `offerSavingAmount`
(both amounts include VAT), `pointsEarned`, `pointsBalance`. Invoice lines add `promotionId`,
`promotionName`, `promotionDiscountAmount`.

### Web invoices
Offers and quantity prices recompute on every line change. `POST
/api/v1/sales-invoices/uid/{uid}/refresh-offers` (same permission as changing a line) reprices a draft.
Finalise refuses with 409 when the total would change. Orders and quotations: quantity prices only.

### Offline
`GET /api/v1/pos/offers?companyId=` (`POS.SALE.CREATE`): `offersEnabled`, `offersVersion`, `timeZone`,
`currency`, `offers[{id, uid, name, effect, effectValue, priority, allProducts, productIds[], unitId,
anyUnit, effectiveFrom, effectiveTo, runDays, startTime, endTime}]`. Only single-item offers without
threshold, limit, coupon, customer or group, for the caller's branch; categories already resolved.
Sync lines (`POST /api/v1/pos/offline-sync`) add `offerUid` and `offerDiscount`; `unitPrice` stays the
list price. A wrong offer is posted as sold and flagged `PRICE_DIFFERENCE`.

### Restaurant
Bill and quote add `offerSaving`; bill lines add `offerName`, `offerSaving`. `unitPrice` and `amount`
are already less the offer.

### Offers report
`GET /api/v1/reports/offers?companyId=&fromDate=&toDate=&branchUid=` (`SALES.INVOICE.VIEW`):
`currency`, `rows[{offerId, offerUid, code, name, timesUsed, quantity, savingAmount, salesAmount,
costAmount, marginAmount}]`, `totalSaving`, `totalSales`, `totalCost`, `totalMargin`. Net of returns,
company currency, sales and margin without VAT, saving with VAT. Cost and margin are null without
`INVENTORY.VALUATION.VIEW`.

### Points and vouchers (second part)
- `GET/PUT /api/v1/customer-rewards/settings` (`?companyUid=`; `CUSTOMER.POINTS.MANAGE`):
  `companyUid`, `pointsEnabled`, `spendPerPoint`, `pointValue`, `minPointsToUse`,
  `pointsExpiryMonths`, `vouchersEnabled`, `voucherExpiryMonths`, `refundToVoucher`.
- `GET /api/v1/pos/rewards?companyId=&customerId=` (`POS.SALE.CREATE`): `pointsEnabled`,
  `vouchersEnabled`, `refundToVoucher`, `spendPerPoint`, `pointValue`, `minPointsToUse`, `points`,
  `pointsValue`.
- `GET /api/v1/customer-rewards/customers/uid/{customerUid}/points` (`CUSTOMER.VIEW`): `customerUid`,
  `points`, `pointsValue`, `entries[{uid, entryType, points, amount, currency, invoiceUid, reason,
  createdAt}]` (latest 100). `entryType`: `EARNED`, `USED`, `TAKEN_BACK`, `GIVEN_BACK`, `EXPIRED`,
  `ADJUSTED`. `POST` on the same path (`CUSTOMER.POINTS.MANAGE`): `points` (+/-), `reason`.
- `POST /api/v1/pos/vouchers` (`POS.VOUCHER.SELL`, header `Idempotency-Key`): `sessionUid`, `amount`,
  `tenderType` (`CASH`, `MOBILE_MONEY`, `CARD`), `reference?`, `customerId?`. Returns `uid`, `code`
  (shown only here), `last4`, `amount`, `balance`, `currency`, `expiresOn`, `status`. Sending the same
  key again returns the same voucher with a new code; the earlier code stops working.
- `POST /api/v1/pos/vouchers/check` (`POS.SALE.CREATE`): `{code}` returns `last4`, `balance`,
  `currency`, `expiresOn`, `status` (`ACTIVE`, `EXPIRED`, `CANCELLED`).
- `GET /api/v1/sales-vouchers?companyId=&status=&q=` paged and
  `POST /api/v1/sales-vouchers/uid/{uid}/cancel` `{reason}` (`SALES.VOUCHER.MANAGE`). Rows: `uid`,
  `last4`, `kind` (`GIFT`, `REFUND`), `customerName`, `initialAmount`, `balance`, `currency`,
  `expiresOn`, `status` (`ACTIVE`, `USED` = nothing left, `EXPIRED`, `CANCELLED`), `createdAt`. Cancel returns the row plus `cashRefundAmount` (money to hand
  back; only for an unused voucher sold in a shift still open).
- Paying: sale tenders `VOUCHER` (with `voucherCode`) and `POINTS`; `amount` is money. Points must be
  whole (`amount` a multiple of `pointValue`) and the sale must name the customer.
- Returns: request `refundAsVoucher?`; response adds `cashRefundAmount`, `voucherRefundAmount`,
  `pointsRefundAmount`, `pointsTakenBack`, `voucherCode?`, `voucherExpiresOn?`.
  `voucherRefundAmount` is all the money of this return that is on vouchers afterwards: what went back
  on the voucher that paid, plus any new refund voucher. A return sent again with the same key
  follows the rule for selling: same refund voucher, a new code, and the earlier code stops working.
- Restaurant bills take `VOUCHER`, and `POINTS` when the bill names a customer, with the till's
  checks. Tips cannot be paid with either.
- `customerId` is optional on `GET /pos/rewards`.
- Voucher and points money never comes back as cash. It goes back where it came from, including when
  that voucher has since expired or been cancelled: the voucher opens again.
- A sale paid with a voucher or points cannot be exchanged; return the items and ring a new sale.
- X and Z reads carry `vouchers`: `sold[{tenderType, amount}]` (money taken, not sales),
  `cancelledCash`, `used`, `pointsUsed`.
- Error codes: `POINTS_NOT_ENABLED`, `POINTS_CUSTOMER_REQUIRED`, `NOT_ENOUGH_POINTS`,
  `VOUCHERS_NOT_ENABLED`, `VOUCHER_NOT_FOUND`, `VOUCHER_EXPIRED`, `VOUCHER_CANCELLED`,
  `VOUCHER_BALANCE_TOO_LOW`.
