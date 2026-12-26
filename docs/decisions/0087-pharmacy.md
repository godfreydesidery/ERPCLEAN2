# ADR-0087: Pharmacy: generic names, prescriptions, controlled-medicine register

Status: Accepted (owner approval 2026-12-26). Migration V147. Issue #502.

Insurance is designed but NOT approved for building: it waits for a real insurer's claim form. Nothing in this ADR may depend on it.

This is the contract between server, web and till. Anything a client omits keeps today's behaviour; response fields are only
added. Quantities and money are JSON numbers, ids are strings, entities are addressed by uid. A money action and its journal
commit together or not at all. Every write is audited. Company and branch are proven from the loaded row, never from a parameter.
The exact field names are in the last section; web and till build on them.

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

All paths are under `/api/v1`. Records live in `modules/pharmacy/domain/dto` (same field names as JSON). Lists take `page` and `size` and put paging in `meta`.

### Endpoints

| Method and path | Request | Response | Permission |
|---|---|---|---|
| GET `/pharmacy/policy?companyId=` | | `PharmacyPolicyDto {prescriptionAction, controlledSecondPerson}` | any member |
| GET `/pharmacy/generic-names?companyId=&q=` | | `[String]` (max 20) | `PRODUCT.VIEW` or member |
| GET `/pharmacy/medicines/product/uid/{productUid}` | | `MedicineDto {productUid, productName, genericName, strength, dosageForm, medicineClass, controlledSince, batchTracked}` | `PRODUCT.VIEW` or member |
| PUT `/pharmacy/medicines/product/uid/{productUid}` | `{genericName, strength, dosageForm, medicineClass*}` | `MedicineDto` | `PHARMACY.MEDICINE.CLASSIFY` |
| GET `/pharmacy/medicines/product/uid/{productUid}/equals` | | `[EqualMedicineDto {productId, productUid, code, name, genericName, strength, dosageForm, baseUnitUid, baseUnitName, inDateQty}]` (caller's branch; price from the existing unit-price lookup) | `PRODUCT.VIEW` or member |
| GET `/pharmacy/patients?companyId=&q=` | | `[PatientDto {id, uid, fullName, phone, birthDate, status}]` | `PHARMACY.PRESCRIPTION.VIEW` |
| POST `/pharmacy/patients` (201) | `{companyId*, fullName*, phone, birthDate, status}` | `PatientDto` | `PHARMACY.PRESCRIPTION.RECORD` |
| GET `/pharmacy/patients/uid/{uid}` | | `PatientDto` | `.VIEW` |
| PUT `/pharmacy/patients/uid/{uid}` | as POST | `PatientDto` | `.RECORD` |
| GET `/pharmacy/patients/uid/{uid}/history` (audited) | | `PatientHistoryDto {patient, prescriptions[], dispenses[]}` | `.VIEW` |
| GET `/pharmacy/prescriptions?companyId=&patientUid=&q=` (q = our number, paper number or patient) | | `[PrescriptionDto]` | `.VIEW` |
| POST `/pharmacy/prescriptions` (201) | `{companyId*, patientUid*, paperNumber, prescriberName*, prescriberRegNo, facilityName, prescribedOn*, validUntil, repeatsAllowed, repeatIntervalDays, lines*[{productUid*, directions, qtyInBase*, allowEqual}]}` | `PrescriptionDto` | `.RECORD` |
| GET `/pharmacy/prescriptions/uid/{uid}` | | `PrescriptionDto` | `.VIEW` |
| PUT `/pharmacy/prescriptions/uid/{uid}` (only before the first supply) | as POST | `PrescriptionDto` | `.RECORD` |
| POST `/pharmacy/prescriptions/uid/{uid}/cancel` | `{reason*}` | `PrescriptionDto` | `.RECORD` |
| GET `/pharmacy/dispenses?companyId=&from=&to=&withoutPrescription=` (active branch) | | `[DispenseDto]` | `.VIEW` |
| GET `/pharmacy/controlled/products` (active branch) | | `[ControlledProductDto]` | `PHARMACY.CONTROLLED.VIEW` |
| GET `/pharmacy/controlled/register?productUid=&from=&to=` (active branch) | | `ControlledRegisterDto {product, rows[], balances[], waiting[]}` | `PHARMACY.CONTROLLED.VIEW` |
| GET `/pharmacy/controlled/checks?productUid=` | | `[ControlledCheckDto]` | `PHARMACY.CONTROLLED.VIEW` |
| POST `/pharmacy/controlled/checks` (201) | `{productUid*, locationUid*, lotNumber, countedQty*, note, witnessUid*}` | `ControlledCheckDto` | `PHARMACY.CONTROLLED.VIEW`; witness holds `.CONTROLLED.WITNESS` |

`PrescriptionDto`: `{id, uid, prescriptionNumber, paperNumber, status, cancelReason, patientUid, patientName, prescriberName, prescriberRegNo, facilityName, prescribedOn, validUntil, repeatsAllowed, repeatIntervalDays, editable, createdAt, lines[]}`.
Line: `{uid, lineNo, productId, productUid, productName, genericName, strength, dosageForm, medicineClass, directions, qtyInBase, baseUnitName, allowEqual, allowedQty, dispensedQty, remainingQty, availableNowQty, nextSupplyFrom}`. `availableNowQty` is what may be sold today (0 while the repeat interval runs, when `nextSupplyFrom` is set).

### Additions to existing endpoints

- `GET /products`: `includeGeneric=true` also matches `q` against the generic name. Every product may carry `medicine: {genericName, strength, dosageForm, medicineClass}` (null when not set). The offline catalogue keeps it.
- Sales settings (`GET /sales-settings/by-company/{uid}`, `PUT /sales-settings`): `prescriptionAction` (`OFF`, `RECORD`, `REQUIRE`), `controlledSecondPerson`. Absent on PUT = unchanged.
- `POST /pos/sales` and `POST /sales-invoices/uid/{uid}/finalise`: optional `dispensing`:
  `{lines:[{productId*, prescriptionLineUid, noPrescriptionReason}], authorisedByUid, witnessUid, collectedByName, collectedByIdNo}`. One entry per product.
  - `authorisedByUid`: from `POST /auth/verify-authority` with `PHARMACY.PRESCRIPTION.OVERRIDE`; not needed when the seller holds it. A reason is always needed.
  - `witnessUid`: same with `PHARMACY.CONTROLLED.WITNESS`; needed for a controlled medicine when `controlledSecondPerson` is on.
- `POST /pos/offline-sync`: each sale may carry `prescription: {patientName, patientPhone, prescriberName, prescriberRegNo, facilityName, paperNumber, prescribedOn, collectedByName, collectedByIdNo}`. Patient and prescriber names are both needed to record it.
- Offline review kind `NO_PRESCRIPTION`. Held sales (`heldRequest`) lose `prescription` and old patient notes for callers without `PHARMACY.PRESCRIPTION.VIEW`.
- Invoice `notes` holding old `Patient:` / `Prescriber:` / `Rx:` text: removed from PDFs for everyone, and from the API for callers without `.VIEW`.
- Goods receipt: a controlled medicine needs a batch number on its line.

### Refusals

HTTP 409. On `/pos/sales` the code is in the same `errorCode` field other till refusals use; other endpoints return the message only.

| errorCode | Meaning |
|---|---|
| `PRESCRIPTION_REQUIRED` | A prescription medicine with no prescription and no reason |
| `CONTROLLED_PRESCRIPTION_REQUIRED` | A controlled medicine with no prescription (no override) |
| `OVERRIDE_NOT_ACCEPTED` | Reason given, but neither the seller nor `authorisedByUid` may allow it |
| `WITNESS_REQUIRED` | A second person is needed, or the one named was not accepted |
| `PRESCRIPTION_NOT_VALID` | Cancelled, expired, unknown, or not for this medicine |
| `PRESCRIPTION_QUANTITY` | More than what is left (or than the current supply) |
| `REPEAT_TOO_SOON` | The next repeat is not yet due |

### Behaviour

- Rows are written when the mode is `RECORD` or `REQUIRE`, or when the sale sends `dispensing`. With `OFF` and no `dispensing`, nothing changes.
- `controlledSecondPerson` is its own switch: when it is on, a controlled medicine needs the witness even with the mode `OFF`, and the supply is recorded.
- A named prescription is always checked and refused if it cannot cover the sale, whatever the mode.
- With `repeatIntervalDays` set, one sale cannot run past the current supply.
- Plan: `PHARMACY.*` is part of the Standard plan.
