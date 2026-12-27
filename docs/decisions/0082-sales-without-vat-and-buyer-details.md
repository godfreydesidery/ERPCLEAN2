# ADR-0082: Sales without VAT, companies outside VAT, and the buyer on the invoice

- **Status:** Accepted (2026-12-26). **An accountant must confirm D-2 (which band each kind of sale is
  reported in) before go-live.**
- **Gaps:** G-18 (buyer TIN/VRN on documents), G-19 (exempt customers, exports, non-VAT companies).
- **Migrations:** V130 (`sales_invoices` buyer and relief columns), V131 (`companies.vat_registered`).
  Both only add columns.

## Context

VAT followed the product alone. A customer with an exemption certificate and a buyer abroad were
charged 18% like anyone else, although `customers.tax_exempt` had existed for a long time without any
code reading it. A business too small to be registered for VAT could only avoid charging it by marking
every product exempt. Printed invoices showed the customer's name and nothing else, and credit and
delivery notes printed "Customer #12".

## Decision

**D-1. Three facts decide the VAT on a line, in this order.**

| Question | If yes |
| --- | --- |
| Is the company outside VAT (`vat_registered = false`)? | Line is EXEMPT at 0%. The listed price is the price. |
| Is the sale relieved, and the product normally taxed? | Line is untaxed (D-2) and VAT comes out of an inclusive price. |
| Otherwise | The product's own status and rate, as before. |

`LineVatPolicy` answers this for invoices, orders, quotations, restaurant bills and shelf labels.

**D-2. An exempt customer's goods are reported as EXEMPT, an export as ZERO_RATED.** Goods that were
already exempt or zero-rated keep their own band.

**D-3. A certificate number is required.** `tax_exempt` on its own changes nothing. A tick with no
document behind it is not evidence, and a customer import can set the tick without the number.

**D-4. The price resolver quotes the final price.** For a relieved sale it returns the price without
VAT and marks it inclusive, meaning "add nothing". Tills already installed therefore show and charge
the right price without a new build.

**D-5. The reason is fixed on the invoice when the draft is created** (`vat_relief_kind`,
`vat_relief_ref`). Changing the customer later does not change a draft or a finalised invoice.

**D-6. An export is marked on the draft**, with the export document number, by a user holding
`SALES.INVOICE.OVERRIDE`. Existing lines are converted in place, and a fixed discount on the whole
invoice keeps its share of the total. Till sales cannot be exports.

**D-7. A sale rung on an offline till is never relieved afterwards.** The customer has already paid
what the till asked.

**D-8. A company outside VAT claims no input VAT.** A supplier bill or cash payment that carries VAT is
refused with a message to enter the full price as cost. Purchase returns and goods notes work out no
VAT. The tax-rate list reads as zero for such a company because tills calculate from it; the stored
rates are kept.

**D-9. The buyer's name, TIN, VRN and address are copied onto the invoice when it is finalised.**
Invoices finalised earlier keep printing the name only, because today's TIN was not on the original.
A company outside VAT prints "INVOICE", not "TAX INVOICE", unless that invoice did charge VAT.

## Consequences

- Nothing changes for an existing company until someone uses one of these settings.
- Changing `vat_registered` affects new lines only. Finalise or cancel open drafts, orders and
  quotations before switching; lines already on them keep their VAT.
- Debit notes against supplier bills entered before the switch still reverse their VAT.
- A sale by amount to an exempt customer gives more goods for the same money, because the price is lower.
  A label already printed by a weighing scale carries the price with VAT, so the weight worked out from it
  for an exempt customer is higher than the real one. Weigh the goods for that customer instead.
- Not done: exports from the till, and VAT withheld by government buyers.
