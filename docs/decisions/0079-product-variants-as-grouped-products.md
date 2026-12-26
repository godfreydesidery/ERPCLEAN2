# ADR-0079: Product variants are ordinary products that share a group

- **Status:** Accepted (2026-12-26). The owner approved the rules below and migrations V126 and V127.
- **Issue:** #489 (colour, storage size and similar).
- **Related:** ADR-0007 (products), ADR-0068 (offline till), ADR-0069 (plan limits), ADR-0073 (branch menu and prices).

## Context

A phone or clothing shop sells one item in several colours and sizes. Until now each one had to be
typed as an unrelated product, and the till listed them all as separate search results. Prices,
barcodes and stock are kept per product everywhere: price lists, branch prices, stock moves, cost,
serial numbers, invoices, reports and the offline till.

## Decision

**D-1. A variant is an ordinary product.** It has its own code, name, prices, barcode, cost and
stock. The group only records that the products belong together. Nothing that sells, buys, counts or
values stock knows about variants, so none of it changes.

*Rejected:* a parent product with variant rows below it. Every table and screen that points at a
product would have needed a second key, on a live database.

**D-2. Attributes are shared across the company.** Colour is defined once, with its values, and any
group can use it. A group names one to four attributes. They are fixed when the group is created,
because every variant must have exactly one value for each.

**D-3. New variants are created through `ProductService.create`.** Codes, unique names, audit and
the plan's product limit therefore apply without new rules. One request is all or nothing. Settings
come from a chosen product (unit, VAT, category, tracking, weighing, packs, and which branches sell
it) or from a unit alone. Prices, branch prices, barcodes and stock are never copied.

**D-4. Names are filled in once.** The name starts as the group name followed by the values, and can
be edited before saving. Renaming a value or a group later does not rename products: the old name is
already on receipts and shelf labels.

**D-5. Existing products can be linked and unlinked.** Neither changes the product.

**D-6. The database holds the rules it can.** One group per product, one value per attribute, and no
two variants of a group with the same combination (`variant_key`, the sorted value ids). The service
checks what the database cannot: that the values are the group's own attributes, one each, and that
everything belongs to one company.

**D-7. Archive, not delete.** An archived value or group takes no new variants. Products of an
archived group stay on sale and are shown one by one again.

**D-8. Lists stay one query longer, whatever their length.** The product list, a single product and
the till's catalogue page gain `variantGroupUid`, `variantGroupName` and `attributes`, read in one
query for the page. They are null for a product in no group. A test compares the number of queries
for one variant and for many.

**D-9. The till groups search results only.** Two or more hits of a group show as one row that opens
a picker. A barcode, a full code or a single hit still adds the exact product at once. The group is
kept in the offline catalogue, so the picker works offline.

**D-10. No new permission codes.** Reading needs `PRODUCT.VIEW`, changing needs `PRODUCT.MANAGE`.

## Consequences

- The plan's product limit counts every variant.
- An older till ignores the new fields and lists variants one by one, as before.
- A barcode or a price for one variant is changed on that product, or for several at once on the
  group's page. That page only adds a barcode to a variant that has none.

## Not included yet

Variant columns in the product import, and the picker on the pharmacy and restaurant registers.

The report by variant group followed later: **Stock and Sales by Variant**
(`GET /api/v1/reports/variants`).
