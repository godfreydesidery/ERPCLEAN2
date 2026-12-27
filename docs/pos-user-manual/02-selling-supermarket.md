# Selling — Supermarket

This chapter walks you through ringing up a sale on the **Supermarket** register: the fast, scanner-first till mode built for grocery and convenience shops. By the end you will be able to add items by scanning, searching, or typing a code; sell by the carton or box as well as by the piece; fix a quantity or apply a line discount (and get it approved when needed); void or remove a line; clear an age check; choose a customer; and finish with **PAY**.

Before you can sell, you must be signed in and have an **open shift** (a cash session on a till). If you have not done that yet, see the *Starting and Ending a Shift* chapter (Chapter 2). Switching register modes is blocked once a sale is in progress, so the till stays in the mode you opened the shift in until the basket is empty.

> **A note that runs through this whole chapter.** Every amount you see on screen *before you take payment* is a **preview** — a helpful estimate that lets you and the customer see what is owed. The prices come from the ERP's own price lists, so the preview normally matches the bill exactly. Even so, the ERP server is the authority for price, VAT, discounts and the final total. When you complete the sale at the payment screen, the server works everything out again and returns the real figures; the printed receipt is built from that finalised sale, not from the preview. If a previewed price ever looks different from the receipt, the receipt is the one that counts.

---

## 1. The supermarket screen at a glance

**What it is.** The supermarket register fills the screen with two areas side by side: a wide **line grid** on the left (a spreadsheet-style list of everything in the basket) and a narrower **number pad** panel on the right.

**Why it exists.** Grocery checkout is high-volume and fast. The grid keeps the whole basket visible at a glance like a till roll, and the number pad lets you fix a quantity or discount without leaving the counter. Most sales need nothing but the scanner and the **PAY** button.

**When you use it.** Every supermarket-style sale, from a single chocolate bar to a full trolley.

**How it is laid out.**

| Area | Where | What it does |
|---|---|---|
| Search / scan bar | Top of the left side | Shows *Scan a barcode or search by code / name…*. Scans land here and you type codes or names here. It stays focused so the scanner can fire straight into it. |
| Line grid | Left, below the search bar | One row per basket line, with the columns **# · CODE · ITEM · UNIT · QTY · PRICE · DISC · TOTAL** and two action columns. |
| Total card | Top-right | The big running total under **TOTAL (TZS)**, the line and item counts, and the reminder *preview — ERP is authoritative*. |
| Customer chip | Right, under the total | Shows who the sale is for. Tap to change. |
| **× Qty** / **= Amount** / **− Disc** toggle | Right, mid-panel | Chooses what the number pad will set on the selected line. |
| **Approve discount…** | Right, under the toggle | Appears only when the selected line has a discount. See section 3.5. |
| Number box and keys | Right, lower | The number you are keying, the digits **0–9**, the **.** key, a backspace key, plus **Clear** and **Set qty** / **Set amount** / **Set disc**. |
| **Hold** / **Recall** keys | Right, under the number pad | Put the basket aside and bring it back later. See section 6a. |
| **PAY** button | Bottom-right, dark blue | Shows the preview total and opens payment for the basket. |

### Keyboard keys

On a Windows till you can work without the mouse. These keys do the same as the buttons:

| Key | What it does |
|---|---|
| **F2** | Go to the search bar |
| **F4** | Key a quantity for the selected line |
| **F6** | Change the unit of the selected line |
| **F7** | Recall a sale on hold |
| **F8** | Void the selected line, or bring it back |
| **F9** | Put the sale on hold |
| **F12** | **PAY** |

The keys do nothing while a window is open on top of the register. On the Pharmacy register only **F2** and **F12** work.

> **Tip.** When the basket is empty the grid shows a shopping-cart icon and the words **Scan or search to add items**. That is your cue that nothing has been added yet.

---

## 2. Adding items

There are several ways to put a product in the basket, and the search bar handles all of them. You do not pick a method — you just scan or type, and the till works out what you meant:

1. The till first looks for a **barcode** that matches what you entered, short barcodes and barcodes with letters included.
2. If no barcode matches, the till **searches** the product list on the ERP server. An exact product **code** match is added straight away; a single match is added straight away; several matches open a list for you to choose from.

