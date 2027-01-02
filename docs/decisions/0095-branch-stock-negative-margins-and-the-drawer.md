# ADR-0095: One branch at a time, reasons for negative margins, and the drawer at sale completion

- **Status:** Accepted
- **Date:** 2027-01-02
- **Issues:** #597, #598, #599, #600

## Context

Shops asked why weighed goods were rounded on the Sales Report, why margins were negative, why an
upload seemed to change every branch, and why the cash drawer needed a printed receipt to open.

## Decisions

- **D-1 Quantities** print exactly, up to three decimals, without needless zeros. One server helper
  (`ReportExportFormat.quantity`) is used by every stock and sales export.
- **D-2 Margin basis.** Margin stays the sale without VAT, less cost. Each negative row carries a
  likely reason worked out from its own figures (`MarginNote`): nothing charged = given free; not
  negative once VAT is added back = cost may include VAT; otherwise sold below cost. It is a hint: a
  thin price on a VAT item can look the same. Nothing is recalculated, and past costs are not touched.
- **D-3 Typed costs.** Wherever a cost is typed the screen says with or without VAT, and warns when
  the selling price without VAT is below it (`GET /api/v1/cost-basis`, selling price only). Advice,
  never a refusal: selling below cost is sometimes meant.
- **D-4 Stock upload.** The page sends the branch chosen on it, as the `X-Branch-Uid` of those
  requests only; the server checks it like any other branch switch. The sheet carries `Branch Code`,
  and a row for another branch is refused. Sheets without the column still work.
- **D-5 Stock Valuation by branch** now follows the same rule as the other reports (ADR-0003,
  `BranchReadGuard`): a user limited to some branches sees only those. The comparison with the
  accounts is given only for the whole company, which has one stock balance.
- **D-6 Cash drawer.** It opens once, as a sale with cash completes, without printing; optionally for
  every sale. If the signal fails, the sale stands and the first print that works opens it. Reprints,
  gift receipts, reversals, sales found to have gone through earlier, and the later sending of
  offline sales never open it. Before, it opened on the first print, for any way of paying.

## Consequences

No database change. Tills need the new version for D-6. Opening a real drawer has to be checked on
the shop's own printer. The customer display (ADR-0081) is unchanged: it has still not been tried on
a real unit.
