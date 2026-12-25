## Market fit (verticals and competitor parity)

Scope: whether the capabilities that win or lose an SME deal in Tanzania / East Africa are present.
This is a read-only review of `develop` @ 0d68b2f5. Accounting and stock depth are left to the other
reviewers. Paths are relative to the repo root. `B/` = `backend/src/main/java/com/erp/`. "Searched X,
nothing found" means grep over `backend/src/main/java`, `web/src/app`, `pos_app/lib` and
`mobile_exec/lib`.

Legend: ✅ present and wired end to end · 🟡 partial (data model only, API only, or manual) · ❌ absent.

### Vertical fit matrix

| Vertical | Must-have | Status | Evidence |
|---|---|---|---|
| Supermarket / minimart | Barcode scan + weighed / price-embedded barcodes | ✅ | `B/modules/products/domain/entity/BarcodeSymbologyRule.java` (prefix + WEIGHT/PRICE embedded value, ADR-0044) |
| | Offline till + shift / Z-read | ✅ | ADR-0068; `B/modules/sales/domain/entity/PosOfflinePeriod.java`, `PosSession.java`, `domain/dto/ZReadDto.java` |
| | Promotions / mix-and-match | 🟡 | Backend has them: `B/modules/products/domain/entity/Promotion.java`, `PricingRuleController.java` `/promotions`, `PriceResolutionServiceImpl.java:592`. No web screen: grep "promotion" in `web/src/app` finds nothing, and `sales/pricing/pricing-rule.service.ts` covers only tiers and customer prices |
| | Loyalty points / gift vouchers | ❌ | `Customer.java:145` has a `loyalty_points` column, but nothing reads or writes it (grep `loyaltyPoints` finds only that entity). Searched "gift.card\|voucher": only GL / petty-cash vouchers |
| | Shelf / barcode label printing | ❌ | Searched "shelf.label\|printLabel\|barcode.label": nothing found |
| | TRA EFD/VFD fiscal receipt | ❌ | `B/platform/fiscal/FiscalisationConfig.java:28` `SUPPORTED_PROVIDERS = Set.of("none","simulated")`. ADR-0070 (file drop) is "Proposed… no code yet" |
| Restaurant / bar / cafe | Tables, KOT to prep stations, kitchen display | ✅ | `RestaurantTable.java`, `PrepStation.java`, `RestaurantOrder*.java`, `B/api/RestaurantKitchenController.java` (ADR-0065/0066/0067) |
| | Modifiers, split bill, waiter PIN | ✅ | `ModifierGroup.java`, `ProductModifierGroup.java`; split bill in `pos_app/lib/features/payment/payment_sheet.dart:1328` |
| | Recipe / ingredient deduction | ✅ | `B/modules/stock/events/SaleIssueStockHandler.java:36` (sale explodes composed products to their components) |
| | Delivery orders, reservations, aggregator (Bolt Food / Glovo) | ❌ | `RestaurantOrderType` = `DINE_IN, TAKEAWAY` only. Searched "reservation" in sales: stock reservations only |
| Electronics / phone shop | IMEI / serial captured at receipt | ✅ | `B/modules/purchases/domain/entity/GoodsReceiptLineSerial.java`, `goods-receipt-create.component.html` |
| | Serial issued at sale (which IMEI went to which customer) | ❌ | `StockSerialService.issue()` is never called (grep `serialService.` shows only reads in `StockSerialController`). Searched "serial" in `B/modules/sales` and `pos_app/lib`: only fiscal receipt and till serials |
| | Warranty tracking / lookup by serial | ❌ | "warranty" appears only in `fixedassets/FixedAsset.java` and `purchases/SupplierQuote.java` |
| | Repairs / job cards | ❌ | Searched "job.card\|repair\|service.order": only work orders in manufacturing and "repair" in code comments |
| | Lay-by / instalment sales | ❌ | Searched "layaway\|lay.by\|instalment\|hire.purchase": only HR employee loans |
| Pharmacy / agrovet | Batch + expiry captured, near-expiry report | ✅ | `StockBatch.java`, `StockBatchController.java:67` `listExpiring`, `web/.../stock/batches/stock-batch-list.component.ts` |
| | FEFO actually applied on sale | ❌ | `StockBatchServiceImpl.consumeFefo()` is never called (grep `consumeFefo` = declaration, impl and a controller comment only). `SaleIssueStockHandler` has no batch or lot logic, so lot quantities never go down when goods are sold |
| | Block sale of expired stock | ❌ | `expired` is only a computed DTO flag (`StockBatchServiceImpl.java:188`). The sale path has no check |
| | Prescription capture | ❌ | Searched "prescription": 0 files |
| | Controlled / scheduled drugs register (TMDA) | ❌ | Searched "controlled.drug\|narcotic\|poison": only code comments ("poison co-consumers") |
| | Generic name / strength / dosage form | ❌ | Searched "genericName\|activeIngredient\|dosage": nothing in products |
| Hardware / building materials | Quotations → order → invoice, printable PDF | ✅ | `Quotation.java` (DRAFT→SENT→ACCEPTED/EXPIRED), `documents/domain/enums/DocumentType.java` QUOTATION |
| | UoM conversion / bulk packs, trade price tiers | ✅ | `UnitOfMeasure.java`, `ProductBulkPack.java`, `PriceTier.java`, `CustomerPrice.java` |
| | Credit limits on account customers | ✅ | `B/modules/sales/service/CreditExposureCalculator.java` |
| | Credit (on-account) sale at the till | 🟡 | Supported in web Sales Invoice. Searched `pos_app/lib` for "CREDIT_ACCOUNT\|creditLimit\|on account": nothing found |
| | Cut-to-length / dimensional selling | ❌ | Searched "cut.to.length\|cutLength": 0 files |
| | Delivery scheduling (vehicle, driver, trip) | 🟡 | `Delivery.java:50` has `delivery_date` + ship-to address. Searched "driver\|vehicle" in `Delivery.java`: nothing |
| Wholesale distributor (route sales) | Routes, route customers, agents | ✅ | `B/modules/routes/domain/entity/Route*.java`, `web/.../routes/` |
| | Van loading + day-end van reconciliation | 🟡 | `LocationType.VAN`; loading is a stock transfer. `VanReconciliation.java:19` says it is "record-only… never posts a stock movement or GL entry" |
| | Pre-order (SO → delivery) and standing orders | ✅ | `SalesOrder.java`, `Delivery.java`, `StandingOrder.java`, `BlanketOrder.java` |
| | Journey plan / customer visit check-in / GPS | ❌ | `Route.java:20` "Geography is free-text only in v1". Searched "latitude\|geolocat\|gps\|journey.plan": nothing |
| | Agent commission | ❌ | `PosSaleRequest.java:23` records which agent made the sale "for commission", but searched "commissionRate\|CommissionReport": nothing calculates it |
| | Mobile van-sale app for agents | 🟡 | OrbixHQ "Quick sale" (ADR-0074) is built for small shops, not routes; it has no route, van-location or visit concept |
| Light manufacturer | BOM, work orders, WIP / costing | ✅ | `Bom.java` (multi-level explosion), `web/.../manufacturing/work-order-*`, `wip-reconciliation.component.ts` |
| | MRP (material requirements) | ❌ | Searched "mrp\|materialRequirement": nothing |
| | Quality control / inspection | ❌ | Searched "qualityCheck\|inspection": nothing |
| | Batch / lot production traceability | ❌ | `docs/PATH-TO-FULL-ERP.md:252` lists it unchecked |
| Service business | Service items, projects, tasks, timesheets | ✅ | `ProductType.SERVICE`; `B/modules/projects/domain/entity/ProjectTask.java`, `ProjectTimesheet.java` |
| | Invoice from billable timesheets | 🟡 | `is_billable` flag at `ProjectTimesheet.java:54`. Searched "invoice" in `projects/service`: nothing generates an invoice |
| | Recurring billing (retainers, rent, contracts) | 🟡 | `StandingOrder.java:18` produces Sales Orders on a schedule, not invoices |
| | Appointments / bookings | ❌ | The "booking" hits are in GL config and POS comments only |
| | Job cards / field service | ❌ | As in the electronics row |