Products and prices are read from the ERP. The prices in the basket are always read fresh; the prices shown in the search list are refreshed after every sale and at least every five minutes. So a price change made in the back office reaches the till within a few minutes, without restarting it.

> **The search bar is always listening.** After every item you add, the field clears itself and the cursor returns to it, ready for the next scan. You should rarely need to click into it.

### 2.1 Scan a barcode

**What it is.** Reading the product's barcode with the handheld scanner.

**How it works.** The scanner behaves like a fast keyboard: it "types" the barcode into the focused search bar and presses Enter for you. You do not press any button — just aim and pull the trigger.

1. Make sure the basket screen is showing (the search bar shows a small scanner icon on the left).
2. Point the scanner at the product's barcode and scan.
3. The item drops into the grid as a new line, any open search list closes, and the search bar clears, ready for the next scan.

If you scan the **same** ordinary product twice, the till does not create two rows — it adds one to the quantity on the existing line.

> **A scan always adds the item you scanned.** Even if a search list is open from something you typed earlier, scanning a barcode closes that list and adds the scanned product — never a row from the old list.

> **Note.** The scanner is a plug-in USB device that types codes into whichever field has focus. If a scan seems to "go nowhere", click once inside the search bar so it has focus, then scan again.

### 2.2 Carton and box barcodes

Some products are sold both by the piece and in a bulk pack — a carton of 24, a box of 12, a bale. If your administrator has set up the pack and given it its own barcode, **scanning the pack's barcode rings one pack**, not one piece. The **UNIT** column then shows the pack's unit (for example **CTN**) in bold blue, so you can see at a glance that the line is a pack.

You can also change a line to a pack by hand — see section 3.4.

### 2.3 Scale labels (weighed items)

**What it is.** Loose fruit, meat, cheese and similar goods are weighed at a scale that prints a barcode label with the **weight** built into it.

**How it works.** Scan the scale label exactly as you would any barcode. The item is added as its **own** line with the weighed quantity already filled in (for example 1.250 kg). It is never merged into another line, because each weighed pack is different.

> **Labels with a price.** Some scales print the **price** in the barcode instead of the weight. Scan them the same way. The line totals exactly the price on the label, and the till works out the weight from today's price. If the price has changed since the label was printed, the customer still pays what the label says. This works for goods sold by weight, volume or length. An item sold in whole pieces is refused, so key its quantity instead.

> **Tip.** If a scale label is wrong, weigh the item again and scan the new label, then remove the old line (see section 3.7).

### 2.4 Search by code or name

**What it is.** Finding a product by typing part of its code or name — useful when there is no barcode, the barcode will not read, or you are not sure of the exact item.

**How it works.** As you type, a list of matches drops down under the search bar. Each row shows:

| On the row | What it means |
|---|---|
| Code | The product code, on the left. |
| Name | The product name. |
| Price | The selling price for one base unit (one piece, one kg …), **including VAT**. *no price* (in orange) means the product has no price set — tell your supervisor before you sell it. |
| Stock | *N available* or *N in stock* for this branch, or **Out of stock** in red. |
| Age badge | **18+** or **21+** in orange if the item is age-restricted. |

1. Start typing part of the product **code** or **name**, for example `milk` or `BR-0123`.
2. The list appears with the first row highlighted.
3. Pick the product: click its row, **or** use the **↑** and **↓** arrow keys to move the highlight and press **Enter**.
4. The product is added to the basket, the list closes and the search bar clears.

If you type and press **Enter** before the list has appeared, the till adds the product straight away when your text is an exact product code or matches only one product. If nothing matches, you see *No match for "…"*.

> **"No match" and "Can't reach the ERP" are different.** *No match for "…"* means the ERP answered and has no such product. If the till could not reach the ERP at all — the network dropped for a moment — you see **Can't reach the ERP — check the connection.** instead. The product may well exist: check the network cable or Wi-Fi and scan again.

#### Items in several colours or sizes

When an item comes in several colours or sizes, the list shows it **once**, with the words **Several options**.

1. Tap the row, or press **Enter** on it. A window opens with every colour and size sold at your branch, each with its price and stock.
2. Tap a value at the top, for example *Blue*, to shorten the list.
3. Tap the one the customer wants. It goes into the basket.

