# ADR-0085: Restaurant: sold out, service charge, tips, kitchen cost, bookings, delivery, offline

Status: Accepted (owner rulings 2026-12-26). Migrations V139 to V143. Issues #499, #497, #500, #498, #496.

This is the contract between server, web and till. Anything a client omits keeps today's behaviour; response fields
are only added. Quantities and money are JSON numbers, ids are strings, entities are addressed by uid. No new permission codes.
A money action and its journal commit together or not at all. Every write is audited. Reads and writes prove company and
branch from the loaded row (`RestaurantScope`). "Void authority" is the rule that voids a sent item today: the permission, or a
named manager's step-up approval.

## A. Sold out, service charge, tips

**A-1. Sold out.** `/api/v1/restaurant/sold-out`. Write: `RESTAURANT.KITCHEN.MANAGE` or `RESTAURANT.SETUP.MANAGE`. Read: those,
`RESTAURANT.ORDER.MANAGE` or `POS.SALE.CREATE`.
- `GET ?branchUid?` -> `[{uid, productUid, productId, productName, limitQty, remaining, markedByName, markedAt}]`, today's rows only.
- `PUT` `{branchUid?, productUid, limitQty}`: 0 = sold out, N = only N left, counted from now. Sending it again replaces it.
- `DELETE /product/uid/{productUid}?branchUid?`: available again.
- A row counts only on its `business_date` (company calendar), so it ends the next day without a job.
- Used = base quantity on order lines added after `counted_from` that are not void, plus till sales since then that did not come
  from a restaurant order.
- Refusal codes `SOLD_OUT` and `ONLY_N_LEFT` (the message names the item and how many are left) on add line, raising a quantity and a
  direct till sale. Checked beside the branch menu, under a row lock so two tills cannot take the last one.
- Both refusals are HTTP 422 with `data.errorCode`, like the other till refusals. Priced add-ons are checked too. `DELETE` answers 204 whether or not
  the item was marked. Raising a line ordered before the mark lowers `limitQty` by the raise, as that line is not counted.
- Paying an existing order never checks it, since the food was served. An offline sale that syncs later is never refused.

**A-2. Settings.** `GET/PUT /api/v1/restaurant/settings?branchUid?` (read: order or setup permission; write: setup)
`{serviceChargePercent, serviceChargeDineIn, serviceChargeTakeaway, serviceChargeProductUid, serviceChargeProductName, deliveryFeeAmount,
deliveryFeeProductUid, deliveryFeeProductName}`. A percent above 0 needs a charge product and a fee above 0 a fee product: active, non-stock
service products of the company with a selling unit. VAT follows the product. No row = everything off. A delivery order never carries the service charge.
On `PUT` an omitted field is left as it is and an empty product uid clears it. The two products cannot be added to an order by hand.

**A-3. Charge on the bill.** Base = gross of the food after discount. The charge is one extra line on the sale, sold as the charge product at
exactly that amount including VAT; `RestaurantBillCalculator` prices bill, quote and sale the same way and payment still compares totals. It needs
no price-list price, is never discounted, never typed by a till, and is left out of food reports.
Bill, quote and order DTOs gain `serviceChargePercent`, `serviceChargeAmount`, `serviceChargeRemoved`, `deliveryFeeAmount`, `depositAvailable`, `amountDue`.
Charge and fee are not repeated in the bill's `lines`. `service_charge_amount` is stored at payment.
Quote: `undiscounted` and `discount` are about the food, so `undiscounted - discount + serviceChargeAmount + deliveryFeeAmount = gross`.
Order: `serviceChargePercent` is the percent now in effect, `serviceChargeAmount` is null until paid, `amountDue` is null while OPEN, the printed total
less `depositAvailable` while BILLED and 0 once closed. Changing the charge puts a BILLED order back to OPEN, like any other change.
`POST /api/v1/restaurant/orders/uid/{uid}/service-charge/remove` `{reason, authorisedByUid?}` and `.../restore`: void authority.
Each order of a split or merge works out its own charge; a removal is not carried over.

