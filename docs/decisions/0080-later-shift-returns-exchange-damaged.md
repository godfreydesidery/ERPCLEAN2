# 0080 — Till returns on a later shift, exchanges, and damaged goods

- **Status:** Accepted. The owner approved parts 1 and 2 of G-45 and the change to ADR-0072 on 2026-12-26.
  Part 3 (returns in the back office) is on hold and is not described here.
- **Date:** 2026-12-26
- **Changes:** [ADR-0072](0072-pos-item-returns.md) ruling 3 (the selling session must be OPEN), only for a
  company that switches this on.
- **Migrations:** V128 (`sales_settings.pos_return_days`), V129 (`pos_sale_returns.exchange_invoice_uid`,
  `pos_sale_return_lines.disposition`).

## Context

ADR-0072 lets a till take items back only while the shift that sold them is still open. Shops told us this is
not how returns happen: the customer comes back the next day, usually wants another item instead of money, and
sometimes the goods are broken and must not go back on the shelf.

## Owner rulings

1. **Off by default.** It works only when the company sets a number of days. No number, or 0, keeps ADR-0072
   exactly.
2. Only the **branch that made the sale** takes the items back.
3. The refund is **cash**, and a **supervisor always approves**.
4. The refund, the VAT and every report fall on **today's** shift and date. The closed shift never changes.
5. An exchange is **one transaction**: if the new sale fails, nothing is saved. The difference is settled at once.
6. Damaged goods go to the branch's **quarantine** location. If there is none, the return is refused with a clear
   message.

## Decision

### Which shift pays
`POST` and `GET /pos/sales/uid/{uid}/returns` accept `sessionUid`, the till's own open shift. It is used only
when it names a shift other than the one that made the sale **and** the company has set a number of days. In every
other case ADR-0072 runs as before, so an older till, which sends no `sessionUid`, keeps the same-shift rule.

The paying shift must be OPEN, at the sale's branch, and **the caller's own**. That holds for a supervisor too:
cash may only leave a drawer whose cashier is standing at it. The rules live in `PosLaterShiftReturnPolicy`.

The return row, its REFUND payout, expected cash and the X/Z-read all use the paying shift. The reports already
net returns by the return's own date and shift (ADR-0072), so no report changed.

One exception, kept from ADR-0072: the restaurant's **waiter sales** and **bills** reports list whole bills by the
day they were paid, each net of all its returns. A return on a later day therefore lowers the day of the bill in
those two reports, and only there.

### Counting the days
Calendar days in the **company's** time zone. With 7 days, a sale made on the 1st can be returned until the end of
the 8th.

### The whole-sale reverse is unchanged
*Refund / reverse* still needs the selling shift to be open. On a later shift the cashier returns every item
instead, which refunds the full amount, including a line that was sold by amount.

### Damaged goods
A returned line carries `disposition`: `SELLABLE` (also when absent) or `DAMAGED`. Stock first comes back at its
original issue cost, exactly as in ADR-0072. A damaged line is then moved to the quarantine location at the
branch's average cost, like any stock transfer, so it is counted
but cannot be sold. It stays an asset until someone writes it off with a stock adjustment.
If the quarantine location is removed between the return and the stock posting, the posting is retried; the goods
are never put back on sale silently. Damaged goods work on a same-shift return as well and need no setting.

### Exchange
`POST /pos/sales/uid/{uid}/exchanges` takes `{items, sale}`: a return and an ordinary till sale. It runs the
existing return and the existing sale in one transaction, so both keep all their own checks. It also works on the
selling shift, with the setting off.

- The till sends only what the customer pays **on top**. The server adds the refund as cash to the new sale. The
  drawer therefore shows a cash refund out and a cash sale in, and expected cash moves by the difference only.
- There is **one** cash payment on the new sale: the refund plus any cash added. Change is worked out as usual.
- Card or mobile money may pay the difference but never more than it, so it cannot be turned into cash.
- Not allowed: putting the new sale on the customer's account, complimentary, another currency, or another shift.
- That payment's reference is `EXCHANGE <refund>`. The till reads it to print the goods returned apart from the
  cash handed over, on reprints too.
- `exchange_invoice_uid` on the return links it to the new sale.
- The `Idempotency-Key` is stored as `EXC:<key>`. A retry gets the first exchange back. A refused exchange leaves
  nothing behind, so the same key can be used again.
- The till keeps an exchange on the device before sending it, like any sale. If the answer is lost, *Pay* asks
  about it first, so the same basket cannot be sold again. `GET /pos/sales/idempotency/{key}` answers for an
  exchange too, with the new sale.
- A credit customer gets change like anyone else. Till sales now record change for them when cash exceeds the total.

### Permissions
No new codes. Returns keep ADR-0072's gate. An exchange also needs `POS.SALE.CREATE`. The number of days is changed
with `SALES.SETTINGS.MANAGE`.

## Rejected
- *Reopening the closed shift*: it would change a signed-off cash count.
- *A store-credit balance for exchanges*: the owner asked for the difference to be settled at once.
- *Two calls from the till (return, then sale)*: a failure between them gives the money back with no new sale.

## Consequences
- A shift can pay out more in refunds than it sold. A till that takes returns needs enough float.
- The refund slip is still **not a fiscal receipt**. How a return of an earlier day's sale is reported to the tax
  authority must be confirmed with the company's accountant before the setting is switched on.
- VAT is reduced in the period of the return, not of the sale, as in ADR-0072.
- Rolling back to an earlier server: the new columns are ignored. Exchanges already made remain an ordinary return
  and an ordinary sale.

## Verification
`PosLaterShiftReturnPolicyTest`, `PosSaleReturnStockHandlerTest`, `PosLaterShiftReturnIT`,
`SalesSettingsServiceImplTest`, the unchanged ADR-0072 tests, and
`pos_app/test/pos_later_return_exchange_test.dart`.
