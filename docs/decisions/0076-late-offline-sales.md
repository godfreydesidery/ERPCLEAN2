# ADR-0076: Booking offline sales that sync after their shift closed

- **Status:** Accepted (2026-12-23). The owner approved Option A with a manual **Post sale** button.
- **Amends:** ADR-0068 D-5 (held sales) and D-8 (review list).
- **Gap:** G-15 in `BUSINESS-GAP-REVIEW-2026-12-22.md` (INT-G10), tracked in #503.

## Context

An offline sale is posted when the till syncs. If its shift was **already closed on the server** by
then, the sale is held instead (`PosOfflineSaleIngestor.offlineRuleViolation`: "The shift this sale
was rung in was already closed on the server.") and put on the manager's review list as `HELD`. The
manager can only **acknowledge** it. Nothing ever books it.

This happens when a shift is closed while one of its sales is still waiting on the till: a remote
till close from OrbixHQ, a supervisor closing the shift on another device, or the cashier closing
online before the queue had finished syncing.

The result today:

- **Revenue, VAT and COGS are never booked.** Stock does not go down.
- **The cash is in the drawer, so it was counted at close.** Expected cash did not include the sale,
  so the difference was posted as **cash over** (`POS_CASH_OVER`, ADR-0029 D-4). That is income in
  the wrong place and no VAT.
- Mobile-money and card tenders on such a sale are not booked at all.

ADR-0068 deliberately said a held sale is "never silently posted or dropped", so that a person looks
at it. That still holds below. What is missing is a way for that person to **book** it.

## Options

**A. Book it into its own (closed) shift, and move the cash out of "cash over". (Recommended)**
A manager presses **Post sale** on the held row. The sale is booked exactly as a normal offline sale
would have been: same lines and prices as rung, `finalised_at` = the time it was sold, linked to the
shift it was rung in. Because that shift's cash was already counted, the cash part is then moved out
of the over/short account with one extra journal:

| Journal | Debit | Credit |
| --- | --- | --- |
| The sale (normal posting) | Cash 11,800 | Revenue 10,000, VAT 1,800 |
| Cash reclass (new, cash tenders only) | Cash over/short 11,800 | Cash 11,800 |
| **Net effect** | **Cash over/short 11,800** | **Revenue 10,000, VAT 1,800** |

So the earlier "cash over" turns into revenue and VAT, and Cash is unchanged (it was already right,
because the money was counted). If the cash was **not** in the drawer (no over was posted at close),
the same entries leave a **shortage** on the over/short account. That is correct: it shows money is
missing for a sale that really happened.

Mobile-money and card tenders on the sale post normally (their routing is #491); no reclass.

**B. Book it into the till's current open shift.**
Simpler, but that shift's expected cash goes up by money that is not in its drawer. The current
cashier shows short and the earlier one stays over. The two cancel in the GL, but each cashier's
figures are wrong. Not recommended.

**C. Reopen the closed shift and count again.**
Not workable: the cash has usually been banked, and closed shifts are append-only.

## Decision: Option A, manual Post sale

1. **Scope:** only `HELD` rows held because their shift was already closed. Identify them by the
   row's linked shift (`pos_session_id`) being closed, not by matching the stored reason text. On
   **Post sale**, re-run the other offline rules against the stored sale. Rows held for anything
   offline selling never allows (credit sale, not the walk-in customer, till not allowed offline,
   future time) stay **acknowledge only**, as today.
2. **Action:** **Post sale** on the review list. Permission `POS.OFFLINE.REVIEW` (existing code; no
   new permission). A confirm dialog explains: "This books the sale into its own shift and moves
   TZS X out of cash over." Audited.
3. **Booking:** reuse the offline ingest path with the stored `held_request`, skipping only the
   "shift already closed" rule. All other offline rules and review flags still apply
   (`PRICE_DIFFERENCE`, `NEGATIVE_STOCK`, `BELOW_COST`, and `CLOSED_PERIOD`, which goes to the existing
   posting-exception flow). Same idempotency key as the original sync, so a double click or a later
   re-sync returns the same invoice.
4. **Cash reclass:** one journal per posted sale, for its cash tenders only, dated the shift's
   close date and referencing the session and invoice: CR Cash, and DR the variance accounts in this
   order. First `POS_CASH_OVER`, up to the over still unexplained on that shift (the shift's positive
   variance minus the cash of late sales already posted into it). Then `POS_CASH_SHORT` for any
   remainder, so money that was never in the drawer shows as a shortage. The cash book nets to zero
   for this sale.
5. **Review row:** acknowledged automatically, with the note "Posted as INV-…". The invoice already
   carries the offline number, so the link needs **no schema change**. The `HELD` row keeps
   `sales_invoice_id` NULL, as its CHECK requires.
6. **Shift report:** the closed shift keeps its counted figures. Its report adds a derived
   **"Late synced sales"** line (invoices linked to the shift with `synced_at` after the shift's close
   time) and the adjusted over/short. This is derived, with no new column.
7. **Web:** a **Post sale** button on held rows with this reason; the POS sync screen keeps showing
   "held — a manager will post it".

## Owner decisions (2026-12-23)

1. **Option A:** approved.
2. **Manual Post sale:** approved. Nothing is booked automatically.
3. **Permission:** `POS.OFFLINE.REVIEW` alone (the proposed default; the owner did not ask for more).
4. **Variance account:** cash over first, up to the shift's remaining over, then cash short (rule 4
   above; the proposed default).

## Consequences

- No migration and no new permission code.
- Past held sales can be posted the same way once this ships. Their shift's close date may be in a
  closed fiscal period, in which case the GL goes to the posting-exception flow as usual.
- The owner sees late sales on the shift report instead of an unexplained "cash over".
