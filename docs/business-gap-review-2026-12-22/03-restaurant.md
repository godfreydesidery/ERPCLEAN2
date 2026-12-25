## Restaurant & hospitality (deep dive)

Scope: what a café, restaurant or bar needs, compared with what is in the code on `develop`
(0d68b2f5). The target operator has waiters on Android handhelds and network kitchen and bar
printers. Every row below was checked in code; "unverified" marks the few points that were not.
Paths are relative to the repo root. `ROSI` = `backend/src/main/java/com/erp/modules/sales/service/RestaurantOrderServiceImpl.java`.

### What exists

The restaurant code lives in the `sales` module. It shipped through ADR-0065, ADR-0066 and ADR-0067,
with migrations V107–V112 and the V110 complimentary tender.

- **Floor and tables.** Tables are set up per branch, with name, seats and area, and can be added
  as a run ("T1 to T20"). Status is derived rather than stored: FREE, OCCUPIED or BILLED, plus
  "food ready". A table can hold more than one order. Moving an order to another table works
  (`PATCH /restaurant/orders/uid/{uid}`).
  Evidence: `RestaurantTable.java`, `RestaurantTableState.java`, `RestaurantSetupController.java`.
- **Open checks on the server.**
  - Orders are DINE_IN or TAKEAWAY and record guests (covers), customer, customer name (V112), the
    waiter who opened them and the waiter currently serving (V109).
  - Order states: OPEN → BILLED → PAID, or CANCELLED. Line states: PENDING → SENT → VOIDED.
  - Each line carries a note of up to 200 characters.
  - Evidence: `RestaurantOrderController.java`, ROSI.
- **Modifiers.**
  - Modifier groups have min/max rules.
  - An option linked to a product is a priced add-on. It becomes a child line that is priced, taxed
    and stock-deducted.
  - An option with no product is a text instruction.
  - Evidence: `RestaurantMenuController.java`, `ModifierGroup.java`, `ModifierOption.java`.
- **Courses, hold and fire.** Lines have courses 1–9 and a hold flag. `/send` sends the items that
  are not held; `/fire` releases one course.
- **Prep stations.**
  - Items are routed to a station by product category, with a default station for anything
    unmapped.
  - Slips go to network ESC/POS printers by raw TCP from the till, or to a USB printer on a PC
    through the polling print agent (`pos_app/lib/features/restaurant/station_print_agent.dart`).
  - Slips can be reprinted.
- **Kitchen display (KDS).** A web page at `/admin/restaurant/kitchen` shows each ticket's age in
  minutes and lets the kitchen mark items ready or undo that. There is a KITCHEN role bundle.
- **Void after send.**
  - Needs a reason, plus `RESTAURANT.ORDER.VOID` or a manager's step-up approval.
  - Prints a VOID slip and is audited.
  - Voided items appear in the payments and completion report (`ROSI:678-733`).
  - Cancelling an order that has sent items needs a reason.
- **Split, merge, transfer.**
  - Split by item, or by part of a line, into a new check (`/split`).
  - Split payment across tenders with ÷2/÷3/÷4 and a "Split bill" dialog.
  - Merge two orders (`/merge`).
  - Hand an order to another waiter with a manager's approval (`/transfer`).
- **Bill and payment.**
  - The bill is non-fiscal, priced on the server, and its reprint count is audited.
  - Payment becomes a POS sale atomically, with `PRICE_CHANGED` protection and idempotency.
  - An order discount (percent or amount) is spread over the lines, and the POS discount ceiling is
    enforced (`RestaurantDiscount.java`, `PosSaleServiceImpl.java:319-326`).
- **Complimentary.** A COMPLIMENTARY tender with approval, a "given to" field and a GL expense
  account (`V110__complimentary_tender.sql`, `PosSaleServiceImpl.java:666+`).
- **Waiter features.**
  - The WAITER role takes orders but cannot take money.
  - Waiter tiles and PIN sign-in.
  - "Who is serving?" on a shared till.
  - Table ownership, enforced by the till (ADR-0067).
  - Waiter mode for phones and tablets.
- **Recipes.**
  - Menu items with `product_components` deplete their ingredients at sale.
  - Recipe items are deliberately not blocked by negative stock.
  - Items that have a BOM explode through `BomExplosionService` (`RecipeExplosionResolver.java`).
