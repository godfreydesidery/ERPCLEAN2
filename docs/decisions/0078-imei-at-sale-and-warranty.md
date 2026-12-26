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
   on hand at the chosen location of the branch. Tracking can therefore be switched on for an item that
   has stock.
10. **One number per unit.** For a phone with two IMEIs, record IMEI 1.
11. **One spelling.** Numbers are stored trimmed and in upper case. A number recorded in another letter
    case before this release still matches. The exact spelling is tried first, by index; only a number
    with letters that was not found is compared in any case.
12. **Returns count numbers.** One phone out of a pack of three is 0.333333 pack, which is not a whole
    phone. For a line sold by number, the base quantity returned is the count of numbers. The quantity
    sent only has to agree with it, and the last return gives back exactly what is left.

No permission was added. Lookup needs `STOCK.VIEW`; supplier and cost are sent only to users who may
view goods receipts. Registering and removing numbers need `STOCK.ADJUST`.

## Numbers left behind

Before this release nothing issued or moved a number. Every number recorded at a goods receipt is
therefore still "in stock" at the branch that received it, even if the unit was sold or transferred
since. The same happens when tracking is switched off, items are sold, and it is switched on again.
Such numbers block their place: with more numbers than stock, no other unit there can be registered.

- **Remove** (`POST /stock-serials/retire`, same page as registering) takes a number off file at the
  active branch, with a reason, in the audit log. No quantity moves and nothing is posted. It is refused
  for a unit on a sale, a delivery or a draft, and for a unit on a transfer not yet received. The record
  stays, so a unit bought back later returns under it.
- **Registering moves a number** from another place of the company only if that place has more numbers
  than stock, which proves a unit left it unrecorded. It never moves a number that a transfer names or
  that is on a sale or draft. In all other cases the number is refused as already in stock.
- The page warns when an item has more numbers than stock, and says what to do.

Nothing is removed automatically. The counts show how many numbers are wrong, but not which ones.

### Check before an upgrade

Read only. It lists every place with more numbers than stock. Rows with `serial_tracked` true need
attention before phones are sold there. The others matter only if tracking is switched on again.

```sql
SELECT c.name AS company, b.name AS branch, l.name AS location, p.serial_tracked,
       p.code, p.name AS product, COUNT(*) AS numbers_on_file,
       COALESCE(h.quantity, 0) AS stock_on_hand
FROM stock_serials s
JOIN products p             ON p.id = s.product_id
JOIN companies c            ON c.id = s.company_id
JOIN branches b             ON b.id = s.branch_id
LEFT JOIN stock_locations l ON l.id = s.location_id
LEFT JOIN stock_on_hand h   ON h.company_id = s.company_id AND h.branch_id = s.branch_id
                           AND h.location_id = s.location_id AND h.product_id = s.product_id
WHERE s.serial_status = 'IN_STOCK'
GROUP BY c.name, b.name, l.name, p.serial_tracked, p.code, p.name, h.quantity
HAVING COUNT(*) > GREATEST(COALESCE(h.quantity, 0), 0)
ORDER BY p.serial_tracked DESC, c.name, b.name, p.name;
```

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
- Until left-over numbers are removed, a unit sold long ago can still be named on a sale at the branch
  that received it. Run the check above and clean up before switching the tills over.
- Accessories without their own number have no warranty record.