Scanning the barcode, or typing the full code, still adds that exact item without asking. This also works while the till is offline. The Pharmacy and Restaurant registers ask which one in the same way. If a choice at the top leaves nothing, you see *None like that. Change the choice above.*

### 2.5 Type an exact code

**What it is.** Keying in a product's exact code and pressing Enter — the fastest add when you know the code.

1. Click into the search bar.
2. Type the exact product code.
3. Press **Enter** (or tap the blue **+** button at the right end of the bar). The item is added.

> **What the + button does.** Tapping **+** sends whatever is in the search bar through the same barcode → search steps described at the start of this section. If the search list is already showing for what you typed, **Enter** adds the highlighted row instead.

### 2.6 Phones and other items with an IMEI

Some items are sold by their **IMEI / serial number**. The ERP must know exactly which one the customer takes.

1. Scan the IMEI itself: the phone goes into the sale with its number. Or add the item as usual, and the **IMEI / serial number** box opens.
2. Scan or type the number of each unit and press **Add number** until all are entered. For a phone with two IMEIs, use IMEI 1.
3. The line shows how many are entered, for example **IMEI 1/2**. Tap it to add or change a number.

You cannot take payment until every unit has its number. If the till says a number *is not in stock*, check that you scanned the right one; if it is right, ask your manager to register it in the ERP. These items cannot be sold by amount or while the till is offline.

---

## 3. Working with lines in the grid

Each row in the grid is one **line** — one product, in one unit, with a quantity, a price preview, an optional discount, and a line total.

### 3.1 Reading a line

| Column | What it shows |
|---|---|
| **#** | The line number (1, 2, 3 …). |
| **CODE** | The product code. |
| **ITEM** | The product name, with an orange age badge (**18+** / **21+**) if it is restricted, and a red tag such as *only 5 left* or *out of stock* if the branch does not hold enough for this line. |
| **UNIT** | The unit the line is sold in (for example **PCS**, **KG**, or a pack such as **CTN** in bold blue). Tap it to change the unit. |
| **QTY** | How many. Shows three decimals for items sold by weight; whole numbers otherwise. |
| **PRICE** | The previewed price for one unit, including VAT. A dash (—) means the price is still loading or none was found. |
| **DISC** | The line discount amount. A middle dot (·) means no discount. A small green shield beside the amount means a manager has approved it. |
| **TOTAL** | The previewed line total (quantity × price, minus any discount). |
| (blank) | The **remove** column — a small **×**. |
| **V** | The **void** column — a tick box. |

> **The red stock tag is a warning, not a block.** It tells you before payment that the branch may not hold enough. Whether the sale is allowed is decided by the ERP when you complete it (your company may or may not allow selling into negative stock). For a pack line the tag counts in pieces — for example *only 30 PCS left* against 2 cartons of 24.

### 3.2 Selecting a line

**What it is.** Picking the line you want to work on. The selected line is highlighted, and the number pad always acts on it.

**How it works.** Tap anywhere on a line to select it. To edit a quantity or discount, tap directly on that line's **QTY** or **DISC** cell — this selects the line *and* points the number pad at that field (the **× Qty** / **− Disc** toggle flips to match, and the cell shows a soft highlight).

### 3.3 Changing the quantity

**What it is.** Setting how many of an item the customer is buying.

**How it works.** You key the new quantity and apply it — this *replaces* the quantity (it does not add to it). You can use the on-screen keys **or** the keyboard.

1. Tap the line's **QTY** cell. The toggle on the right now reads **× Qty**.
2. Key the quantity — on the on-screen keys, or by typing on the keyboard (the number box is ready for typing as soon as you tap the cell). Use **.** for a decimal, for example `1.250` for a weighed item.
3. Press **Set qty** (or **Enter** on the keyboard). The line's **QTY** and **TOTAL** update, and the cursor goes back to the search bar for the next scan.

> **Note.** The largest quantity on one line is 9,999; this stops a barcode scanned into the quantity box from becoming a quantity. A quantity of zero or less is not allowed — the till sets it to 1 instead. To take the item off the sale entirely, remove or void the line (section 3.7).

#### Selling by money amount ("sugar for 500")

**What it is.** The customer says how much money they want to spend, not how much they want to buy. You key the money and the till works out the quantity.

