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
