# Business gap review — whole system (2026-12-22)

**What this is.** A read-only review of the whole ERP (backend, web admin, OrbixPOS, OrbixHQ owner app
and PWA) for **business gaps**: things a business owner, their staff, their accountant, TRA, or Orbix
as the SaaS operator needs that the system does not do, does only partly, does wrongly, or does
without a control against loss or fraud. It does not cover code style.

**Basis.** `develop` @ `0d68b2f5` (21 Dec 2026, after POS 1.16.0 / OrbixHQ 1.6.2). The review used 20
parallel reviewers:
- 4 area reviews
- 6 deep dives: POS app, owner app, restaurant, Tanzanian statutory compliance, cross-module books
  integrity, and market fit
- 10 staff "seat" reviews: cashier, storekeeper, counter sales, route agent, procurement, production,
  accountant, finance director, HR/payroll and owner/GM

Every finding cites code. The most serious ones were re-checked by hand (see §2). Nothing was run and
no code was changed.

**Where the detail is.** [docs/business-gap-review-2026-12-22/](docs/business-gap-review-2026-12-22/)
holds the 11 evidence files: about 500 raw findings with file and line references. This document
merges them into **70 consolidated gaps** (G-01 … G-70), puts them in priority order, and maps each to
its evidence IDs.

**How to read the IDs.** `S-` sell side · `POS-G` POS app · `RST-G` restaurant · `B-` buy/stock/make ·
`F-` finance · `TZ-G` statutory · `P-` people/platform · `HQ-G` owner app · `MKT-G` market fit ·
`INT-G` books integrity · `PC/PS/PSL/PR/PP/PM/PA/PF/PH/PG-` staff seat views. Where a gap was already
known, the evidence files cite the earlier ID (for example `POS-03` from
[docs/testing/gap-review-2026-10-10/](docs/testing/gap-review-2026-10-10/)).

---

## 1. Executive summary

The system has a broad, real foundation:
- double-entry GL with AR, AP, VAT, WHT, FX, fixed assets and budgets
- multi-branch stock with moving-average costing
- quotation → order → delivery → invoice
- restaurant with prep stations and a kitchen display
- offline-capable POS on Windows and Android
- an owner phone app
- payroll that posts to the GL

Few competitors in this market combine all of that. The October 2026 gap review's three waves fixed
most of what it found, and this review confirmed many of those fixes in code.

What remains falls into five groups:

1. **Some things are wrong today, in production code paths.** Payroll computes PAYE on full gross
   (no NSSF deduction). Unpaid leave is still paid. Employee loans never reduce. Card and M-Pesa
   takings post to the Cash account. Safe drops post as expenses. Recipe dishes report 100% margin.
   Batch and IMEI records never decrease on sale. Three owner-app brands send passwords over plain
   HTTP. These are code or configuration fixes, mostly without schema change, and should come first.

2. **Tanzanian compliance is the biggest structural gap.** Nothing issues a TRA EFD/VFD fiscal receipt.
   The [ADR-0070](docs/decisions/0070-efd-file-drop-from-windows-pos.md) file drop is still Proposed
   with no code, and Android tills have no path at all. Invoices lack the buyer TIN/VRN. The VAT
   return loses late-dated and unbilled documents. A non-VAT-registered company still charges 18%.

3. **Controls where money and stock leave are thin.** The approval engine covers only purchase orders
   and sales orders. Supplier payments, journals, stock adjustments, credit notes, write-offs, credit
   limits, payroll and price changes each need only one person. Several known theft patterns leave no
   trace:
   - till line deletes
   - unsent restaurant lines removed after the bill is printed
   - safe drops
   - cash refunds of M-Pesa sales

   The owner has no exceptions view or alerts.

4. **Failures can be invisible.** Outbox events that fail five times are parked with no screen, alert
   or replay. A missing GL mapping or a closed period may roll back stock movements as well. Periods
   can be closed over open exceptions. *(Two of these need an integration test to confirm: see G-12.)*

5. **Missing basics that customers ask for:**
   - "Send" (email, WhatsApp or SMS) on invoices and quotes
   - mobile-money integration
   - credit sales at the till
   - next-day returns
   - promotions and loyalty (built but not wired)
   - bank statement import
   - a field-sales app for route agents
   - payslips, self-service and statutory filing files
   - an owner app that shows cash, debtors and approvals
   - a Swahili interface

**Recommended order:** §5 sets out a roadmap.
1. Fix the "wrong today" items (Wave 0, mostly code-only).
2. Close fiscalisation and the money-out controls (Wave 1).
3. Add the missing daily basics (Wave 2).
4. Then vertical packs and SaaS growth (Wave 3).

Several items need a schema change. Under the standing rule, each one needs its DDL presented and
approved before it is written.

### Headline numbers

