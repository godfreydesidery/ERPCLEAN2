# ADR-0078: IMEI / serial number at sale, and warranty

- **Status:** Accepted (2026-12-26). The owner approved the rules and migrations V122–V125.
- **Issue:** #488.
- **Builds on:** ADR-0009 (outbox), ADR-0010 (stock), ADR-0068 and ADR-0076 (offline sales).

## Context

Serial numbers could be recorded at goods receipt, but nothing used them afterwards. A phone could be
sold without saying which one, a transferred phone stayed "in stock" at the sending branch, and there
was no record to check a warranty claim against.

## Decision

These rules apply only to products marked **serial tracked**. For every other product, requests,
events, postings and screens are unchanged.

1. **No number, no sale.** Each base unit sold or delivered names one number. It must be in stock at
   the location the sale issues from. The quantity must be whole; repeats and sale by amount are refused.
2. **`sold_serials` is the claim.** `stock_serials` changes a moment later, through the outbox, so on
   its own it would let two tills sell one phone. A partial unique index allows one live claim per
   number, and the second sale is refused. A draft invoice with numbers entered also holds a claim.
3. **Release, never delete.** A void or return sets `released_at` and the reason on exactly the units
   named. The row stays as history.
4. **Sales does not write stock.** Events carry the numbers as optional fields; the stock handlers move
   the units. Events written before this release read as "no numbers" and still move the quantity. A
   redelivered event changes nothing twice.
5. **Warranty is a snapshot.** `products.warranty_months` is copied to the sale with the last day
   covered. A later change to the product does not alter sales already made.
6. **Not offline.** The till refuses a tracked item while offline. If an old till sells one anyway, the
   sale is held, and the manager enters the number before **Post sale**.
7. **Transfers name their units.** They leave the sender at dispatch and can be sold by the receiver
   only after it receives them.
8. **Receiving requires numbers.** A number already in stock is refused. A unit bought back after a sale
   returns to stock under the same record.
9. **Existing stock** gets its numbers on **Register IMEI / Serial Numbers**, never more than the units
   on hand. Tracking can therefore be switched on for an item that has stock.
10. **One number per unit.** For a phone with two IMEIs, record IMEI 1.

No permission was added. Lookup needs `STOCK.VIEW`; supplier and cost are sent only to users who may
view goods receipts. Registering needs `STOCK.ADJUST`.

## Refused for now

The server refuses these for a tracked item, with a message, instead of moving a quantity without
knowing which unit moved:

- returning it to a supplier on a purchase return (use a stock adjustment that names the units);
- issuing it to a project or a work order, or selling it inside a kit or recipe;
- selling it on a restaurant order;
- posting a stock count with a difference on it (use an adjustment that names the units).

## Consequences

- Update tills and OrbixHQ before switching tracking on. An old app is refused with a message that
  says to update.
- A goods receipt can no longer be voided once one of its tracked units has been sold.
- Accessories without their own number have no warranty record.