1. Add the item, for example loose sugar, and tap its line.
2. Tap **= Amount** on the toggle.
3. Key the money, for example `500`, and press **Set amount** (or **Enter**). The **QTY** changes to what that money buys, and the **TOTAL** shows what the customer pays.
4. Weigh out the quantity shown and take payment as usual.

The toggle goes back to **× Qty** by itself, so the next number you key is a quantity again. Setting a quantity on the line later turns it back into an ordinary line. Scanning the same item again starts a new line. It also works while the till is offline.

**Good to know:**

- It works only for items sold in fractions, such as kilograms or litres. For others you see *[unit] is sold in whole numbers only.*
- It cannot be used with a discount. Setting an amount removes the line's discount; setting a discount turns the line back to a quantity.
- If your prices are kept without VAT, the total may differ from the amount by one shilling. The till shows the real total before payment; charge that.
- It is on the Supermarket register only, not on the Pharmacy register.
- The ERP server must be updated before the tills. Ask your administrator if you are not sure.

### 3.4 Selling by the pack (changing the unit)

**What it is.** Switching a line between the single piece and a bulk pack — for example from **PCS** to **Carton (×24)**.

**Why it exists.** A customer buying a whole carton should be charged the carton price, and the stock should go down by 24 pieces, without you keying 24.

1. Tap the line's **UNIT** cell (it has a small drop-down arrow).
2. A dialog headed **Sell by** opens, with the product name under it. It lists the base unit (marked *base unit*) and every pack set up for the product, for example **Carton (×24)** — *CTN · 24 per pack*. A tick marks the unit the line is in now.
3. Tap the unit you want. The dialog closes, the **UNIT** cell changes, and the price is looked up again for that unit (a dash shows for a moment).

> **The quantity is not converted.** If the line said **2** and you switch it to Carton, it now means **2 cartons**. Check the **QTY** after changing the unit.

If the product has no pack set up, you see *[product] is only sold in [unit].* and nothing changes. If the same product is already in the basket in the unit you picked, the two lines are joined into one.

### 3.5 Applying a line discount

**What it is.** Taking a money amount off a single line — for example knocking TZS 500 off a slightly damaged pack.

**How it works.** The discount is a **money amount for the whole line**, not a percentage. You key the amount and press **Set disc**; the line total drops by that amount.

1. Tap the line's **DISC** cell (or tap the line and flip the toggle to **− Disc**).
2. Key the discount amount on the on-screen keys or the keyboard.
3. Press **Set disc** (or **Enter**). The **DISC** column shows the amount in blue and the **TOTAL** drops.

To remove a discount, set it back to `0` and press **Set disc** again.

> **Warning.** A discount can never make a line total go below zero on screen. The ERP has the final say on whether a discount is allowed.

#### When a discount needs a manager

Your company can set a limit on how much discount a cashier may give alone. (By default there is no limit; your administrator switches it on in the ERP.) The till does not know the limit — the ERP checks it when you complete the sale. If a discount is over the limit, the payment screen refuses the sale, says nothing was charged, and offers **Get manager approval for the discount** (see the *Taking Payment* chapter, Chapter 5).

If you already know a discount will need approval and the manager is standing next to you, you can get it before you go to payment:

1. Select the discounted line. An **Approve discount…** button appears under the **× Qty** / **− Disc** toggle.
2. Tap **Approve discount…**. A **Manager approval — discount** box opens, naming the product and the discount.
3. The manager types their **Manager username** and **Manager password** and presses **Approve**. You stay signed in throughout.
4. The button is replaced by a green note *Discount approved by [name]*, and a small green shield appears in the line's **DISC** cell.

> **Changing the discount cancels the approval.** If you edit the discount after it was approved, the approval is dropped and must be given again for the new amount. The manager must be a different person from the cashier and must hold the discount-override right (see the *For Supervisors and Store Managers* chapter, Chapter 8).

### 3.5a Offers, quantity prices and the bill discount

*Offers are off until the office switches them on and sets them up. If your shop does not use them, skip this part.*

**Offers.** You do nothing: scan as usual, and the till takes the offer off by itself. An offer can be a lower price, money or a percentage off, a lower price for a larger quantity, or free goods when enough are bought. The line shows the offer's name and what it saves.