| Evidence file | Findings | High / Critical (approx.) |
|---|---|---|
| [01 Sell side](docs/business-gap-review-2026-12-22/01-sell-side.md) | 47 | 12 |
| [02 POS app](docs/business-gap-review-2026-12-22/02-pos-app.md) | 39 | 8 |
| [03 Restaurant](docs/business-gap-review-2026-12-22/03-restaurant.md) | 29 | 5 |
| [04 Buy, stock & make](docs/business-gap-review-2026-12-22/04-buy-stock-make.md) | 40 | 12 |
| [05 Finance](docs/business-gap-review-2026-12-22/05-finance.md) | 37 | 9 |
| [06 TZ statutory compliance](docs/business-gap-review-2026-12-22/06-tz-compliance.md) | 32 | 12 |
| [07 People, platform & insight](docs/business-gap-review-2026-12-22/07-people-platform.md) | 39 | 11 |
| [08 OrbixHQ owner app](docs/business-gap-review-2026-12-22/08-orbixhq.md) | 25 | 8 |
| [09 Market fit](docs/business-gap-review-2026-12-22/09-market-fit.md) | 30 | 8 |
| [10 Books integrity](docs/business-gap-review-2026-12-22/10-books-integrity.md) | 30 | 9 |
| [11 Staff seat views](docs/business-gap-review-2026-12-22/11-staff-seat-views.md) | 159 | 59 |

The files overlap heavily by design: the same gap seen from several seats. The 70 consolidated items
below are the de-duplicated list.

---

## 2. Verified by hand

These findings were too consequential to pass on from a reviewer alone. Each was re-read in the code
during consolidation.

| # | Finding | Where it is |
|---|---|---|
| V1 | **PAYE is computed on full gross.** `computePaye(companyId, payDate, grossForPeriod)`. The NSSF employee share is not deducted first, which [docs/requirements/hr-payroll.md:340](docs/requirements/hr-payroll.md) says it must be. The pay-component `taxable` flag is ignored. The IT pins the wrong answer: 800,000 gross → 78,000 PAYE; the correct figure on 720,000 is about 60,000. | `backend/.../hr/service/StatutoryCalculator.java:84`; `StatutoryCalculatorIT.java:88-100` |
| V2 | **Unpaid leave is still paid.** Unpaid days cut the statutory base only. `netAmount = grossAmount − deductions` uses the full gross. | `PayrollRunServiceImpl.java:275-307` |
| V3 | **Employee loan balances never go down.** `outstandingAmount` is set only in the constructor. No code or SQL ever reduces it, so a repaid advance keeps being deducted. | `EmployeeLoan.java:107`; `PayrollRunServiceImpl.java:293-301` |
| V4 | **Card and mobile-money tenders post to Cash.** The server can route each tender to its own account (ACC-05), but the POS app never sends `cashBankAccountId`, so the fallback is CASH. | `GLPostingSafeInvoker.java:417-425`; `pos_app/.../payment_sheet.dart` |
| V5 | **Recipe dishes show zero cost.** Profitability groups COGS by the stock-movement product (the ingredient). The sold dish finds no COGS row and defaults to 0, i.e. 100% margin. | `ProfitabilityReportQuery.java:244-260, 349-370` |
| V6 | **Batches and serials are never consumed.** `consumeFefo` has no caller. Serial services are used only by the GRN and GRN-void handlers. | grep across `backend/src/main/java` |
| V7 | **The only fiscal providers are `none` and `simulated`.** | `platform/fiscal/FiscalisationConfig.java` |
| V8 | **Unsent restaurant lines can be changed or deleted with no reason or audit**, even after the bill was printed. The order simply reopens. | `RestaurantOrderServiceImpl.java:430-475` |
| V9 | **Three OrbixHQ brand builds talk to their server over plain HTTP** (Msuya, Tulia, Shayo), and the Android manifest allows cleartext. Kilimanjaro is on HTTPS. | `mobile_exec/brands/*/brand.json`; `AndroidManifest.xml:15` |

---

## 3. Consolidated gap register

Columns:
- **Sev:** 🔴 High (money, stock, tax or security wrong or exposed, or a daily operation blocked) ·
  🟠 Medium (an expected basic, or a painful workaround) · 🟢 Low.
- **Schema?** Whether a fix likely needs a migration. This is an estimate to plan the DDL-approval
  step, not a design.
- **Evidence:** IDs in the evidence files.

### Wave 0 — wrong today (fix first)

