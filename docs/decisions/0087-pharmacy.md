# ADR-0087: Pharmacy: generic names, prescriptions, controlled-medicine register

Status: Accepted (owner approval 2026-12-26). Migration V147. Issue #502.

Insurance is designed but NOT approved for building: it waits for a real insurer's claim form. Nothing in this ADR may depend on it.

This is the contract between server, web and till. Anything a client omits keeps today's behaviour; response fields are only
added. Quantities and money are JSON numbers, ids are strings, entities are addressed by uid. A money action and its journal
commit together or not at all. Every write is audited. Company and branch are proven from the loaded row, never from a parameter.
The server builder records exact field names in the last section in its FIRST commit; web and till build on them.

**[TC]** marks a legal or insurer rule that a pharmacist or accountant must confirm. Nothing marked so may be shown to users as law.

## Rulings

1. A pharmacist (`PHARMACY.PRESCRIPTION.OVERRIDE`) may allow a prescription medicine without a prescription, with a reason. Never for controlled ones.
2. Two people per controlled sale is a company choice (`controlled_second_person`), off by default.
3. Owners may see patient names, but every opening of a patient's history is audited.
4. Without internet, prescription medicines may be sold with typed details; controlled medicines may not.
5. `prescription_action` starts OFF: no shop changes until it is switched on.

## Design

New module `pharmacy`. Sales defines a small interface, `DispensingRules` (check, finalised, voided, returned), and pharmacy implements it. This is the `PendingOperationHandler` pattern, so sales never imports pharmacy. Calls run inside the sale transaction.

**Medicine and search.** `product_medicines` holds generic name, strength, form and class: GENERAL, PRESCRIPTION, CONTROLLED.
- `GET /products` gains `includeGeneric=true`; only new tills and the web send it. A generic match always opens a list, never auto-adds.
- **Equal medicine** = same generic, strength, form and base unit. The till shows in-date stock and price; the dispenser chooses. Nothing is swapped automatically. Suggestions while typing keep spelling the same.
- A pharmacist sets the class **[TC: official lists]**. Unclassified items behave as today.

**Rule per company** (`prescription_action`):
- `OFF` (default): nothing changes.
- `RECORD`: the sale passes and is listed for the pharmacist. Use this until all tills are updated.
- `REQUIRE`: needs a prescription, or an override with a reason. CONTROLLED has no override **[TC]**. Old tills get a clear refusal for these items only.

It applies to counter sales (POS and direct web invoices). Order deliveries to other businesses are exempt; controlled ones still show in the register with the customer's name.

**Prescription.** Patient, prescriber, registration number, facility, date, expiry, lines, repeats.
- Allowed = quantity × (1 + repeats). Remaining = allowed − net dispensed, worked out from append-only rows, never stored.
- Part dispensing is simply a smaller quantity. The next repeat waits for `repeat_interval_days`.
- The prescription row is locked at finalise, so two tills cannot both dispense the last part.
- It cannot be edited after the first dispense: cancel and re-enter.

**Controlled register: one truth.** Quantities are not copied. The register reads `stock_batch_entries` with `stock_movements` and shows a running balance per batch in posting order, so it agrees with stock by construction. Patient, prescriber, dispenser and witness come from `medicine_dispenses`.
- Receipts, transfers, write-offs and counts appear by themselves. "No batch" stock has its own line.
- Stock posts moments after a sale, so sales still waiting are shown separately.
- CONTROLLED forces batch tracking and a batch number at receipt. `controlled_since` is never cleared, so changing the class cannot hide history.
- Balance checks (count against book, two people) are append-only. Differences are fixed by the normal count or write-off.
- Print layout **[TC]**.

**VAT.** Unchanged: full VAT on the sale, per product. The co-payment is not a separate supply. VAT status of medicines, the correct buyer on the receipt, and bad-debt relief **[TC]**.

**Returns.**
- Reversing or voiding a sale restores the prescription quantity in the same transaction.
- Medicines default to the existing `DAMAGED` return option, which goes to quarantine **[TC: resale of returned medicines]**. A reversal returns stock as sellable, so medicines that left the counter then need a write-off.

**Offline.**
- Controlled items are blocked by the new till.
- Prescription items are allowed with typed details, kept only in the encrypted queue. The prescription is created at sync.
- An offline sale is never refused for this, because the goods are gone. It posts and is flagged `NO_PRESCRIPTION`; flag text never names the patient.
- The offline catalogue carries generic name and class.

**Privacy.**
- Patients are a separate table, not customers: many roles hold `CUSTOMER.VIEW`.
- Opening a patient's history is audited, using uids only.
- No patient data in logs, events, BI, OrbixHQ or alerts. Held offline sales return patient fields only to permitted users.
- The new till stops writing patient notes. Old notes are hidden on PDFs and from users without permission; the data is not altered.
- Parked and pending sales keep uids only. The receipt shows medicine names but no diagnosis.
- Tenant export will include these tables; decide whether to redact. Retention and data-protection duties **[TC]**.

## Permissions

`PHARMACY.MEDICINE.CLASSIFY`, `PHARMACY.PRESCRIPTION.VIEW`, `.RECORD`, `.OVERRIDE`, `PHARMACY.CONTROLLED.VIEW`, `.WITNESS`. New global roles DISPENSER and
PHARMACIST. CASHIER and BRANCH_MANAGER get none.

## Left out for now

- Interaction, allergy and dose warnings: need a maintained medical source.
- Automatic swapping of brands: a professional decision.
- Prescription photos: sensitive and heavy.
- A second stored register: it could disagree with stock.
- Diagnosis: not collected until an insurer needs it **[TC]**.

## Exact fields and endpoints (server builder, first commit)