**A-4. Charge in the ledger.** The net of the charge line credits `SERVICE_CHARGE_REVENUE` and the rest `SALES_REVENUE`. Voids and returns
debit the same accounts. The posting retry store carries the split. Waiter reports show the charge apart from food: waiter sales, bills, bills summary and dashboard gain
`serviceCharge` and `deliveryFee`, and waiter `amount` is the food only. The Z-read, the session report and the general sales report keep the charge
as an item, so that they still add up to the takings.

**A-5. Tips.** Pay accepts `tips: [{tenderType, amount, cashBankAccountId?, reference?}]` (CASH, MOBILE_MONEY, CARD), credited to the order's current
waiter. A tip is never in `tenders`, the sale total, revenue or VAT; change is worked out before it.
`POST /api/v1/restaurant/orders/uid/{uid}/tips` (same fields plus `sessionUid`; send an `Idempotency-Key`) adds one while the shift is open.
`GET .../orders/uid/{uid}/tips` lists them. `POST /api/v1/restaurant/tips/uid/{uid}/void` `{reason, authorisedByUid?}` needs void authority and is
refused when the waiter's unpaid balance would fall below zero, or once the shift that took the tip is closed, as its cash has then been counted.
Both answer `{uid, orderUid, orderNumber, waiterUid, waiterName, tenderType, amount, currency, reference, takenAt, takenByName, voided, voidReason}`.
Journal: DR the tender's account / CR `TIPS_PAYABLE`. A cash tip raises the shift's expected cash; mobile and card tips raise that tender's system
amount in the close counts. Voiding the sale leaves the tip. The cash book mirrors every tip.
A tip goes to the account a sale paid the same way at that till goes to. X-read and Z-read gain `tips: [{tenderType, amount}]`; their sales figures leave tips out.
- `GET /api/v1/pos/sessions/uid/{uid}/tips/balances` -> `[{waiterUid, waiterName, unpaid}]` for the branch.
- `POST /api/v1/pos/sessions/uid/{uid}/tips/payout` `{waiterUid, amount, authorisedByUid?}` with `Idempotency-Key` (required): payout type `TIP_PAYOUT`, DR `TIPS_PAYABLE` / CR CASH, permission
  as for a till payout, never above the balance or the drawer's cash, serialised per waiter. The ordinary payout endpoint refuses `TIP_PAYOUT` and `DEPOSIT_REFUND`.
  "Still being recorded" (sales, tip payouts, safe drops, top-ups) is a 409 with `data.errorCode` = `IN_FLIGHT`.
- `GET /api/v1/reports/restaurant/tips?from&to&branchUid?` and `/export`:
  `{rows:[{waiterUid, waiterName, cash, mobile, card, total, paidOut, unpaid, serviceCharge}], totals}`. `unpaid` is what was owed at the
  end of the `to` day. What a waiter is owed is kept per branch.

## B. Kitchen cost