### Competitor parity (vs Odoo CE, Zoho Inventory/Books, QuickBooks Online, Tally, local POS)

| Capability | Status | Evidence |
|---|---|---|
| E-commerce / online store / marketplace sync | ❌ | `docs/PATH-TO-FULL-ERP.md:159` unchecked. "storefront" hits are only a Flutter icon name |
| WhatsApp ordering / receipts | ❌ | WhatsApp appears only in `mobile_exec/lib/core/export/report_share.dart:41`, the phone share sheet for owner reports |
| Customer portal | ❌ | `PATH-TO-FULL-ERP.md:160` unchecked. "self-service" = password change only (`AuthController.java:75`) |
| Supplier portal | ❌ | `PATH-TO-FULL-ERP.md:198`. Searched "supplier.portal": 0 |
| Mobile-money API collection (M-Pesa, Tigo Pesa, Airtel Money, Selcom, AzamPay) | 🟡 | Manual tender only: `TenderType.MOBILE_MONEY` plus the typed reference (`ArReceiptServiceImpl.java:196`). Searched "selcom\|azampay\|clickpesa\|pesapal\|stk": no gateway |
| Bank feeds / statement import | ❌ | `B/modules/cashbank/service/BankReconciliation*` is manual. Searched "ofx\|mt940\|camt\|statement.import": nothing |
| Excel export | ✅ | `B/modules/reporting/export/TabularXlsxRenderer.java`. About 30 web report screens offer xlsx (ageing, statements, stock, VAT, payroll, purchases) |
| Excel import | 🟡 | 6 handlers: Customer, Supplier, Product, Price, Stock, BranchMenu (`*ImportHandler.java`). No import for opening balances, journals, open invoices or employees |
| Swahili / multi-language UI | ❌ | English-only (`PATH-TO-FULL-ERP.md:424`). Swahili appears only as Ctrl+K search keywords (`web/src/app/layout/shell/shell.component.ts:273`). No i18n framework in web; POS strings are English |
| Custom fields | ❌ | Searched "customField\|custom_field\|udf": nothing (only `costing/DimensionSlot.java`) |
| Document templates | 🟡 | `DocumentBranding.java` controls the header and footer, and `DocumentTemplate.java` holds a type, renderer_key and title. The layouts themselves are fixed and cannot be edited |
| Email invoices / statements to customers | ❌ | `EmailSender` is used only by `NotificationRaiserImpl.java:209` (internal notifications). Searched "sendInvoice\|emailInvoice": nothing |
| SMS (receipts, reminders, OTP) | ❌ | `NotificationChannel.java`: SMS "Reserved — not sent in v1" |
| Loyalty | ❌ | See the supermarket row |
| E-invoicing / TRA VFD integration | ❌ | See the fiscal row. ADR-0070 is unbuilt |
| Accountant access | 🟡 | An `ACCOUNTANT` role is seeded and multi-company membership exists (ADR-0046). An outside accountant with many client tenants needs a separate login for each one |
| Public API / webhooks / API keys | 🟡 | A REST API exists with Swagger (`/v3/api-docs`), but only user-JWT login. `NotificationChannel.WEBHOOK` is "Reserved". Searched "apiKey\|personal.access.token": nothing |
| Multi-currency | ✅ | `B/modules/fx/` (rates, revaluation) |
| Owner mobile app | ✅ | `mobile_exec/` OrbixHQ (dashboard, quick sale, till close, stock receive), with PWA for iOS (ADR-0071) |