- One item gets **one** offer, the best one for the customer.
- An item sold at the customer's **own** price gets no offer.
- A free item must be in the basket. Scan it like any other item; the offer then takes its price off.
- Offers can be only for some days, hours or branches. If an offer starts or ends while the basket is open, the total changes and the till asks you to take the payment again.

**Quantity prices.** When the office has set a lower price for a larger quantity, the price on the line changes by itself as soon as the quantity is large enough.

**Bill discount.** This takes money off the whole bill. You give it on the **Payment** screen, with a reason (see Chapter 5). A line discount and a bill discount come off **after** the offers.

### 3.5b Batches and expiry dates

For items kept in batches, the ERP takes the batch with the **earliest expiry date first**. Take the goods from the shelf in the same order.

If your company lets the cashier choose the batch, a small bar under the line shows it, for example *Batch A12 · Expires 31 Mar 2027*, with a mark when it **Expires soon**, is **Expired**, or has **Not enough**.

1. If the pack in your hand is from another batch, tap the bar.
2. In the **Batch** window, tap the batch printed on the pack. **Automatic** (*Earliest expiry first*) lets the ERP choose again.

A batch can be sold up to and including its expiry date. After that, your company decides:

- **A manager may approve it.** The payment screen refuses the sale and shows **Get manager approval to sell expired stock**.
- **It cannot be sold at all.** Take the item out of the sale, put the pack aside and tell your supervisor.

The batch number and expiry date print on the receipt. A line sold by **= Amount** cannot have its batch chosen.

### 3.6 Clearing the number box

If you mistype a number before pressing **Set qty** / **Set amount** / **Set disc**, press **Clear** to empty the number box, or use the backspace key (bottom-right of the digits, or the Backspace key on the keyboard) to delete one digit at a time.

### 3.7 Void versus remove — two different columns

These two action columns look similar but do different things.

| Column | Icon | What it does | Use it when |
|---|---|---|---|
| **Remove** (blank header) | **×** | Deletes the line completely — it disappears from the grid. | You added the wrong item, or you want it gone entirely. |
| **Void** (**V** header) | tick box | Marks the line **voided** — it stays visible, struck through and greyed out, but is left out of the total and out of the sale sent to the ERP. | The customer changed their mind but you want the line kept on screen, or you may bring it back. |

1. To **remove** a line, tap the **×** in the last-but-one column. It vanishes.
2. To **void** a line, tap the tick box in the **V** column. The line greys out with a line through it and stops counting toward the total. Tap the box again to bring it back.

> **Tip.** A voided line is *not* charged. Voiding a selected line also un-selects it, so the number pad cannot change a line that is not part of the sale.

---

## 4. Age-restricted items

**What it is.** Some products — alcohol, tobacco and similar — carry a legal minimum age. On the till these show an orange badge (**18+** or **21+**) next to the product name, both in the search list and on the basket line. Whether a product is age-restricted is set on the product in the ERP; many shops have none.

**Why it exists.** It is your responsibility, and the law's requirement, to confirm the customer is old enough before selling these items.

**When it happens.** The badge only tells you an item is restricted. The **check itself appears later**, on the **Payment** screen, when you press **Complete sale** (not when you press **PAY**). If the basket contains at least one restricted item, a box headed **Age-restricted items** appears before the sale can finish.

**How it works.** The box says, for example, *This basket contains 18+ items. Confirm you have verified the customer meets the minimum age.* Check the customer's ID, then press **Age verified** to continue, or **Cancel** to stop the sale (you see *Sale stopped: age not verified.*).

> **Where the check is fully explained.** The step-by-step is in the *Taking Payment* chapter (Chapter 5). Only press **Age verified** when you have actually seen acceptable proof of age — the confirmation is recorded with the sale.

---

## 5. Choosing the customer

**What it is.** The **Customer** chip, under the total card on the right, names who the sale is for. Every sale must have a customer. When your company has a walk-in (cash) customer set up in the ERP, the till starts every sale with it, and the chip shows its name (for example *Walk-in Customer*) — exactly right for most supermarket sales.

**Why it exists.** Some customers are registered (account holders, regulars, businesses). Attaching a registered customer ties the sale to their record. For a casual shopper, the walk-in customer is all you need.