| ID | Gap | Sev | Schema? | Evidence |
|---|---|---|---|---|
| G-01 | **PAYE over-deducted on every payroll.** PAYE is on full gross, with no NSSF deduction and the taxable flag ignored. The statutory report repeats the wrong figures. Confirm the NSSF rule with a tax adviser before shipping; the taxable flag is wrong either way. | 🔴 | No | V1 · P-01 · TZ-G21 |
| G-02 | **Unpaid leave paid in full** while PAYE/SDL/WCF use the reduced base. Pro-rating also uses a fixed 22-day month. | 🔴 | No | V2 · P-03 · TZ-G23 · PH-03 |
| G-03 | **Loans never reduce.** Repaid advances are deducted forever. Issuing a loan posts nothing, so the loans-receivable GL runs negative. | 🔴 | No | V3 · P-02 · PH-12 |
| G-04 | **Non-resident employees get zero PAYE** instead of the non-resident rate (verify: flat 15%). There is no secondary-employment flag. | 🔴 | Likely (flag) | TZ-G22 |
| G-05 | **Owner-app passwords over plain HTTP** on 3 brand builds; cleartext allowed in the manifest. Move them to HTTPS hostnames as Kilimanjaro is, turn off cleartext, and rebuild the APKs. | 🔴 | No (ops + build) | V9 · HQ-G01 |
| G-06 | **Card, M-Pesa and cheque takings land in GL Cash and the cash book.** Cash counts can never agree with the GL, and bank and wallet balances are understated. Server routing exists; the till must send the account (or the server can default it from the till). | 🔴 | No (per-tender keys may need one) | V4 · F-09 · POS-G03 · INT-G06 · PA-05 |
| G-07 | **Drawer-to-safe drops booked as expenses** (PAID_OUT → till expense). Every drop understates profit and cash. There is also no float top-up type. | 🔴 | Yes (new payout type) | F-11 · POS-G04 · S-14 · INT-G07 · PC-08 |
| G-08 | **Recipe dishes report 100% margin** in Profitability, so menu pricing rests on false numbers. | 🔴 | No | V5 · RST-G03 |
| G-09 | **Batch, expiry and IMEI records never decrease.** Sale, transfer, issue, count and return don't consume lots or serials, so FEFO, expiry, recall and "which IMEI did we sell" are fiction. Sale and POS don't capture a serial. | 🔴 | Possibly (serial on sale line) | V6 · B-22 · MKT-G02/G04 · POS-G26 · PS-06 |
| G-10 | **Landed cost misstates inventory.** Charges are TZS-only; the forwarder's bill never clears the landed-cost clearing account (cost counted twice); a late charge loads onto whatever stock remains; there is no void; with zero on hand the GL moves but the stock ledger doesn't. | 🔴 | Likely | B-09 · INT-G14 · PP-08/09 |
| G-11 | **Zero or understated cost enters stock silently.** A work order completed with nothing issued receives finished goods at zero cost. Components with no average cost are skipped. A sale of uncosted stock posts no COGS. All of this is log-only, with no exception list. | 🔴 | No | PM-11/12 · B-30 · INT-G20 · INT-G23 |
| G-12 | **Posting failures can be invisible or contagious.** (a) Outbox events parked FAILED after 5 tries have no screen, alert or replay. (b) A missing GL mapping or a closed period inside a "safe" poster may roll back the stock movement too; a later re-post then books GL with no stock. (c) One throwing transactional handler may stall the outbox. (b) and (c) are unverified: confirm with an integration test first. | 🔴 | No | INT-G01/G02/G03 |
| G-13 | **Payroll and fixed-asset postings can be missing or unbalanced.** A run counts as POSTED even if its GL failed; a reversal after a re-post is skipped; reversing a PAID run leaves the payment. Disposing of a revalued asset gives an unbalanced journal; an asset bought on a bill is double-counted. | 🔴 | No | INT-G21/G22 |
| G-14 | **Sub-ledgers not back-filled.** The cash book is not mirrored after a GL re-post, and an AR open-item failure is log-only. The debtor never appears on statements. | 🟠 | No | INT-G04/G05 |
| G-15 | **Offline sales synced after their shift closed are held and never booked.** Revenue, VAT and COGS are missing, and the cash shows as "over". | 🔴 | No | INT-G10 |
| G-16 | **Backups.** The Windows LAN install has no backup at all. Hosted servers keep dumps on the same VPS (the off-site copy was deferred, #474) and have no uptime alerting. | 🔴 | No (ops) | P-34/P-35 · TZ-G31 |

### Wave 1 — compliance and money-out controls

| ID | Gap | Sev | Schema? | Evidence |
|---|---|---|---|---|
| G-17 | **No TRA EFD/VFD fiscalisation on any channel.** Back-office invoices, Windows POS, Android POS, restaurant and Mobile POS are all affected. There is no unfiscalised-sales worklist, no Z-report reconciliation, refunds and voids aren't fiscalised, and the fiscal file carries no buyer TIN/VRN. ADR-0070 (Windows file drop) is Proposed with its DDL unapproved; Android and the shared instance need a VFD API route. | 🔴 | Yes (ADR-0070 DDL) | S-11 · F-16 · POS-G01 · RST-G02 · TZ-G01..04 · MKT-G01 · PA-01 · PSL-11 · HQ-G14/G15 |
| G-18 | **Tax documents aren't valid VAT evidence for B2B.** The invoice prints no buyer TIN, VRN or address, and buyer identity isn't snapshotted. The credit note shows "Customer #id" and no original invoice number. | 🔴 | Likely (snapshot columns) | TZ-G05/G06 · POS-G36 |
| G-19 | **VAT charged where it must not be.** There is no "company not VAT-registered" switch, the customer tax-exempt flag is stored but never applied, and exports can be zero-rated only per product. | 🔴 | Likely (company flag) | TZ-G07/G08 · S-04 |
| G-20 | **The VAT return loses documents.** Documents dated into an already-filed month never reach any return. Input VAT comes only from matched or paid bills, so unbilled GRNs never claim, and there is no GRNI report to chase them. The VAT GL drifts from the returns. | 🔴 | No | F-17/F-18 · TZ-G11 · B-15 · INT-G15/G18 · PA-02 |
| G-21 | **No input-VAT claim checks.** Supplier VRN, EFD receipt number, age of invoice and non-deductible items are not checked. Cash-expense VAT is claimed with no supplier TIN/VRN or receipt number. Petty cash and till expenses can't carry VAT. | 🔴 | Likely | TZ-G10 · F-19 · INT-G27 |
| G-22 | **WHT gaps.** WHT cannot be withheld on cash or bank payments (rent, services); there is no printable WHT certificate, no return format and no seeded rate matrix; a payment with WHT can't be reversed. | 🔴 | Likely | TZ-G19/G20 · PA-09 · INT-G16 |
| G-23 | **The approval engine covers PO and SO only.** Supplier payments and payment runs, manual journals, stock adjustments and write-offs, credit notes, AR write-offs, refunds, receipt reversals, credit-limit changes, payroll, loans, price changes, period reopen and FX revaluation all need one permission and no second person. There is no segregation-of-duties conflict report. | 🔴 | Possibly (doc types) | P-13 · F-04 · F-34 · B-17 · S-41 · PF-01..05 · PA-10 · PG-05/06 |
| G-24 | **Stock can be written off by the person who holds it.** STOCK.ADJUST posts immediately with no limit, approval or voucher, from web and phone. It bypasses the count-post control, and every reason posts to one GL account (opening stock hits the P&L). | 🔴 | Possibly | B-23 · B-26 · PS-11/18 · INT-G19 · HQ-G06 |
| G-25 | **Credit control is bypassable.** Salespeople and agents can raise any customer's limit (CUSTOMER.MANAGE). A credit hold can't be set and is checked only at SO confirm. Exposure leaves out uninvoiced SOs and deliveries and not-yet-posted invoices. A customer with no limit skips the check. | 🔴 | Possibly (permission split = seed) | S-32/S-33/S-40 · PF-02 · PSL-01/07 |
| G-26 | **Till and restaurant theft paths leave no trace.** Basket lines and whole baskets cleared before payment are not recorded. Unsent restaurant lines can be removed after the bill prints. There is no "no sale" key and no idle lock on retail registers. A reprinted receipt isn't marked COPY. | 🔴 | Likely (void-line record) | S-13 · POS-G13/G14/G19/G29 · RST-G19 · V8 |
| G-27 | **Cash-up is weak.** Close takes a single unconfirmed figure, with no denomination count and no M-Pesa or card count. The float is self-declared. One cashier can hold several tills. There are no variance tolerance, reason or second signature, and count and reconcile share one permission. There is no bank-deposit document or slip number, and deposits aren't tied to the counted cash. Variance posts only at reconcile and unreconciled sessions aren't flagged. A manual REFUND payout posts no GL. | 🔴 | Likely | POS-G15/G16 · S-15 · PC-01..03 · INT-G08/G09/G29 |
| G-28 | **Refunds always paid in cash**, whatever the tender (M-Pesa sale → cash back). This is an owner ruling (ADR-0072); the fraud path should be revisited. | 🟠 | No | S-19 · POS-G07 · INT-G28 |
| G-29 | **The owner can't see leakage.** There is no exceptions report or feed (voids, returns, discounts, comps, price and cost changes, over/short by cashier, stock write-offs) and no alerts. The Z-read lacks void and return counts. | 🔴 | No (alerts catalogue = Yes, see G-40) | S-18 · HQ-G06 · PG-03/04 · POS-G18 · RST-G21 |
| G-30 | **Purchasing controls can be sidestepped.** An approved PO stays editable before it is placed, without re-approval. The fallback approve has no maker-checker. Requisitions can be self-approved, and their approval settings are never read. One role can order and receive; a storekeeper can create payables through a direct GRN. Bill-variance acceptance has no limit. | 🔴 | No | B-01..03 · B-19 · PP-01/06 |
| G-31 | **Payroll has no maker-checker.** One HR user can add an employee, set salary, run, approve, post, pay and reverse, and approve their own loan. | 🔴 | No (seed + check) | P-05 |
| G-32 | **Period close has no checklist or guards.** It doesn't check posting exceptions, failed outbox events, unreconciled sessions or banks, held offline sales, depreciation, FX reversals or VAT filing. Reopen is single-permission and unapproved, with no soft close. | 🔴 | No | F-05 · PA-11 · PF-05 · INT-G26 |
| G-33 | **Lost-phone exposure in the owner app.** There is no app PIN, biometric or idle lock. Tokens sit in plain SharedPreferences (localStorage on the PWA). Sign-out doesn't call `/auth/logout`, and there is no "sign out all devices". The must-change-password flag is ignored. | 🔴 | No | HQ-G02/G03/G24 |
| G-34 | **Price and cost changes have no history, approval or scheduling.** | 🟠 | Yes (history) | B-32 · S-31 · HQ-G21 |
| G-35 | **No duplicate guards** on customers and suppliers (TIN, VRN, name, phone), and no supplier on-hold status. | 🟠 | Possibly (index) | B-21 · S-34 · PP-05 |
| G-36 | **Van sales have no stock or cash accountability.** Route sales issue from the warehouse, not the van. Van reconciliation is record-only, with "Sold" typed by hand. AR receipts carry no agent or route, so agent collections can't be listed or settled. | 🔴 | Likely | S-36/S-37 · PR-02..04 · MKT-G09 |
| G-37 | **Transfers.** Receipt is all-or-nothing, with no short or damaged quantity and no recall. An INSTANT cross-branch transfer skips the receiver, and one user can dispatch and receive by switching branch. Transfers post no branch GL (due-to/due-from), so branch balance sheets are wrong. | 🔴 | Likely | B-24/B-25 · PS-08 · F-06 · INT-G13 |
| G-38 | **Statutory payroll outputs.** There are no TRA PAYE/SDL, NSSF, WCF or HESLB return files, no half-year or annual employee certificates, no due-date reminders, no bank-specific or mobile-money salary files and no NHIF. The seeder hard-codes 2025/26 rates for new companies. | 🟠 | NHIF = Yes | P-10/P-11/P-12 · TZ-G25..27 · PH-04/06/08/15 |
| G-39 | **Joiners and leavers paid wrongly.** There is no pro-rating; a leaver drops out of payroll immediately; there is no final dues (notice, leave encashment, severance) and no loan offset. | 🔴 | No | P-04 · PH-13 |

### Wave 2 — missing daily basics

| ID | Gap | Sev | Schema? | Evidence |
|---|---|---|---|---|
| G-40 | **Notifications reach no one outside the web inbox.** There is no SMS, WhatsApp or push, and email is off unless SMTP is set. The alert catalogue is fixed at 6 types by a DB CHECK; missing types include expiry, over/short, voids, posting failures, bills due, statutory deadlines and leave. | 🔴 | Yes (CHECK) | P-19/P-20 · HQ-G05 · MKT-G07 |
| G-41 | **Documents can't be sent or printed.** Invoices, quotes, statements, POs and RFQs have no "Send" (email or WhatsApp); there is no dunning. Customer payment receipts, supplier payment vouchers, payslip PDFs, sales orders, returns and debit notes can't be printed. | 🔴 | Possibly (doc types) | P-21/P-22 · S-05/S-06 · B-20 · PSL-05 · PC-06 · MKT-G10 |
| G-42 | **The owner app lacks the money and approval views.** It has no approvals inbox, debtors and creditors, cash and bank position, margin on the dashboard, branch, cashier or hour comparison, payment mix, or expiry and reorder alerts. Most endpoints already exist. AR/AP on the phone was ruled "Hold"; worth revisiting. | 🔴 | No | HQ-G04/G07..G11 · P-24 · PG-01/07/15 · S-46 · B-40 |
| G-43 | **Mobile money is manual.** The online till saves no reference (offline does) and no provider; there is no STK push or C2B matching, no wallet account type, settlement or fee handling, and no BANK_TRANSFER tender. | 🔴 | Yes (account/tender types) | S-12 · POS-G02 · F-10/F-14 · MKT-G06 · P-36 · PC-04 |
| G-44 | **No credit sale or debt collection at the till**, and no customer balance shown; restaurant tabs have no charge-to-account. | 🟠 | No | S-16 · POS-G05 · RST-G17 · MKT-G20 |
| G-45 | **Returns are too narrow.** POS returns work only while the selling shift is open: no next-day return, no exchange. A back-office partial return of a counter or credit invoice isn't possible. Returned goods always go back to sellable stock (no damaged or quarantine disposition). | 🔴 | Yes ([SCHEMA] per SAL-02) | S-01/S-03 · POS-G06 · INT-G28 · PSL-12 |
| G-46 | **Promotions, tiers and loyalty are built but unused.** The promotion engine is unwired and has no screen; quantity-break tiers are saved but not charged; there is no BOGO, multi-buy or happy hour; loyalty points are a dead column; there are no gift vouchers or store credit; retail registers have no %-off-bill. | 🟠 | Partly | S-26..S-30 · POS-G10/G11/G28 · RST-G13 · MKT-G11/G12 |
| G-47 | **Bank and FX.** There is no bank or wallet statement import or auto-match, and charges can't be booked from the reconciliation screen. Cash and bank accounts are base-currency only, so a USD bank balance can't be held, reconciled or revalued. Rates are manual (no BoT import). Outbound cheque bounce isn't modelled. | 🔴 | Yes (account currency) | F-12/F-15/F-23..25 · PA-04 · INT-G24 · MKT-G15 |
| G-48 | **Goods receipt lacks basics.** There is no put-away location; no accepted, damaged or rejected split; no quarantine; no receipt date (stamped "now"); no supplier invoice or delivery-note number; no bonus or free quantity or line discount; no one-step cash purchase. Lot and expiry may be optional for tracked items (unverified). | 🔴 | Yes | PS-01..04 · B-04/B-05/B-07 |
| G-49 | **AP friction.** There is no "bill this GRN" (the picker shows only the last 100 receipts) and no supplier advance or prepayment. Debit notes have no list or apply screen, and a posted bill or debit note can't be voided. A purchase return always raises a debit note, which strands GRNI. | 🔴 | No / Likely (advance) | B-14/B-16/B-18 · INT-G15/G16 |
| G-50 | **No expiry workflow.** There are no alerts, no block on selling expired lots, no write-off document, no lot hold or recall, and no shelf or lot label printing. | 🟠 | Possibly | B-27 · B-33 · PS-13/16 · MKT-G03/G27 |
| G-51 | **Replenishment loop open.** The reorder report can't raise a PO, requisition or transfer, and isn't velocity-based. There is no branch stock request, and no cross-branch stock view while selling or quoting. | 🟠 | No | B-13/B-29 · PS-12 · PSL-03 |
| G-52 | **Go-live onboarding is manual.** There is no opening trial balance or journal import. VAT and PAYE owing at go-live can't be booked (control accounts refuse manual journals). AR/AP open items, employees, fixed-asset take-on (accumulated depreciation) and pack sizes can't be imported. | 🔴 | No | F-01/F-26 · B-31 · P-37 · S-45 · MKT-G19 |
| G-53 | **Restaurant depth.** It doesn't run offline (ADR-0068 phase 2 unbuilt). There is no theoretical-vs-actual food cost, wastage or staff-meal log, voided cooked food leaving stock, service charge or tips, reservations, delivery orders, waiter shift close, sold-out (86) toggle, or bar pour variance. Recipes explode one level only, with no yield %. | 🔴 | Yes (several) | RST-G01..G29 · S-23..25 · B-39 |
| G-54 | **POS lane speed.** Each scan makes 3 sequential calls, with a stock query per keystroke. There are no F-key shortcuts. Alphanumeric and short barcodes lose the pack unit. Price-embedded scale labels are refused (weight-embedded work). The offline catalogue sweep makes one request per product. There is no remote sync-health view of tills. | 🟠 | No | POS-G08/G09/G21/G27/G30/G32 |
| G-55 | **Manufacturing depth.** There is no shortage check or MRP, no reservation, and no return of unused material (over-issue silent). Scrap is uncosted, with no reason. There are no by-products, no finished-goods batch or expiry, no QC hold, no labour or overhead rates, no standard cost, and no undo of a completion. Applied labour and overhead are never cleared. | 🟠 | Yes (several) | PM-01..17 · B-35..38 · INT-G23 · MKT-G25 |
| G-56 | **HR basics.** Leave balances are never maintained. There is no attendance, overtime or one-off pay items, no employee self-service (permission codes seeded but unused), and no arrears. Payroll is one run per company and posts all wages to one branch. A terminated employee's login stays active. | 🟠 | Likely | P-06..09 · P-16 · PH-01/02/11/16 |
| G-57 | **AR depth.** There are no dunning or reminders, and no credit-note or write-off list or apply screen. Ageing has no branch, agent or route filter. Disputes are unusable (a phantom permission code). There are no deposits against orders and no "delivered but not invoiced" list. The LPO number can't be entered. | 🟠 | No / Likely (deposits) | S-02 · S-09 · S-42..S-47 · PSL-08/09 |
| G-58 | **GL depth.** There are no recurring or auto-reversing journals or prepayment schedules, manual journals can't carry dimensions, and there is a single revenue and COGS account (no category mapping). Complimentary sales are booked at retail (revenue and VAT inflated). Direct cash entries, petty cash, depreciation and VAT filing can't be reversed. | 🟠 | Likely | F-02/F-03/F-07/F-08/F-13 · INT-G25/G27 · PA-06 |
| G-59 | **Audit and tie-outs.** Drill-down breaks below the ledger (truncated ids, no link to the source document). There is no AR control reconciliation screen, and AR/AP recons hard-code 1200/2100 with no as-at date. There are no GRNI, payroll or VAT-to-GL recons, no journal day-book export and no audit pack. | 🟠 | No | F-32/F-33/F-37 · INT-G18 · PF-12 · PA-14/16 |
| G-60 | **Owner planning.** There is no forward cash forecast, branch comparison or branch P&L, management-accounts pack, scheduled or emailed reports, or daily digest. | 🟠 | No | PG-12/14 · PF-09/14 · P-25 |
| G-61 | **No commission or targets** for agents, salespeople or waiters. | 🟠 | Yes | S-08 · PR-14 · PSL-15 · RST-G12 · MKT-G21 |
| G-62 | **Procurement depth.** There are no supplier price lists or history, no supplier scorecard, no PO amendment, and no per-line RFQ award. There is no budget check at requisition or PO, no import shipment data (Incoterm, BL, ETA, HS code), and no late-PO alerts. Fixed-asset disposals carry no output VAT. Depreciation has no reminder. | 🟠 | Likely | B-06/B-10 · PP-02..13 · F-27/F-28 |
| G-63 | **No field-sales app for route agents.** There is no visit plan, customer balance at the counter, field invoice or receipt print, or offline credit invoices and collections. | 🔴 (distributors) | Yes | PR-05..13 · S-38/S-39 · MKT-G09 |

### Wave 3 — market reach and SaaS growth

| ID | Gap | Sev | Schema? | Evidence |
|---|---|---|---|---|
| G-64 | **No Swahili** in the web, POS, OrbixHQ or documents. | 🟠 | No | MKT-G08 · POS-G22 · HQ-G22 · TZ-G32 |
| G-65 | **Vertical packs missing.** Pharmacy: prescriptions, controlled-drug register, generic name. Electronics: warranty lookup, repairs and job cards, lay-by. Hardware: cut-to-length, delivery trips (vehicle, driver). Service: invoice from timesheets, recurring invoices, appointments. | 🟠 | Yes | MKT-G03..05 · G22 · G24 · G26 · POS-G12 |
| G-66 | **Platform reach.** There is no e-commerce or web shop, no customer or supplier portal, no API keys or webhooks, no custom fields, and document layouts are fixed. An outside accountant needs a login per tenant. | 🟠 | Yes | MKT-G13..18 · G29/G30 · P-38 |
| G-67 | **SaaS operations (Orbix side).** There is no self-service sign-up or guided setup and no online or part payment of subscriptions. Reminders are email-only (off by default). Self-hosted installs have no licence key. There is no tenant health console (last activity, app versions, backup). Tenants can't export their own data. Orbix's own subscription invoices aren't fiscalised (unverified). | 🟠 | Likely | P-28..P-33 · P-39 · HQ-G25 |
| G-68 | **No consolidation or intercompany** (owner ruled cross-company out of the exec app). | 🟢 | Yes | F-36 · PF-13 · P-27 |
| G-69 | **No income-tax side.** There are no provisional-tax instalments, tax (wear-and-tear) depreciation, Service Levy or deferred tax. | 🟢 | Yes | F-21 · TZ-G29 · PA-07 |
| G-70 | **Security hygiene.** There is no MFA (including root, which can enter every tenant) and no self-service forgot-password. There are no owner read-only or auditor role bundles and no access-review report. GL and audit immutability is enforced only by the app (a superuser DB role). There is no hash-chained audit. The PWA can't reach LAN installs. | 🟠 | Possibly | P-15/P-17 · F-35 · TZ-G30 · HQ-G17/G18 |

---

## 4. Cross-cutting themes

1. **Fiscalisation is the gate for VAT clients.** One design has to cover five channels: back-office
   invoice, Windows POS, Android POS, restaurant bill, and Mobile POS. It also needs refunds and
   credit notes, offline store-and-forward, completeness (an unfiscalised worklist plus Z-report
   reconciliation) and buyer TIN/VRN. ADR-0070 covers only the Windows till. (G-17, G-18)

2. **"Every shilling has an account."** Card, M-Pesa, cheque and bank-transfer takings, safe drops,
   float top-ups, deposits and refunds all need their own document types and GL accounts. G-06,
   G-07, G-27, G-43 and G-47 are one programme. Until it lands, no daily cash-up, bank reconciliation
   or wallet reconciliation can agree with the books.

3. **Second person where value leaves.** The approval engine is good and generic but wired to only
   two document types. Extending it (G-23), with a segregation-of-duties report and approvals on the
   phone (G-42), closes most control findings across AP, AR, stock, GL, payroll and pricing.

4. **Data captured but never used.** These fields exist and are dead:
   - lot and expiry, serial and IMEI (G-09)
   - promotions, price tiers and loyalty points (G-46)
   - leave balances (G-56)
   - mobile-money and card references (G-43)
   - the till's cash account (G-06)
   - customer tax-exempt (G-19)
   - credit hold (G-25)
   - `returnedQty` on work orders (G-55)
   - `dunning_level` (G-57)
   - employee self-service permission codes (G-56)
   - `AR.DISPUTE.MANAGE` (G-57)

   Wiring these is often cheaper than it looks, but until then the screens that show them mislead.

5. **Failures must be loud.** Posting exceptions were a big step. Extend the same idea to outbox
   failures, sub-ledger mirrors, payroll and asset postings, and the period-close checklist
   (G-12..G-15, G-32).

6. **The owner is on the phone.** OrbixHQ is strong on sales, stock and tills but misses the owner's
   other three questions: *how much cash do I have, who owes me and whom do I owe, and is anyone
   stealing?* The server endpoints mostly exist. (G-29, G-33, G-40, G-42)

7. **Payroll needs a correctness pass before features.** G-01..G-04, G-13, G-31 and G-39 affect real
   pay. Fix them, then add the outputs: payslips, files, certificates and self-service (G-38, G-56).

8. **Onboarding cost decides SME deals.** Opening balances, open items, employees, assets and pack
   sizes by import (G-52), plus Swahili (G-64), shorten every go-live.

---

## 5. Suggested roadmap

Sized for the current team pattern: small PRs off `develop`, and the owner merges.

| Wave | Content | Why first | Schema |
|---|---|---|---|
| **0 — correctness (now)** | G-01..G-05 payroll and HTTPS · G-06 tender account from the till · G-08 recipe cost · G-11 zero-cost guards · G-12 IT-confirm outbox semantics, then an outbox-failures screen · G-13, G-14, G-15 · G-16 backups | Money and data wrong today; mostly code-only | G-07 and G-04 need DDL approval |
| **1 — compliance & controls** | G-17 fiscalisation programme · G-18..G-22 VAT and WHT · G-23 approvals extension + SoD report · G-24..G-27 stock, credit, till and cash-up controls · G-29 exceptions report · G-30..G-33 · G-36, G-37 | TRA exposure; fraud and leakage paths | Several (ADR-0070, payout and account types, snapshots) |
| **2 — daily basics** | G-40 SMS, WhatsApp, push · G-41 send and print · G-42 owner-app money views · G-43 mobile money · G-44, G-45 returns and credit at till · G-47 bank import and USD accounts · G-48, G-49 receiving and AP · G-52 onboarding imports · G-53 restaurant offline and food cost · G-54 lane speed | What clients ask for daily | Mixed |
| **3 — reach** | G-46 promotions and loyalty · G-50, G-51 · G-55, G-56 · G-57..G-63 · G-64 Swahili · G-65 vertical packs · G-66, G-67 SaaS operations | Wins new verticals and scale | Mixed |

---

## 6. Owner rulings this review touches

These gaps exist by an earlier owner decision. They are listed so the decision can be revisited with
the risk in view, not re-litigated.

| Ruling | Gap it leaves |
|---|---|
| Till item refunds are paid in cash only (ADR-0072) | M-Pesa sale → cash refund path (G-28) |
| Mobile POS receipts are non-fiscal in v1 (ADR-0074) | TRA exposure for VAT-registered phone sellers (G-17) |
| AR/AP balances and transfers "Hold" in OrbixHQ (1.4.0 scope) | Owner can't see debtors or creditors on the phone (G-42) |
| Cross-company consolidation out of the exec app | G-68 |
| Restaurant flash report without labour; menu engineering deferred | RST-G05/G29 |
| Van reconciliation record-only (ADR-0051) | G-36 |
| Single-level recipe explosion (OQ-BOM-05) | Nested house recipes not depleted (G-53) |
| Refunds and voids not sent to the EFD (ADR-0070 ruling 4) | EFD overstates VAT vs the return (G-17) |

---

## 7. What is strong (keep it)

Restaurant flow and kitchen display · offline retail POS with a durable queue · server-authoritative
pricing with branch prices and branch menu · weighed barcodes · blind X-read and manager step-up on
sensitive till actions · blind stock count with scan-to-find · in-transit transfers · GRN void with
batch and serial reversal · moving-average valuation with stock-vs-GL tie-out · posting-exceptions
screen with re-post · VAT return with schedules and filing · effective-dated payroll statutory rates ·
generic approval engine · branded PDFs and xlsx export everywhere · subscription lifecycle · the
owner app's till close and Quick sale.

---

## 8. Caveats

- **This is a desk review.** Findings come from reading code, not running it. "Unverified" in the
  evidence files means inferred from absence or not traced end to end. Two runtime claims
  (G-12 b/c) need an integration test before anyone acts on them.
- **Statutory rates and rules** are as known up to the 2025/26 Finance Act. Items marked *verify*
  (NSSF deductibility, the non-resident rate, the VAT threshold, the 6-month input-VAT window, filing
  due dates) need a check with current TRA, NSSF and WCF guidance.
- **Severity is business impact for the current client mix:** supermarket chain, café, electronics,
  distributors and light manufacturing. A different client mix changes the order.
- **The "Schema?" column is an estimate** for planning the DDL-approval step. No migration was written
  or proposed here.
- **No client data:** the evidence files contain no client business figures.

---

## 9. Evidence files

| File | Lens |
|---|---|
| [01-sell-side.md](docs/business-gap-review-2026-12-22/01-sell-side.md) | Sales documents, POS backend, pricing, customers, CRM, routes, AR |
| [02-pos-app.md](docs/business-gap-review-2026-12-22/02-pos-app.md) | OrbixPOS deep dive, including status of the 2026-10-10 POS items |
| [03-restaurant.md](docs/business-gap-review-2026-12-22/03-restaurant.md) | Restaurant and hospitality deep dive |
| [04-buy-stock-make.md](docs/business-gap-review-2026-12-22/04-buy-stock-make.md) | Procurement, AP, stock, products, manufacturing |
| [05-finance.md](docs/business-gap-review-2026-12-22/05-finance.md) | GL and close, cash and bank, tax, FX, fixed assets, budgets, reporting |
| [06-tz-compliance.md](docs/business-gap-review-2026-12-22/06-tz-compliance.md) | Tanzanian VAT, EFD, WHT, PAYE and statutory review |
| [07-people-platform.md](docs/business-gap-review-2026-12-22/07-people-platform.md) | HR and payroll, IAM, approvals, notifications, BI, subscription, continuity |
| [08-orbixhq.md](docs/business-gap-review-2026-12-22/08-orbixhq.md) | Owner app and PWA deep dive |
| [09-market-fit.md](docs/business-gap-review-2026-12-22/09-market-fit.md) | Vertical fit matrix and competitor parity |
| [10-books-integrity.md](docs/business-gap-review-2026-12-22/10-books-integrity.md) | Event → GL posting matrix (35 events) and integrity gaps |
| [11-staff-seat-views.md](docs/business-gap-review-2026-12-22/11-staff-seat-views.md) | Ten role walk-throughs: cashier, storekeeper, sales, route, procurement, production, accountant, CFO, HR, GM |