**B-1. Waste and staff meals.** Write-offs accept `WASTE` and `STAFF_MEAL`. A dish with a recipe that is not `madeInBatches` is exploded into its ingredients on
the document's lines when it is created. A second person approves, as today. Debit `FOOD_WASTE` or `STAFF_MEALS`. Neither reason can be chosen on a plain adjustment.
`locationUid` is optional: omitted on create = the branch's default stock location, on update = the location the draft already has. A caller with `STOCK.WRITEOFF.CREATE` but not `INVENTORY.EXPIRY.VIEW`
may read the list and one document, but only those they created (another's = not found).
`GET` the list with `mine=true` gives only the caller's own documents, also to a caller who may see all.
A `WASTE` or `STAFF_MEAL` line that names no batch takes the item's batches at approval, earliest expiry first, then stock in no batch, then expired batches.
Other reasons are refused at approval when only stock in batches is left, as today.

**B-2. Voided cooked food.** Voiding a sent line and cancelling an order take `outcome` `MADE` or `NOT_MADE`; omitted = not asked and nothing moves.
`MADE` issues the ingredients (or the item itself, when it is held in stock) to `FOOD_WASTE` at once, through an outbox event handled in the stock module.
Short stock never blocks a void.

**B-3. Recipes.** Component `yieldPercent` (above 0, up to 100, default 100): used = quantity * 100 / yield, worked out in the one resolver that sales, waste, batches
and reports share. Product `madeInBatches`: a sale or a recipe takes the item itself from stock instead of its recipe; it must be a stock item with a recipe.
`GET /api/v1/products/uid/{uid}/recipe-card?branchUid?` -> `{productUid, productName, sellingPrice, currency, netPrice, cost, marginAmount, foodCostPercent,
components:[{productUid, productName, unitName, quantity, yieldPercent, usedQuantity, unitCost, cost}], missingCost:[names]}`, for callers who may see cost today
(`PRODUCT.VIEW` and `INVENTORY.VALUATION.VIEW`). Money is null when it is not known. An ingredient with no cost is in `missingCost` and `cost` leaves it out.
`yieldPercent` is on `POST /api/v1/products/uid/{uid}/components` (optional) and on every component returned. `PUT .../components/{componentUid}` `{quantity, yieldPercent?}` changes one
in place (`PRODUCT.MANAGE`). `madeInBatches` is on the product response and is set on product update only (omitted = unchanged), because a new product has no recipe yet.
A sale's movements record which dish used them and how many, so a return puts back exactly what the sale took even if the recipe or yield has changed since.

**B-4. Batches.** `/api/v1/kitchen/batches`, stock module. Create and list: `STOCK.WRITEOFF.CREATE`. Reverse: `STOCK.WRITEOFF.APPROVE`.
`POST` `{branchUid?, locationUid?, productUid, quantity, lines?:[{productUid, quantity}], lotNumber?, expiryDate?, note?, idempotencyKey?}`; no lines = what the recipe says.
`GET ?branchUid&from&to&page&size`, `GET /uid/{uid}`, `GET /preview?productUid&quantity&branchUid?&locationUid?` (lines with on hand and short), `POST /uid/{uid}/reverse` `{reason}`.
Movements `PRODUCTION_ISSUE` and `PRODUCTION_RECEIPT`. A reversal posts `PRODUCTION_ISSUE_REVERSAL` and a negative `PRODUCTION_RECEIPT`. The batch costs what went in, so stock value moves between items and total stock value does not change: no journal.
Refused when an ingredient is short, and on reverse when some of the batch was used. Numbers KB-0001.
The product must be `madeInBatches`. Items tracked by serial number cannot be made or used. When the product keeps batches and no `lotNumber` is given, the batch number is the lot.
One exception to the unchanged total: an item sold below zero before it ever had a cost is valued as on its first goods receipt, because those sales
still wait for their cost in GL Posting Exceptions. A line with quantity 0 means the ingredient was not used.
- Batch: `{uid, number, branchUid, branchName, locationUid, locationName, productUid, productName, unitName, quantity, unitCost, totalCost, lotNumber, expiryDate, note, status
  (POSTED or REVERSED), createdAt, createdByName, reversedAt, reversedByName, reverseReason, lines:[{productUid, productName, unitName, plannedQuantity, quantity, unitCost, value}]}`.
  `unitCost`, `totalCost` and `value` are null for callers without `INVENTORY.VALUATION.VIEW`. The list has the same shape with `lines` empty, newest first, paged as elsewhere.
- Preview: `{productUid, productName, unitName, quantity, locationUid, locationName, lines:[{productUid, productName, unitName, quantity, onHand, short}]}`; `short` is the
  quantity missing, 0 when there is enough.

**B-5. Reports** under `/api/v1/reports/restaurant/`, each with `/export`; the other restaurant reports' permission plus cost visibility.
- `ingredient-use?from&to&branchUid?`: `{productUid, productName, unitName, opening, received, transfers, closing, actualUse, expectedUse, waste, staffMeals, difference,
  differenceValue, counted}`. Expected = recipes of what was sold. Opening plus movements must equal closing; `counted` = a stock count fell in the period.
  Answered as `{company, fromDate, toDate, branchUid, category, currency, rows[], totals:{differenceValue}, generatedAt}`. Items that moved or were counted in the period are listed. Optional `category` (a product category) narrows the items.
  `transfers` is in less out. `actualUse` = opening + received + transfers - closing. `difference` = actualUse - expectedUse - waste - staffMeals, so above 0 means stock is missing.
- `food-cost?from&to&branchUid?`: `{sales, foodCost, foodCostPercent, waste, wastePercent, staffMeals, byCategory[], byDish[]}`; sales without VAT, charge or fee.
  Till and restaurant sales only, net of returns. Also `company, fromDate, toDate, branchUid, currency, generatedAt` and `unknownCostSales` (sales whose cost is not known; they are in `sales` but `foodCostPercent` leaves them out).
  `byCategory`: `{category, sales, foodCost, foodCostPercent}`. `byDish`: `{productUid, productName, category, quantity, sales, foodCost, foodCostPercent}`; an unknown cost is null.

**B-6. Bar.** An open bottle is counted as a part of its unit (0.4) on the ordinary stock count, and `ingredient-use` filtered by category is the bar report.

## C. Bookings and delivery

**C-1. Bookings.** `/api/v1/restaurant/reservations`, `RESTAURANT.ORDER.MANAGE`.
`POST` and `PUT /uid/{uid}` `{branchUid?, guestName, guestPhone?, partySize, reservedFrom, reservedUntil, tableUids[], note?}`; `GET ?branchUid&from&to&status`; `GET /uid/{uid}`;
`POST /uid/{uid}/seat` `{tableUid?, waiterUid?}` opens the DINE_IN order and returns it; `/cancel` `{reason}`; `/no-show`.
Row: `{uid, number, guestName, guestPhone, partySize, reservedFrom, reservedUntil, tables:[{uid, name}], note, status, orderUid, depositHeld, currency, deposits[]}`.
Two bookings may not hold one table at overlapping times (409; tables are locked in id order). The table list gains `nextReservation {uid, guestName, partySize, reservedFrom}`
when one starts within 60 minutes or is running and not seated. The till shows RESERVED and warns; it never refuses to seat. Cancelling is refused while a deposit is held.
Details:
- `from`, `to` on the list are days (`2026-12-26`) in the company's calendar and go by the day a booking is for: no `from` = today, no `to` = that one day. `status` may repeat.
- `tableUids` may be empty; then `seat` needs `tableUid`. Otherwise `seat` takes the first booked table in floor order. `PUT` sends every field again; the branch never changes.
- `reservedFrom`, `reservedUntil` are instants. Only a BOOKED booking can be changed, seated, cancelled or marked no-show, and a no-show only once its time has come.
- A seated booking holds its tables until its order is paid or cancelled. When its order is merged into another, the booking and its deposit follow the guests.
- `currency` is the company's. `deposits[]` = `{uid, entryType, tenderType, amount, currency, reference, reason, createdAt, createdByName, returned}`; `returned` = the sale it paid was voided.
  The row also carries `cancelReason`.

**C-2. Deposits.** `POST .../reservations/uid/{uid}/deposits` `{sessionUid, tenderType, amount, cashBankAccountId?, reference?, idempotencyKey}`: DR the tender's account / CR
`CUSTOMER_DEPOSITS`; raises the shift's expected money like a tip.
`.../deposits/refund` `{sessionUid, amount?, reason, authorisedByUid?, idempotencyKey}`: void authority, cash only, payout type `DEPOSIT_REFUND`.
`.../deposits/keep` `{reason, authorisedByUid?}`: void authority, NO_SHOW only; DR `CUSTOMER_DEPOSITS` / CR `SALES_REVENUE`, without VAT until the accountant rules.
Pay takes `useDeposit` (default false). True puts the held deposit, up to the bill total, on the sale as a `DEPOSIT` tender built by the server; `tenders` cover the rest and what is left over stays
held for refund. A `DEPOSIT` tender sent by any client is refused. Balance = TAKEN - USED - REFUNDED - KEPT, under a lock on the booking. Voiding a sale that used a deposit puts it back.
Details:
- Who: take needs `RESTAURANT.ORDER.MANAGE` and `POS.SALE.CREATE`; refund `RESTAURANT.ORDER.MANAGE` and `POS.SESSION.OPEN`; keep `RESTAURANT.ORDER.MANAGE`. Refund and keep also need void
  authority. All three answer 200 with the booking row as it now stands, so `depositHeld` and `deposits[]` are current.
- The key is the `Idempotency-Key` header or `idempotencyKey` in the body (keep has it too); the header wins. At most 64 characters; take and refund need one. The same key twice does nothing
  the second time and answers the row, also after the shift has closed. The same key on another booking, or for another kind of entry, is a 409.
- Take: CASH, MOBILE_MONEY or CARD, in the company's currency, on an open shift of the booking's branch, while the booking is BOOKED or SEATED with its order unpaid.
- Refund: no `amount` = all that is held; never more than is held or than the drawer should have, whatever way the deposit was paid. Allowed in any status, so also what a bill left over.
- Keep: all that is held. It moves no cash and needs no shift.
- `depositAvailable` on order, bill and quote is all that is held for the bookings on the order, which may be more than the bill; `amountDue` = the total less it, never below 0.
- With `useDeposit`, `expectedTotal` is still the whole bill. `tenders: []` says nothing more was paid and is right only when the deposit covers the bill; no `tenders` = the rest in exact cash.
  Refused as `REJECTED` with `errorCode`: `NO_DEPOSIT` (none held), `DEPOSIT_TOO_SMALL` (tenders do not cover the rest), `DEPOSIT_COVERS_BILL` (more than the rest was taken, other than cash
  change). The rest may go on account. Two bookings on one order pay in the order they were made. The deposit is the invoice's payment of type `DEPOSIT`.
- Returns: returned items are paid back in cash from the drawer, as for a card sale, and the deposit stays used. A sale with returned items cannot be voided (ADR-0072), so no money goes back twice.
- X-read and Z-read gain `deposits: {taken: [{tenderType, amount}], used}` beside `tips`. `taken` is in no sales figure; its cash is in the expected cash and the other types raise their system amount
  in the close counts, as tips do. `used` is what this shift's sales used, voided ones left out, and is also their `DEPOSIT` row in `tenderSubtotals`. Money given back is the `DEPOSIT_REFUND`
  payout. `DEPOSIT` is not counted at close.

**C-3. Riders.** `GET/POST /api/v1/restaurant/riders`, `PUT /uid/{uid}` `{name, phone?, status}`; write `RESTAURANT.SETUP.MANAGE`.
Row `{uid, name, phone, status}`. `GET` takes `branchUid?` and `POST` a `branchUid` in the body; read also with `RESTAURANT.ORDER.MANAGE`. No `status` on `POST` = ACTIVE.

**C-4. Delivery.** An order of type `DELIVERY` is opened with a customer name and `delivery {phone, address, feeAmount?, riderUid?}`. The fee is one line on the sale, like the charge. No `feeAmount` when opening = the branch's usual fee; 0 = free. A fee above 0 needs the fee product in the settings and is charged in the company's currency only.
`PUT .../orders/uid/{uid}/delivery` changes it while live; `POST .../delivery/out` `{riderUid?}`, `.../delivery/delivered`, `.../delivery/returned` `{reason}`.
A delivery order's kitchen slips (`send`, reprint, voids and `/kitchen/slips`) carry `customerName` and `delivery {phone, address}`; both are null on every other order.
The order DTO gains `delivery {phone, address, feeAmount, riderUid, riderName, status, sentOutAt, deliveredAt, returnedAt, returnReason}`.
The order stays unpaid under the rider until it is paid. A returned order is then cancelled in the ordinary way. It is not sent out again; staff make a new order. Changing the fee needs no manager (both owner rulings, 2026-12-26, to be revisited if restaurants ask).
All four answer with the order. On `PUT` a field left out stays as it is and an empty `riderUid` takes the rider off. PREPARING -> OUT (needs a rider and an item) -> DELIVERED;
RETURNED from OUT or DELIVERED. An order paid in advance can still go out. A delivery is never split, merged or moved to a table.
`GET /api/v1/restaurant/deliveries?branchUid&status&riderUid&from&to` -> orders, by the day they were opened; no dates = every unpaid delivery and today's; `status` is the delivery's. `GET /api/v1/restaurant/riders/owing?branchUid` -> `[{riderUid, riderName, orders, amount, unpriced}]`.
An order that cannot be priced (an item without a price, say) never fails either list: `orders` counts it, `unpriced` says how many there are and `amount` is the total of
the others, null when none could be priced. In the deliveries list `amountDue` is null for every order without a printed bill. `settle` still refuses such an order.
`POST /api/v1/restaurant/riders/uid/{uid}/settle` `{sessionUid, orderUids[], tenderType, cashBankAccountId?, customerId, currency, idempotencyKey}` pays each order in full, all or none.
Also `reference?` and `ageVerified?`; the key is at most 50 characters. An order that names its own customer is sold to that customer. CASH, MOBILE_MONEY or CARD. Owing counts the unpaid orders
that are OUT or DELIVERED: the printed bill's total, else today's price. Answer `{riderUid, riderName, total, currency, payments:[{order, invoice}]}`; a refusal reads like `pay`'s.

**C-5. Reports**: `deliveries` (orders, fees and average minutes by rider) and `reservations` (booked, seated, no-show, cancelled; deposits taken, used, refunded, kept), with `/export`.
Both `?from&to&branchUid?`, permission of the other restaurant reports, and carry `company, fromDate, toDate, branchName, currency, rows, totals, generatedAt`.
`deliveries` rows by rider, of the orders sent out in the period: `{riderUid, riderName, orders, delivered, returned, fees, averageMinutes}`; fees leave out returned and cancelled orders,
minutes run from sent out to delivered. `reservations` rows by day: `{date, booked, seated, noShow, cancelled, guests, depositsTaken, depositsUsed, depositsRefunded, depositsKept}`;
`booked` is every booking for that day, deposits count on the day the money moved, and one used on a voided sale is not counted as used.

## D. Without internet

One main till per branch (`pos_tills.restaurant_offline_main`) opens orders, prints slips, bills and takes payment; other devices show "No internet. Use the main till." and wait.
V141 already holds what this needs: no migration and no permission code. It builds on ADR-0068: the queue, the holding of refused sales and the review stay as they are.

**D-1. The main till.** `PUT /api/v1/pos/tills/uid/{uid}/restaurant-offline` `{main}`, `POS.TILL.MANAGE`. The till must be allowed offline and not be a phone till. Choosing one clears the
branch's previous one in the same transaction. `PosTillDto` gains `restaurantOfflineMain`; when it is absent (older server) the till keeps today's offline screen.
Online, the main till saves tables, live orders, stations, category routes, choices, settings and the sold-out list every 20 seconds, also while an order is open.

**D-2. Allowed offline.** Open DINE_IN and TAKEAWAY orders; add to orders already on the till; change or remove items added offline and not yet sent; send slips to printers this till reaches
(otherwise "{station} has no printer on this till. Tell them yourself."); print the bill; pay by cash, mobile money or card, mixed on one bill, with tips. Walk-in customer only.
Refused, each with its message: void, cancel, discount and removing the charge ("This needs a manager and the internet."); changing an item from before the outage ("This item can be changed when
the internet is back."); split, merge, transfer, move table ("Not possible without internet."); deliveries, bookings, tip payout, sold-out changes ("This needs the internet."); using a deposit
("The deposit cannot be used without internet. Take the full bill and give the deposit back later, or wait.").

**D-3. Numbers and keys.** An order prints as `R-{device}-{000012}`; the server gives its ordinary number at sync. `clientKey` = that number + `|` + a UUID, at most 64 characters, stored in
`offline_client_key`. The till makes the ULID of each line. Receipts keep `OFF-` numbers, say OFFLINE and carry no fiscal block.

**D-4. The till only adds, it never overwrites.** The server does not add again a line uid it already has on that order, and refuses one that belongs to another. One case changes a known line: it is on this
order, still unsent on the server (not sent, not voided), and the request has `sentAt` (its slip was printed offline; the add's answer was lost, or it was added online just before the outage). It is then
recorded as sent, with that time, round, sender and station; quantity, price and note stay as the server has them, and a different quantity is named in the order result's `message`. A line already sent or
voided is untouched (first one wins, no error), as is every line of a cancelled or paid order. Such a line's `created_at` is moved to its `sent_at`, so the mark below covers it without a migration;
"only N left" then counts it from when it was sent. Its held flag is cleared. Lines a phone or the web added meanwhile stay.
A paid order with lines or quantities the guest was not billed for: these move to a new open order on the same table (`followOnOrderUid`). A billed line voided meanwhile: the sale posts as charged
and is flagged; when it was voided as MADE the flag says its stock left twice. After reconnecting, the floor stays locked ("Sending orders") until the sync has answered.
Lines sent offline are stored with `created_at` = `sent_at`; the station feed and kitchen display leave them out, so no slip prints twice. Their station is kept, the Z-read needs it.

**D-5. Money.** The cached server price stands and a difference is flagged (ADR-0068). The till applies the cached charge percent to the food total; the server checks the sum and the 30% limit,
books it with the ordinary charge line and flags a changed percent. The server computes VAT. Sold out: the till counts down from the saved remainder on the same business day only; the sync never
refuses for it, and synced lines count from the time they were sent. Tips commit with the sale, dated when paid, for the order's waiter. Deposits stay held.

**D-6. Contract.** `POST /api/v1/pos/offline-sync`, all additions optional so older tills are unchanged:
- `restaurantOrders[]` (at most 200; handled after shifts and before sales): `{clientKey, orderUid?, offlineNumber, orderType, tableUid?, guestCount?, customerName?, notes?, openedAt, waiterUid?,
  waiterUnconfirmed?, billedAt?, billedTotal?, lines[{uid, parentUid?, productId, unitId, quantity, note?, course, held, addedAt, sentAt?, round?, sentByUid?}]}`. A line the server gave
  the till is sent the same way, with its `uid`, `productId`, `unitId` and `quantity` as the server had them, plus `sentAt`, `round`, `sentByUid`. `message` can be set on a `SAVED` order (quantity differs).
- `POST /api/v1/restaurant/orders/uid/{uid}/lines` (the only request that adds lines online; opening an order takes none) takes two optional fields, so an add whose answer was lost can be repeated, or
  synced offline, without a second line: `uid` (ULID made by the till) and `addOnUids` (map of modifierOptionUid to line uid, for priced options). A line with a `uid` is never merged into an unsent one.
  A `uid` already on this order returns the order unchanged, add-ons included, even when the line was changed, sent or voided since, or the order paid; on another order, or not a ULID, it is refused.
  An option not chosen or not priced is ignored. Without the fields, adding behaves as before. A line removed before sending is gone, so repeating its add puts it back.
  Two lines of 1 give the same quantities, sold-out count and stock as one line of 2; and the bill groups them into one row with the same VAT. Only the kitchen slip and the order screen show two rows of 1.
- `sales[].restaurant`: `{clientKey, orderUid?, lines[{uid, quantity}], serviceChargePercent, serviceChargeAmount, tips[{tenderType, amount, reference?}]}`. `sales[].lines` holds the food only;
  `grossTotal` includes the charge; tips are outside `tenders`.
- The answer gains `restaurantOrders[]`: `{clientKey, orderUid, orderNumber, status: SAVED|REFUSED|DEFERRED, followOnOrderUid?, message?}`. An order missing from the answer is sent again.
- The order DTO gains `openedOffline`, `offlineNumber`, `offlinePaymentHeld`.

The restaurant block sits inside the sale, so hold, review and "Post sale" keep using `held_request`. Both sides test against `docs/decisions/0085-offline-samples.json` (request, answer and totals).

**D-7. Failures.**

| Case | Result |
|---|---|
| Till stops mid-sync | The queue remains and is sent again; keys and line uids prevent repeats |
| Order saved, sale not | The order is open on the server; the sale stays queued and pays it on retry. Sale, order payment and tips commit together |
| Online payment got no answer, then paid offline | Same key again; the sync answers `ALREADY_POSTED` |
| Shift closed before the sync | The sale is held. Until it is posted, pay, settle and cancel of that order are refused: "Payment for this order is waiting for a manager." "Post sale" also books the tips |
| Price changed | The sale stands, `PRICE_DIFFERENCE` |
| Order cancelled on the server, then paid offline | Posted on a new order under the client key, flagged |
| Order cancelled or paid on the server, unpaid items added offline | They go to a new open order on that table |
| Order already paid elsewhere | Held, never a second sale; a manager checks whether the guest paid twice |
| Unpaid order refused | Stays on the till with the reason until staff dismiss it |

V114 limits the review kinds, so a bill that differs uses `PRICE_DIFFERENCE` with a clear detail text.

**D-8. Kept simple for now.** Splitting a bill needs the internet; mixed payment types on one bill do not. Waiters cannot be checked offline, so the cashier picks the waiter's name without a PIN and
the order records it as unconfirmed (`waiterUnconfirmed`, kept in the audit entry).

**D-9. As built on the server.** Where this differs from the text above, this is what happens. Samples: `0085-offline-samples.json`.

*The batch*
- `restaurantOrders` in the answer is always present (empty for a shop till). `orderNumber` is null for `REFUSED` and `DEFERRED`, and `orderUid` then repeats what was sent.
- An order is `DEFERRED` when the tenant is read-only for its subscription, or the signed-in user may not take restaurant orders (`RESTAURANT.ORDER.MANAGE`). Its sale is `DEFERRED` with it.
- A `REFUSED` order's sale is `HELD`. If saving an order fails unexpectedly, the order and its sale are both left out of the answer and sent again.
- Sync needs the till to be allowed offline, not to be the main till still: the choice may have moved since the outage. Turning offline selling off, or deactivating the till, clears the choice.
- A line uid already on another order is skipped when it is the same item in the same branch (a split, merge or payment moved it) and refused otherwise.
- An order made because the one named was cancelled or paid has the key `{clientKey}~2` (`~3`, ...).
- `followOnOrderUid` can come from the sale (unbilled items). It is then reported under the order's `clientKey`, also when the order was not in the batch (`orderNumber` null). It is not repeated on `ALREADY_POSTED`.
- A `waiterUid` or `sentByUid` that does not name a user who may take orders falls back to the signed-in user; the order is not refused.
- `billedAt`/`billedTotal` keep the order `BILLED` only when nothing was added to it after `billedAt`.
- A `DINE_IN` order is accepted on a table that has been switched off meanwhile.

*Money*
- The service charge is booked as the till charged it. Above 30% (percent, or amount against the food plus one smallest unit) the sale is `HELD`. A percent that differs from the server's, and a gross that differs, are flagged.
- Tips are dated when paid, or today when that day's accounting period is closed.
- "Post sale" moves the late cash tips out of over/short by a journal of their own, so voiding the sale later does not undo the tip's move.
- While a sale is held, the order's `offlinePaymentHeld` is true and pay, settle, cancel, split and merging it into another order are refused (`errorCode` `PAYMENT_HELD`). Acknowledging the review item also lifts this.

*Kitchen*
- Lines sent offline are left out of the station feed and kitchen display, and of the kitchen speed report. Voiding one later still prints its void slip and shows on the display.
- While a payment is held, everything that changes what the order owes answers `PAYMENT_HELD`: pay, cancel, add, remove, void or re-quantify an item, split, merge either way, the service charge and the
  delivery fee. Moving the table, notes and sending to the kitchen stay allowed.
- A `DEFERRED` order's `message` says whether the plan or the user's permission is the cause.
- An offline line uid already used on an unrelated order or in another company, or longer than 26, answers `REFUSED`.