**When you change it.** Only when the customer is a registered account you want this sale linked to. If in doubt, leave it on the walk-in customer.

**How it works.**

1. Tap the **Customer** chip on the right.
2. The **Customer** picker opens with a search box reading *Search name / code / phone…*.
3. Type part of the customer's **name**, **code**, or **phone number**. The list updates as you type.
4. Tap the customer you want. The picker closes and the chip shows their name. A tick marks the currently selected customer in the list. If the basket already has items, the till first re-reads their prices **for this customer** — an account customer may have their own price list or contract prices — so the total you read out is the one they will be charged.

To go back to an anonymous sale, open the picker again and choose the walk-in entry (shown with a "walking person" icon and *· Walk-in* after its code).

> **If the chip says "Select customer".** No walk-in customer could be found for your company (or your account cannot read the customer list). When you press **PAY** the till shows *Select a customer before completing the sale.* and opens the picker for you. Choose a customer to carry on. Ask your administrator to set up a walk-in customer so this does not happen on every sale.

> **What the customer owes.** For a customer with an account, the till shows **Owes**, **Overdue**, **Limit** and **Available**. **ON HOLD** means the office has stopped more credit: the customer must pay in full. To see the account or take a debt payment, use **Customer account** in the **☰** menu (Chapter 5).

> **Tip.** You can set the customer before or after adding items — the items stay, and their prices are updated for the customer you choose.

> **Every new sale starts on the walk-in customer.** After a sale is paid, the next basket goes back to the walk-in customer automatically, so a named customer is never carried onto the next shopper's sale.

---

## 6. Reading the running total

**What it is.** The dark **total card** at the top of the right-hand panel shows the live state of the basket: **TOTAL (TZS)** with the big figure under it, then a line such as *3 lines · 7 items*.

**Why it exists.** It is the at-a-glance figure you read out to the customer and watch climb as you scan.

**How it works.** The total updates instantly every time you add, void, remove, re-quantity, discount or change the unit of a line. Voided lines do not count. The prices already include VAT — whether your price list is entered with VAT included or without, the till shows the VAT-inclusive price, the same way the receipt will. Line discounts are taken off exactly the way the ERP takes them off, so a discounted basket shows the same total as the printed receipt — important when a customer pays the exact amount by mobile money. Underneath you always see the small reminder **preview — ERP is authoritative**.

> **Remember.** This total is a preview. The amount the customer actually pays is the one the ERP returns when you complete the sale, and that finalised figure prints on the receipt.

---

## 6a. Putting a sale on hold — Hold and Recall

**What it is.** **Hold** (under the number pad, beside **Recall**) puts the whole basket aside so you can serve the next customer — for example when a shopper goes back for an item or to fetch money. **Recall** brings it back.

**How it works.**

1. With items in the basket, press **Hold**. You see *Sale on hold. Use Recall when the customer is back.* and the basket empties for the next customer. The **Recall** key shows how many sales are waiting, for example **Recall (2)**.
2. When the customer returns, finish or hold the sale you are on, then press **Recall**. The **Sales on hold** list shows each basket's first item, the customer, the time it was held and its total. Tap the one you want.
3. The items and customer come back into the basket and the prices are read again from the ERP (they may have changed while the basket waited). Take payment as usual.

> Held sales are kept **on this till only**, for **this shift**, and for at most a day. They are not sales yet: nothing is charged, no stock moves and nothing reaches the ERP until you recall the basket and take payment. A line discount comes back with the basket, but a manager's approval for it does not — ask again if the till needs one.

---

## 7. Finishing the sale — Pay

When everything is in the basket, you take payment.

1. Press the dark blue **PAY** button at the bottom-right (it shows the preview total). It is disabled while the basket is empty or every line is voided.
2. If no customer is set, the till asks you to pick one first (section 5).
3. The **Payment** screen opens. This is where you choose how the customer pays — **Cash**, **Mobile** (mobile money), **Cheque**, **Card**, on account, or a split across several — and press **Complete sale**.
4. If the basket has any age-restricted items, the **Age-restricted items** check (section 4) appears here before the sale can complete.
5. When the sale completes, the basket clears and the **Sale complete** receipt opens so you can print it.