### Gaps

| ID | Gap | Type | Deal impact | Severity | Evidence |
|---|---|---|---|---|---|
| MKT-G01 | No TRA EFD/VFD integration: only `none` / `simulated` providers; the file-drop design is unbuilt | Compliance / integration | Every VAT-registered retailer must run a separate EFD and key each sale twice. Local POS products ship this built in | Critical | `B/platform/fiscal/FiscalisationConfig.java:28`; ADR-0070 status "Proposed… no code yet" |
| MKT-G02 | FEFO never applied: batches are received but never decremented on sale, so lot quantities, near-expiry figures and recalls are wrong | Vertical (pharmacy, agrovet, FMCG) | Fails the first pharmacy demo ("show me which batch I sold"). TMDA inspections need batch traceability | Critical | `StockBatchServiceImpl.consumeFefo` has no callers; `SaleIssueStockHandler.java` has no batch logic |
| MKT-G03 | No prescription capture, controlled-drug register, generic name or expired-sale block | Vertical (pharmacy) | Pharmacies cannot use it as their system of record. Competing pharmacy POS products have all of these | High | Searched "prescription", "controlled.drug", "genericName": 0. `expired` is a DTO flag only (`StockBatchServiceImpl.java:188`) |
| MKT-G04 | IMEI / serial captured at receipt but never assigned at sale; no warranty lookup | Vertical (electronics, phone) | A phone shop's core need ("which IMEI did this customer buy, is it under warranty") is missing | High | `StockSerialService.issue()` uncalled; no serial in `B/modules/sales`; "warranty" only in fixed assets |
| MKT-G05 | No repair / job-card / service-order flow | Vertical (electronics, service, garages) | Loses repair shops and service businesses to Odoo Repair / Field Service | Medium | Searched "job.card\|repair\|service.order": nothing relevant |
| MKT-G06 | Mobile money is manual only: no STK push, C2B callback or automatic matching (M-Pesa, Tigo, Airtel, Selcom, AzamPay) | Integration / payments | Most East African SME payments are mobile money. Local competitors match them automatically, which cuts cashier fraud and reconciliation time | High | `TenderType.MOBILE_MONEY` + typed reference only (`ArReceiptServiceImpl.java:196`); no gateway hits |
| MKT-G07 | SMS / WhatsApp to customers absent (receipts, invoices, payment reminders, debt follow-up) | Channel | SMS and WhatsApp are the expected customer channels in the region. Zoho and local products send both | High | `NotificationChannel.java` SMS / WEBHOOK "Reserved — not sent in v1"; WhatsApp only in the owner share sheet |
| MKT-G08 | Swahili UI absent (web, POS, OrbixHQ) | Localisation | Cashiers, waiters and storekeepers often prefer Swahili. Local POS vendors demo in Swahili | High | `PATH-TO-FULL-ERP.md:424`; Swahili only as search keywords in `shell.component.ts:273` |
| MKT-G09 | Route sales: no journey plan, visit check-in, GPS or offline van-sale app; van reconciliation is record-only | Vertical (distributor) | Distributors check "visit compliance" and "van stock truth" first. The current offer is weaker than dedicated SFA tools | High | `Route.java:20` free-text geography; `VanReconciliation.java:19` record-only; ADR-0074 quick sale has no route concept |
| MKT-G10 | Email invoice / statement / quotation to customer missing (SMTP is used only for internal alerts) | Channel | QuickBooks, Zoho and Odoo all have "Send" on every document. Here the user downloads the PDF and attaches it by hand | Medium | `NotificationRaiserImpl.java:209` is the only `EmailSender` use; no send-document endpoint |
| MKT-G11 | Loyalty points and gift vouchers / store credit absent (column exists, unused) | Vertical (retail, restaurant) | Supermarkets and cafes expect points at the till. Common upsell in local POS | Medium | `Customer.java:145` `loyalty_points` never referenced elsewhere; "voucher" = GL only |
| MKT-G12 | Promotions have no web UI (API only) | Usability / retail | The owner cannot set up "Buy 2 get 1" or a weekend discount without a developer | Medium | `PricingRuleController.java:101` `/promotions`; grep "promotion" in `web/src/app` = 0 |
| MKT-G13 | No e-commerce / online store / marketplace sync | Channel | Odoo and Zoho include a web shop, a common reason buyers pick them | Medium | `PATH-TO-FULL-ERP.md:159` |
| MKT-G14 | No customer portal (view invoices and statements, pay, reorder) | Channel | Wholesale and B2B buyers ask for it, and Zoho Books / Odoo include it | Medium | `PATH-TO-FULL-ERP.md:160` |
| MKT-G15 | No bank feed or statement-file import; reconciliation is manual | Integration / finance | QuickBooks and Zoho bank feeds are the accountant's top time-saver | Medium | `B/modules/cashbank/service/BankReconciliationServiceImpl.java`; no ofx / mt940 / camt / csv-statement hits |
| MKT-G16 | No public API keys, webhooks or integration accounts | Platform | Blocks integrations by partners and resellers (e-commerce, BI, payment aggregators) | Medium | WEBHOOK reserved (`NotificationChannel.java`); no API-key auth |
| MKT-G17 | No custom fields on master or transaction records | Platform | Common objection ("we track plot number / vehicle reg / IMEI2"). Odoo Studio and Zoho custom fields set the expectation | Medium | Searched "customField\|custom_field\|udf": nothing |
| MKT-G18 | Fixed document layouts (branding only) | Platform | Buyers want their own invoice or quotation look, plus terms, bank details and signature blocks | Medium | `DocumentTemplate.java` (type / renderer / title); `DocumentBranding.java` header and footer only |
| MKT-G19 | Excel import covers only 6 masters. No opening AR/AP invoices, GL opening trial balance, journals or employees | Onboarding / migration | Slows the switch from QuickBooks / Tally / Excel. Onboarding cost decides the deal for SMEs | Medium | `B/modules/*/service/*ImportHandler.java` (Customer, Supplier, Product, Price, Stock, BranchMenu) |
| MKT-G20 | No credit (on-account) sale at the POS till | Vertical (hardware, wholesale) | Counter staff at hardware and wholesale shops sell on account all day, so they would have to switch to the web screen | Medium | Searched `pos_app/lib` for "CREDIT_ACCOUNT\|creditLimit\|on account": nothing |
| MKT-G21 | No agent / salesperson commission calculation | Vertical (distributor, retail) | Agents are attributed to sales, but commission still has to be worked out in Excel | Medium | `PosSaleRequest.java:23` comment; no commission entity or report |
| MKT-G22 | No dimensional (cut-to-length) selling; deliveries have no vehicle, driver or trip | Vertical (hardware) | Iron-sheet, timber and wire sellers need it | Medium | Searched "cut.to.length": 0; `Delivery.java` has no driver or vehicle |
| MKT-G23 | Restaurant: no delivery order type, reservations or aggregator intake | Vertical (restaurant) | Mid-size cafes and restaurants with delivery riders, or listed on Bolt Food / Glovo | Low–Medium | `RestaurantOrderType` = DINE_IN, TAKEAWAY |
| MKT-G24 | No lay-by / instalment selling | Vertical (electronics, furniture) | A common payment model for phones and appliances | Medium | Searched "layaway\|instalment": HR loans only |
| MKT-G25 | Manufacturing: no MRP, QC or batch traceability | Vertical (light manufacturing) | Food, water and cosmetics makers need lot traceability for TBS / TMDA | Medium | Searched "mrp\|inspection": 0; `PATH-TO-FULL-ERP.md:252` |
| MKT-G26 | Service billing: no invoice-from-timesheet, recurring invoices or appointments | Vertical (service) | Consultancies, clinics and salons will choose Zoho or QuickBooks | Medium | `ProjectTimesheet.java:54` flag only; `StandingOrder.java:18` makes SOs; no booking entity |
| MKT-G27 | No shelf-label or barcode-label printing | Vertical (retail, hardware) | Needed whenever prices change in a supermarket | Low–Medium | Searched "shelf.label\|printLabel": nothing |
| MKT-G28 | Age-restricted flag stored but not enforced at the till | Vertical (bar, supermarket) | Liquor compliance claim is not backed by the till | Low | `RestrictedKind.java` referenced only by products and import code; `ageVerified` only carried in `OfflineSyncRequest.java:52` |
| MKT-G29 | Outside accountant serving many clients needs a separate login per tenant | Channel (accountant partners) | Accountant partner programmes drive QuickBooks and Zoho adoption | Low | `ACCOUNTANT` role seeded; tenant model in ADR-0062 / `MULTITENANCY-PLAN.md` |
| MKT-G30 | No supplier portal | Channel | Rarely asked for by SMEs | Low | `PATH-TO-FULL-ERP.md:198` |