- **Bar units.** Pack and unit conversions exist (`ProductBulkPack.factorToBase`).
- **Reports, web only.** All export to PDF and XLSX (`RestaurantReportController.java`):
  - dashboard and flash report
  - sales by waiter and waiter item detail
  - paid bills (detail and summary)
  - pending bills (detail and summary)
  - daypart (hour and weekday × department)
  - payments and completion: tenders, refunds, voided receipts, cancelled orders, voided items
  - spend per guest (`RestaurantInsightsQuery.java:177-265`)
  - POS session (shift) reports

### Gaps

| ID | Gap | Type | Business impact | Severity | Evidence | Known? |
|---|---|---|---|---|---|---|
| RST-G01 | **The restaurant does not work offline.** ADR-0068 D-6 designs offline for one till ("phase 2"), but nothing is built. Offline selling covers quick sales only. | MISSING | With a cloud-hosted server, an internet drop stops orders, kitchen slips, bills and payment for the whole floor in the middle of service. | High | `docs/decisions/0068-offline-pos.md:132-138,350`; nothing restaurant-related in `pos_app/lib/offline/`, `restaurant_register.dart` or `V114__offline_pos.sql` | Yes (designed, not built) |
| RST-G02 | **Restaurant receipts are not fiscalised (EFD/VFD).** The EFD file-drop design is *Proposed*, has no code, and its DDL is not approved. | RISK | Exposure to TRA compliance rules on every paid bill. The fiscal block is deliberately left off the receipt until real fiscalisation exists. | High | `docs/decisions/0070-efd-file-drop-from-windows-pos.md:3-9` (an untracked file) | Yes |
| RST-G03 | **Recipe dishes show zero cost and 100 % margin in the Profitability report.** COGS is grouped by the stock movement's product, which is the *ingredient*. The sold dish therefore finds no COGS row, and its cost defaults to 0 with no "unknown" flag. | RISK | Owners see restaurant dishes as pure profit, so pricing and menu decisions rest on false margins. | High | `backend/.../sales/service/ProfitabilityReportQuery.java:244-260` (`cogsRow == null → ZERO`) and `~358-370` (`GROUP BY sm.product_id`) | Partly: noted in an internal working note, never raised as an issue |
| RST-G04 | **No theoretical-versus-actual food or beverage cost.** Ingredients are depleted at sale, but no report sets that theoretical use against counted use, or food cost % against sales. | MISSING | The main restaurant loss control (theft, over-portioning, waste) is unavailable. Variances surface only as generic stock-count differences. | High | No "theoretical" anywhere in `backend/`; endpoint list in `api/RestaurantReportController.java` | No |
| RST-G05 | **No menu engineering** (popularity × margin: stars, plowhorses and so on). | MISSING | Menu decisions are made without the data. It also depends on RST-G03. | Medium | No match for `menu.?engineering`; the owner deferred the whole report (restaurant reports scope, 2026-11-03) | Yes (deferred) |
| RST-G06 | **Items voided after being sent never leave stock.** Stock and GL move only at payment, so food cooked and then voided (or on a cancelled order) is never issued and leaves no wastage record. | RISK | Cooked-and-binned food turns into unexplained count variance, and void abuse cannot be costed. | Medium | ADR-0065 D-8 ("Stock and GL are touched only here"); `ROSI:678-733` (voidLine calls no stock code) | No |
| RST-G07 | **No kitchen wastage or staff-meal log.** The only adjustment reasons are COUNT_CORRECTION, DAMAGE, SHRINKAGE, EXPIRY, RECEIPT_CORRECTION, OPENING_STOCK and OTHER. There is no wastage screen or wastage-by-reason report in the restaurant area. | PARTIAL | Prep waste, spoilage and staff meals are buried in generic adjustments, so the cost of waste cannot be managed. | Medium | `backend/.../stock/domain/enums/AdjustmentReason.java`; no match for `waste`, `staff meal` or `spoil` in `backend/` | No |
| RST-G08 | **Batch-prepared items (sauces, dough, stock) are poorly supported.** Recipes explode one level only, and a recipe ingredient that is not stocked is skipped silently (INFO log). The only way to produce a batch is a manufacturing work order. | PARTIAL | Ingredients of a nested house recipe are never depleted, or the kitchen has to run factory-style work orders. Both give inaccurate stock. | Medium | `backend/.../stock/service/RecipeExplosionResolver.java` (`SALE_MULTI_LEVEL=false`; non-stockable leaf `continue`) | Partly (the single-level choice is documented in OQ-BOM-05) |
| RST-G09 | **POS kit recipes have no yield or trim-loss factor and no plate-cost view.** `product_components` holds only a quantity. The BOM has `scrapPercent`/`yieldPercent` and a cost roll-up, but restaurants use kits (ADR-0058). | PARTIAL | Recipe quantities understate real usage, and there is no costed recipe card to set a price from. | Medium | `products/domain/entity/ProductComponent.java` (quantity only); `BomComponent.java:81`, `Bom.java:61`, `BomCostRollUpService.java`. Whether the roll-up handles kits is unverified. | No |
| RST-G10 | **No service charge** (a percentage per order, type or table, with its VAT treatment and its own revenue account). | MISSING | Venues that charge one must key it as a fake product line or do without. The charge cannot be reported or paid out. | Medium | "service charge" appears only in AP code; `RestaurantBillCalculator.java` and `RestaurantDiscount.java` handle discounts only | No |
| RST-G11 | **No tips or gratuity.** There is no TIP tender, tip line or tip pool. Only cash may be over-tendered, so a tip paid by mobile money or card cannot be recorded. | MISSING | Tips are untracked, or land in POS cash over/short. Staff tip disputes follow, and tips can be mixed into revenue. | Medium | `sales/domain/enums/TenderType.java` (CASH, MOBILE_MONEY, CHEQUE, CARD, COMPLIMENTARY); `PosSaleServiceImpl.java:330-350`; no match for `tip` or `gratuit` | No |
| RST-G12 | **No waiter commission or incentive calculation.** Sales by waiter exist; the only "commission" references are comments. | MISSING | Incentives are worked out by hand from exports. | Low | `RestaurantReportQuery.java:141-241`; the `commission` matches are comments only | No |
| RST-G13 | **No happy hour or time-of-day pricing.** `Promotion` has date bounds only (`LocalDate`), and the resolver's promotion path is marked "stays unwired". | MISSING | Happy hours and lunch specials need manual discounts with manager approval, or a duplicate product. | Medium | `products/domain/entity/Promotion.java:72-76`; `PriceResolutionServiceImpl.java:46`. Whether promotions reach POS prices at all is unverified. | No |
| RST-G14 | **No reservations or bookings.** No booking entity, no RESERVED table state, no deposits. | MISSING | Bookings are kept on paper, so tables get double-booked and there is no deposit control for events. | Medium | `RestaurantTableState.java` (FREE/OCCUPIED/BILLED); no booking or reservation entity (`reservation` matches are stock reservations only) | No |
| RST-G15 | **No delivery orders.** Only DINE_IN and TAKEAWAY exist. There is no address, phone, rider, delivery fee or dispatch status. | MISSING | Delivery runs off-system or as takeaway, with no rider cash accountability or fee revenue. | Medium | `sales/domain/enums/RestaurantOrderType.java` | No |
| RST-G16 | **No delivery-platform integration.** Aggregator orders cannot be brought in, and there is no commission or settlement reconciliation. | MISSING | Platform orders are re-keyed and platform payouts are reconciled by hand. | Low | No matches in `backend/`, `pos_app/lib` or `web/` | No |
| RST-G17 | **Customer tabs and charge-to-account are only partly supported.** An order can stay open as a tab, but payment must be fully covered by tenders and there is no ACCOUNT/credit tender. Tabs have no limit and no settlement to the customer's receivable account. | PARTIAL | Corporate or regular customers cannot run a monthly account from the POS, and open tabs carry unlimited exposure. | Medium | `PosSaleServiceImpl.java:338-350` ("do not cover the gross total"); `TenderType.java` | No |
| RST-G18 | **Waiters cannot close their shift.** Waiters have no session, and nothing forces open tables to be handed over or closed at shift end. A cashier's session can close with open orders after only a warning. If waiters collect cash or mobile money, there is no waiter cash declaration. | PARTIAL | End-of-shift accountability per waiter is manual, and tables left open across shifts are credited to whoever holds them at payment. | Medium | ADR-0065 D-5 (close is allowed and warned); ADR-0067 D-1; no waiter checkout endpoint in `RestaurantOrderController.java` | Partly |
| RST-G19 | **Unsent lines can be deleted or reduced with no reason and no audit.** This includes lines already shown on a printed bill. Drinks poured at the till are often never sent (ADR-0065 D-7). | CONTROL | A cashier or waiter can show the guest a bill, take the cash, then remove items before payment. Only the reprint count hints at it. | High | `ROSI:430-475` (`updateLine`/`deleteLine` call no `audit.record`); `ROSI:1007-1040` (bill is audited) | No |
| RST-G20 | **Table ownership is enforced only by the till.** Calling the API directly bypasses it. | CONTROL | A waiter could act on another waiter's table through the API. Every action is still attributed, so the risk is low. | Low | ADR-0067 D-3 and Consequences | Yes |
| RST-G21 | **Nothing escalates old unpaid or billed orders.** Revenue and stock move only at payment. A pending-bills report exists, but there is no ageing alarm and no end-of-day enforcement. | CONTROL | A walk-out or a "forgotten" bill leaves food consumed, revenue never recognised and stock overstated. | Medium | ADR-0065 D-5/D-8; `RestaurantReportController.java:172-216` (pending bills, report only) | Partly |
| RST-G22 | **No item-level comp with a reason code.** Complimentary is a tender (all or part of the bill) with a "given to" field. The discount is order-level and spread over the lines. | PARTIAL | Comps cannot be analysed by item and reason (manager meal, complaint, promotion). | Low | `RestaurantDiscount.java`; `V110__complimentary_tender.sql`; `PosSaleServiceImpl.java:666-700` | No |
| RST-G23 | **Bar stock by tot and bottle is only partly supported.** A tot can be modelled as a fractional pack (allowed, with a warning) or as a recipe kit. There is no partial or open-bottle count and no pour-variance report. | PARTIAL | Spirit losses, the highest-risk bar shrinkage, cannot be measured per bottle. | Medium | `products/service/ProductServiceImpl.java:843` (factor < 1 only warns); `ProductBulkPack.java` | No |
| RST-G24 | **Bar and kitchen stock cannot be depleted separately within a branch.** A sale issues from the branch's default location, and prep stations have no stock location. | PARTIAL | Bar and kitchen stock cannot be held accountable separately unless each is set up as its own branch. | Medium | `stock/service/StockServiceImpl.java:266-267` (default location for "location-unaware callers"); `PrepStation.java`. That SALE_ISSUE uses this path is likely but unverified. | No |
| RST-G25 | **The table map is a simple grid.** It groups by area, with no positions, no seat numbers on lines (so no split by seat) and no dirty or reserved state. | PARTIAL | Usable, but weaker for larger floors and for split-by-seat bills. | Low | `RestaurantTable.java` (name, seats, area, sortOrder); `RestaurantOrderLine.java` (no seat) | No |
| RST-G26 | **No quick "86" / sold-out toggle.** ADR-0073's branch menu is a setup-level control; the void reason "Out of stock" is all there is. | MISSING | Waiters keep selling items the kitchen has run out of, then void them. | Low | `pos_app/lib/features/restaurant/restaurant_dialogs.dart:247`; no sold-out flag in restaurant code | No |
| RST-G27 | **No kitchen speed reporting.** `ready_at` is recorded but no report reads it. The KDS shows ticket age, with no overdue threshold or alert. | PARTIAL | Ticket times and bottlenecks per station cannot be managed. | Low | `ready_at` is used only in entity, DTO and kitchen/order services; `web/.../restaurant/restaurant-kitchen.component.ts:113` | No |
| RST-G28 | **Instruction-only modifiers ("oat milk", "no sugar") do not change ingredient depletion.** | PARTIAL | Recipe depletion drifts on substitutions, which adds to the RST-G04 variance. | Low | ADR-0066 D-4 (an option with no product only adds to the note) | Partly (by design) |
| RST-G29 | **The flash report has no labour cost and no meal periods** (owner ruling; no attendance or shift data). | MISSING | Prime cost (food plus labour) cannot be tracked. | Low | Restaurant reports scope (2026-11-03) | Yes (owner: do not build) |

### Top 5

1. **RST-G01 — the restaurant stops when the internet drops.** Waiter handhelds and a cloud server
   are exactly the set-up where an outage halts service. Building ADR-0068 D-6 (offline on a single
   till) is the biggest risk-reducer.
2. **RST-G19 — unsent and billed lines can be removed with no reason and no audit.** This is a
   direct cash-skimming path at the counter. It needs a reason, an audit entry and approval once a
   bill has printed.
3. **RST-G03 + RST-G04 — food cost is wrong or missing.** Recipe dishes show 100 % margin, and
   there is no theoretical-versus-actual food cost. Owners cannot see their most important
   restaurant KPI. Fixing G03 is a prerequisite for menu engineering (G05).
4. **RST-G02 — no fiscal receipts on restaurant payments.** This is a regulatory exposure in
   Tanzania (ADR-0070 is still Proposed).
5. **RST-G06 + RST-G07 (with G23) — waste and bar losses are invisible.** Voided cooked food never
   leaves stock, there is no wastage or staff-meal log, and there is no bottle-level pour variance.
   Losses appear only as unexplained count differences.

Next tier: service charge and tips (G10/G11), customer accounts and tabs (G17), delivery orders
(G15) and happy-hour pricing (G13).