Taking payment, change, split tenders, and what to do when the outcome of a sale is unclear are covered in the *Taking Payment* chapter (Chapter 5). The receipt, reprints and refunds are in the *Receipts and Refunds* chapter (Chapter 6).

> **Note.** Pressing **PAY** does not charge anything — it only opens the payment screen. The sale is made only when you complete it there. If you close the payment screen without completing, the basket is still on screen, unchanged.

---

## 8. Quick troubleshooting

| What you see | What to do |
|---|---|
| The basket shows **Scan or search to add items** and nothing happens when you scan. | The search bar may not have focus. Click once inside it, then scan again. |
| A scan or search shows **No match for "…"**. | The code is not in this company's product list, or the barcode did not read cleanly. Try searching by name, or type the exact product code and press Enter. |
| A scan or search shows **Can't reach the ERP — check the connection.** | The till could not reach the ERP for a moment — this does **not** mean the product is missing. Check the network, then scan again. |
| The prices changed after you picked the customer. | Correct — the basket is priced for the chosen customer, who may have their own prices. |
| *… is sold in whole …, so its price label cannot be used. Enter the quantity.* | The scale label carries a price, but the item is sold in pieces. Search for the product and key the quantity. |
| *The label for … has no price on it. …* | The price on the scale label reads zero. Weigh the item again and scan the new label. |
| A search row says *no price*, or a line's **PRICE** stays a dash (—). | The product has no selling price in the ERP for this unit. Do not sell it until your supervisor or administrator sets a price — the ERP may refuse the sale. |
| *Enter an amount greater than zero.* / *… has no price yet, so it cannot be sold by amount.* / *…: that amount is too small to sell.* | You are on **= Amount**. Key a larger amount, or tap **× Qty** and key the quantity. An item with no price needs a price in the ERP first. |
| You typed a number and nothing changed on the line. | Press **Set qty** / **Set amount** / **Set disc** (or Enter) to apply it. If you see *Select a line first.*, tap the line, then try again. |
| A line is greyed out with a line through it. | It is **voided** — it will not be charged. Tap its **V** tick box to bring it back, or its **×** to remove it for good. |
| The same product scanned twice but only one row appears. | That is correct for ordinary items — the quantity went up by one on the existing row. Check the **QTY** column. |
| A carton was rung as one piece (or the other way round). | Tap the line's **UNIT** cell and pick the right unit in **Sell by**. Then check the quantity — it is not converted. |
| *… is only sold in …* when you tap the unit. | The product has no pack set up. Ask your administrator to add the pack unit to the product in the ERP. |
| A red *only N left* or *out of stock* tag on a line. | The branch may not hold enough. Check the shelf; the ERP decides at payment whether the sale can go through. |
| **PAY** is greyed out. | The basket is empty (or every line is voided). Add at least one item. |
| *Select a customer before completing the sale.* | Choose a customer in the picker that opens (the walk-in entry is fine for a cash sale). |
| Adding an item shows *"…: no usable unit configured."* | The product has no sellable unit set up. Ask your supervisor or administrator to fix the product's unit of measure; it cannot be sold until then. |
| *… is sold out.* or *Only … left of ….* | The kitchen has marked it finished. Offer something else, or lower the quantity. |
| *Batch … has expired … A manager must approve the sale.* | Check the date on the pack. Choose a good batch, or have a manager press **Get manager approval to sell expired stock**. |
| *Batch … has expired … It cannot be sold.* | Take the item out of the sale and tell your supervisor. |
| *Batch … has only … in stock here.* | Tap the batch bar and choose **Automatic**, or lower the quantity. |
| An offer did not come off. | It may be for another day, hour, branch or quantity, or the customer has their own price. Ask your supervisor; do not give a discount instead without asking. |
| The age-check box blocked the sale. | Verify the customer's age from photo ID. Press **Age verified** to continue, or **Cancel** and remove the restricted item. |
| The payment screen refused the sale because of a discount. | Press **Get manager approval for the discount** and have a manager approve it, or reduce the discount. |

> **If a sale is refused with a message about a sales agent.** Every sale is credited to you, the person signed in; if you have no sales-agent record yet, one is created for you on your first sale. A refusal means your sales agent was archived (ask your administrator to reactivate it) or you are signed in with an account that cannot sell, such as the top-level super-admin. Use your own cashier login.