Strengths that win deals and should be used in demos: restaurant depth (prep stations, kitchen
display, modifiers, split bill, waiter PIN, recipe deduction), an offline POS on Windows and Android,
the owner mobile app (OrbixHQ) with mobile POS, weighed barcodes, multi-branch with branch prices,
quotation → order → delivery → invoice, xlsx export on every report, and a full GL / AR / AP / VAT /
payroll back office in one product. Tally and local POS products rarely combine all of this.

### Top 5

1. **MKT-G01 — TRA EFD/VFD fiscal integration.** A legal precondition for every VAT-registered
   counter sale in Tanzania. Building ADR-0070 (file drop) would close it for Windows tills; Android
   tills and the shared instance still need a VFD API route.
2. **MKT-G02 / MKT-G03 — the pharmacy and agrovet basics.** Batch quantities never go down on sale
   (FEFO is never called), expired stock can be sold, and there is no prescription or controlled-drug
   register. This vertical cannot be sold today, although batch, expiry and the expiry report are
   already in place.
3. **MKT-G06 — mobile-money API collection and automatic matching.** This is how most of the
   region's SMEs get paid. Manual reference entry loses to local competitors and invites cashier
   fraud.
4. **MKT-G07 / MKT-G08 — SMS / WhatsApp to customers, and a Swahili UI.** Regional channel and
   language expectations. Both have half-built seams (the SMS channel enum is reserved; Ctrl+K
   already knows the Swahili terms).
5. **MKT-G04 / MKT-G09 — serial-at-sale with warranty for phone shops, and route-sales field
   execution (journey plan, visits, a van stock that moves).** The data models exist (serials at
   receipt, routes, VAN locations), but the selling-side half is missing, so the vertical demo
   fails at the decisive step.
