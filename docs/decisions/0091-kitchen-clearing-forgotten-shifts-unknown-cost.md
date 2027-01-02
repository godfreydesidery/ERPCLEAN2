# ADR-0091: Kitchen screen clearing, forgotten shifts, and goods with no recorded cost

Status: Accepted (owner approval 2027-01-02). Migrations V154, V155. Extends ADR-0066, ADR-0085, ADR-0024 and ADR-0088.

## Rulings

1. **Kitchen screen.** A paid order leaves the screen 120 minutes after it was sent. A branch can set its own time, 5 to 1440 minutes.
   Unpaid orders are as before: they stay until marked ready, or for 24 hours.
2. **Forgotten shifts.** A till shift open for more than 24 hours is marked on the POS Sessions screen, and raises one alert per shift.
3. **Sales Summary.** Goods that are not kept in stock record no cost when sold. Their cost is unknown, so the group shows a dash and is
   left out of the cost and margin totals. Before, it showed zero cost and a margin of 100%.
4. **Dashboard.** Cost of sales is shown beside revenue and OpEx, so the three add up to net profit.

## Design

**Clearing is display only.** The line is not marked ready. Marking it would put a false time into the kitchen speed report.

**The migrations change structure only.** V154 adds an empty column; empty means the usual time. V155 adds one value to the list of alert
types. Neither adds or changes a row, and both set a lock timeout.

**The alert type is added by the application.** At startup each company that has no `SHIFT_LEFT_OPEN` row gets one. Nothing else is
re-created, and a company that switched the alert off keeps it off. It goes to people with `POS.SESSION.RECONCILE` at the shift's branch.
It can also be sent by email or SMS, when the company chooses so.

**24 hours is fixed,** separate from the company's own limit on how long a shift may sell. A company with no limit still needs the warning.

**What counts as unknown cost.** A sold line with a price, of a product that is goods, is not kept in stock and has no recipe or active bill
of materials, and for which the sale moved no stock. Services have no cost by nature. Recipe dishes take the cost of their ingredients.

## Consequences

- Margins in past periods of the Sales Summary change from 100% to a dash where such goods were sold. Sales figures do not change. One such
  item is enough to make its group's margin unknown, as was already so for stock that was never costed.
- The product's present settings decide, as no sale records whether the product was kept in stock at the time.
- The Sales Report and the Profitability Report still show these goods at zero cost. Changing them was not part of this decision.
- The dashboard figure is worked out on the screen from the three figures the server already sends; the API is unchanged.
