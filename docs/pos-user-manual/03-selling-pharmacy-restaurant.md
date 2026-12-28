# Selling — Pharmacy and Restaurant

This chapter covers OrbixPOS's two other tills: the **Pharmacy** register (a dispensing counter, with prescriptions and medicine checks) and the **Restaurant** register (table service and takeaway, with orders kept on the ERP, kitchen and bar slips, and a bill before payment). It also covers how to **switch between modes** — and the guard that stops you switching in the middle of a sale.

If you work a supermarket checkout, see the previous chapter, *Selling — Supermarket* (Chapter 3). The way you take payment, print the receipt, and open and close your shift is **the same in all three modes** — only the part of the screen where you build the basket changes.

> **Read this first.** The Pharmacy and Restaurant registers ring real sales: payment, receipts, stock and the cash drawer work exactly as in the supermarket. The Pharmacy register has fewer tools than the supermarket till (no number pad, line discounts, void tick box or hold). The Restaurant register works differently: orders stay open on the ERP while the table eats, slips go to the kitchen and bar, and the bill is printed before payment. The limits are listed at the end of each section so you are never surprised. If your shop is a supermarket, use the **Supermarket** register.

> **Before you read on.** A "register" (also called a "till mode") is the central selling screen. OrbixPOS has three of them. You pick one when you open your shift. Nothing in this chapter changes prices, tax or totals: the on-screen total is always a **preview**, and the ERP server works out the real figures for the receipt.

---

## 1. Switching modes

**What it is.** The mode switcher is the pill-shaped control in the centre of the top bar. It shows all three registers side by side — **🛒 Supermarket**, **💊 Pharmacy** and **🍽 Restaurant** — with the one you are using highlighted in a dark pill.

**Why it exists.** One device can serve more than one counter. Rather than installing three apps, you switch the register in place. The shift, the till, the open cash session and your sign-in all stay exactly as they are — only the selling screen changes.

**When it happens.** You normally pick your mode once, on the **Open shift** screen, by tapping one of the three **Business mode** cards before you press **Open session** (see the *Starting and Ending a Shift* chapter, Chapter 2). You only use the top-bar switcher if you genuinely need to change counter mid-shift.

**How it works.** Tap the mode you want in the switcher pill. The selling area below the top bar redraws into that register immediately. There is no reload and no re-login.

### 1.1 The mid-sale guard

> **You cannot switch modes while a sale is in progress.** If the current basket has any items on it and you tap a different mode, OrbixPOS shows **"Finish or clear the current sale before switching mode."** and the mode does not change.

| What you see | What to do |
|---|---|
| **"Finish or clear the current sale before switching mode."** | The basket has items on it. Either take payment for the current sale (**PAY**), or remove every line first, then tap the mode again. |
| You tap your current mode and nothing happens | That is normal — you are already in that mode. |

To clear an unwanted sale, remove each line with the **✕** on every line. Once the basket is empty, the switcher lets you change mode.

---

## 2. The Pharmacy register

The Pharmacy register is for a dispensing counter. A **Customer** tile and, where your shop uses prescriptions, a **Prescription** button run across the top. A **search box** sits below them, and a **dispensing line table** fills the main area. A summary panel with the **PAY** button is fixed down the right-hand side.

> **The pharmacy rules are off until the office switches them on.** Your office can leave prescription checks **off**, ask you to **record** the prescription, or **require** it. It also decides which medicines need a prescription and which are controlled. Where the rules are off, sell as in section 2.2 and skip 2.4 to 2.6. The till helps you follow the rules; it does not replace the pharmacist's own checks.

### 2.1 The customer

Leave the tile on **Walk-in** for a casual customer. For a registered customer:

1. Tap the **Customer** tile.
2. Type a name, code or phone number in the **Search name / code / phone…** box and tap the customer in the list.
3. The tile shows the chosen name. If medicines are already on the sale, their prices are read again **for this customer**, who may have their own prices.

After each sale the tile goes back to **Walk-in** by itself, so the next customer never inherits the last one's name or prices.

> **If you are asked to select a customer at PAY.** The till could not find your company's walk-in customer. Pressing **PAY** shows *Select a customer before completing the sale.* and opens the picker. Choose the walk-in entry or the customer to carry on.

### 2.2 Adding medicines to the sale

**What it is.** The **Scan or search a drug…** box (key **F2**) is how every line gets onto the table.

1. Make sure the cursor is in the **Scan or search a drug…** box (click it if not).
2. **Scan** the pack's barcode, **or** type the product code or part of the name and press **Enter**.
3. The medicine appears as a new line with quantity **1**. The box clears itself, ready for the next item.

OrbixPOS finds your item like this:

| What you scan or type | What happens |
|---|---|
| A barcode | The product is added. A box or carton barcode set up for the product rings that pack. A scale label with a weight sets the quantity. |
| A scale label with a **price** in it | The line totals exactly the price on the label. The quantity follows from today's price. |
| An exact product code | That product is added. |
| Part of a name or code | The **first** match is added. (If you typed a generic name, a list opens; see below.) If that item comes in several sizes or strengths, a window asks which one. |
| Something with no match | *No match for "…"*. Nothing is added. |
| Anything, while the network is down | **Can't reach the ERP — check the connection.** Nothing is added. The product may exist — check the network and try again. |

> **Check what was added when you search by name.** The till adds the first match. Typing `para` may add a different paracetamol from the one you meant. Look at the new line; if it is wrong, remove it (**✕**) and scan the pack or type more of the name.

**Searching by the medicine's generic name.** When you type the name of the medicine itself instead of a brand, the till shows a list, **Medicines for "…"**, with every brand, its price and its stock. Check the name, the strength and the stock, then tap the right one.

### 2.3 The dispensing line table

Each row is one medicine on the sale. From left to right a row shows: the **name** (with the product code and the unit underneath), a **quantity stepper**, the **line amount**, and a **✕** to remove the line. Until you add anything, the table shows a medicine icon and **Scan or search to dispense**.

Small warnings on a line:

- An **amber triangle** next to the name means the item is age-restricted. You will be asked to confirm the customer's age when you press **Complete sale** (see the *Taking Payment* chapter, Chapter 5).
- A red tag such as *only 5 left* or *out of stock* means the branch may not hold enough. The ERP decides at payment whether the sale can go through.

#### Change a quantity

1. Tap **–** to lower the quantity by one (it never goes below 1; to take the item off, use **✕**).
2. Tap **+** to raise it by one.

For a larger quantity, tap the quantity itself (it is underlined), type the number and confirm.

#### Offer an equal medicine

Under some medicines you see **Equal medicines**. Tap it to list other brands with the **same medicine, strength and form**, with their price and stock. It is useful when the brand is out of stock or too expensive. Tap one to change the line. If a prescription is used and it does not allow another brand, choose the prescription again after the change. Always tell the customer that the brand is different.

#### Batch and expiry

The earliest expiry goes first. Where your company allows it, tap the batch bar under the line to choose the batch in your hand. Expired stock needs a manager or is refused. Batches work exactly as in the supermarket (Chapter 3, section 3.5b), and the batch prints on the receipt.

#### Sell by the box or strip

Tap the code-and-unit line under the medicine's name (it has a small drop-down arrow). The **Sell by** dialog opens and lists the base unit and any pack set up for the product, for example **Box (×20)**. Tap the one you want. The quantity is **not** converted — "2" switched to Box means 2 boxes. If the product has no pack, you see *[product] is only sold in [unit].*

#### Remove a line

Tap the **✕** at the right-hand end of the line. To abandon the whole sale, remove each line in turn.

### 2.4 Using a prescription

A line can carry a mark: **Needs prescription** or **Controlled**. For these medicines, choose the prescription first.

**A prescription that is already recorded:**

1. Press **Prescription**. The **Find a prescription** window opens.
2. Type the prescription number or the patient's name and tap the right one. Check the patient, the date and **Valid until**.
3. For each medicine you see how much is **Allowed**, **Given** and **Left**, and how much you can give now. Tap **Give** to put it in the basket.
4. Tap **Use this prescription**. The button now shows the prescription's number.

**A new paper prescription:** in the same window, press **Record a new prescription**.

1. Use **Find the patient**, or **New patient** for a first visit (name, and a phone number if you have it).
2. Fill in the **Prescriber**, the **Date written** and, if the paper has them, the number on the paper, the hospital, **Valid until** and the **Repeats**.
3. Under **Medicines**, press **Add a medicine** for each one, with the quantity. Tick **Another brand is allowed** only if the paper allows it.
4. Press **Save**.

You may give part now and the rest another day: the prescription remembers what is left. If it is a repeat, *Next supply from …* shows the first day you can give it again.

> **If saving gets no answer**, search for the patient or prescription before you save again, so that it is not recorded twice.

### 2.5 No prescription, and controlled medicines

If something is missing when you press **PAY**, the **Medicines in this sale** window opens and lists each medicine and what it needs. **Continue** works only when everything is complete.

- **Choose the prescription**: press **Prescription**. If your login may not open prescriptions, ask a pharmacist.
- **Without a prescription**: tick it and type the reason. A pharmacist then types their own username and password in **Pharmacist approval**. They are not asked if they are the one selling.
- **Controlled medicine**: where the rule is on, it is **never** sold without a prescription. Your company may also ask for a **Second person**: a different member of staff who checks the medicine and the quantity with you and types their own username and password. You can also record who collected it, in **Collected by (optional)** and **Their ID number (optional)**.

The names, the reason and the prescription are kept with the sale.

| What you see | What to do |
|---|---|
| *Choose the prescription, or give a reason that a pharmacist accepts.* | Do one of the two, then press **Continue**. |
| *Choose the prescription. A controlled medicine is never sold without one.* | Find or record the prescription, or take the medicine out of the sale. |
| *Give a smaller quantity, or choose another prescription.* | The prescription does not allow this much. |
| *The next supply is not due yet…* | It is too early for this repeat. Tell the customer the date. |
| *Check the prescription or choose another one.* | It is cancelled, out of date, or for something else. |

### 2.6 When there is no internet

On a till that may sell offline, medicines without a mark sell as usual. For a medicine that needs a prescription, a **Prescription details** window asks for what is on the paper; the patient and the prescriber are needed. It is kept locked on this till until it is sent. Where your company only records prescriptions, **Sell without the details** is also there. **Controlled medicines cannot be sold offline.**

### 2.7 The running total and PAY

The panel on the right lists **Items** and **Lines**, then **Total (TZS)**, the reminder **preview — ERP is authoritative**, and the **PAY** button showing the preview amount.

1. Check the lines and the **Total** with the customer.
2. Tap **PAY** (or press **F12**). It is disabled while the table is empty.
3. The payment screen opens. Choose how the customer is paying and complete the sale — see the *Taking Payment* chapter (Chapter 5).

When the sale is complete, the table clears and the cursor returns to the search box for the next customer.

### 2.8 What the Pharmacy register does not do

- No line discounts, no void tick box and no number pad.
- No selling by money amount (**= Amount**) — use the Supermarket register.
- No **Hold** / **Recall** — putting a sale on hold is on the Supermarket register only.
- No dosage labels.

---

## 3. The Restaurant register

The Restaurant register is for table service and takeaway. Orders are kept **on the ERP server**, not on the till, so every till, every waiter's tablet and the kitchen see the same orders. One table can stay open for the whole meal while other tables are served. If a till restarts, nothing is lost.

The flow is the standard one:

1. **Open an order** at a table (or as a takeaway).
2. **Add items** and tap **Send**: a slip prints at each station that makes something on the order — the kitchen for food, the bar or barista for drinks.
3. When the guests ask for the bill, tap **Bill**: the bill prints on **this till's receipt printer only**.
4. Tap **PAY** and take payment as usual. The order is closed and the table is free again.

> **Set up once, in the ERP.** A manager sets up the tables, the kitchen and bar stations and their printers, and which item categories go to which station in the ERP under **Point of Sale → Restaurant Setup**. The till reads all of that; nothing is typed on the till except which printer each station uses on *this* device (3.10).

> **The department decides where an item prints.** Slips go by the item's **Department**, not by its name: a department the manager has not linked to a station prints at the default station. When you add a product on the till (**Add a product**, for staff allowed to manage products), the **Department** buttons show where each one prints — for example *Juices · Barista*. A **new** department must be given a station under **Prints at** before the product can be added. Changes are made in the ERP, not on the till: in **Point of Sale → Restaurant Setup**, **What prints where** moves a whole department to another station, and **Items and their departments** moves items to another department (one at a time, or several at once). A product's page under **Products** has the same **Department** and **Prints at**. An item's department is the same in every branch; where a department prints is set per branch.

### 3.1 The floor

When you open the Restaurant register you see the **Floor**: one tile per table with its name and seats, and its state.

- **Free** — no open order.
- **Occupied** — an order is open. A small number on the tile means more than one order is open at that table (for example two groups at a long table).
- **Bill printed** — the bill has been printed and the table is waiting to pay.
- **Reserved** — a booking is due at this table soon (3.13).

An occupied table also shows **who is serving it** (the waiter who opened the order), so the cashier knows whose bill it is at a glance.

On the right (above the tables on a tablet) is the **Open orders** list: every order not yet paid, tables and takeaways, each with its waiter, the number of items, and the bill amount once printed. Orders whose bill is printed come first. When more than one waiter has orders open, choose a name in **All waiters** to see only that waiter's orders. Tap an order to open it.

Along the top are **Settings** (3.10), **Refresh** (reloads the floor — useful when another till has opened or paid an order) and **New takeaway**. Below them, **Tables** and **Orders** change the view: tables, or every order as a card, split into **Pending** and **Completed today**. Beside these are **New delivery**, **Deliveries**, **Bookings** and **Sold out today**, for those your restaurant uses. On a narrow screen they are behind the **⋮** button.

If the floor says **No tables are set up for this branch**, a manager has not added tables yet; takeaway still works. If it says **Restaurant orders are not enabled for your login**, ask a manager to give you the restaurant permission.

### 3.2 Open an order

- **At a table:** tap a **Free** table. If you like, type the **Customer name** first — a person (*Mr Juma*) or a company sitting at the table (*Acme Ltd*). Then tap **How many?** guests (or **Skip**) and the order opens. Tapping an **Occupied** table opens its order; if it has more than one, choose which, or choose **New order at this table**.
- **Takeaway:** tap **New takeaway**. To come back to it, tap it in **Open orders**.

The order screen shows the **menu** on the left and the **order** on the right (on a narrow tablet they are two tabs, **Menu** and the order). The order header shows the table (or *Takeaway*), the customer name when one was given, the order number (for example `ORD-0012`), the number of guests and the waiter. **Floor** (top-left) goes back to the floor — the order stays open.

**Customer name.** Tap the person button beside **More** (top-right of the order) to add the name, change it, or **Remove** it. It works for takeaways too. The name shows on the order's card on the floor, and the bill prints it as **Customer** under the table. The keyboard button in the name box shows on-screen keys on a till with no keyboard. Split the bill and the new check keeps the same name; change it there if it is someone else's.

### 3.3 Add items

The menu tiles show each item's name and **price** (VAT included). Type in **Search the menu…** to find an item by name or code.

- **Tap** a tile to add one. Tap again to add another.
- A tile marked **Several options** asks which size or kind.
- **Long-press** a tile to add it with **choices** (for example *Milk: oat*, *No sugar*), a **course**, **Hold until fired**, or a **note for the kitchen**. Items that must have a choice (a manager sets these up as *modifiers*) open the choices on a normal tap.
- A choice with a price is added as its own line under the item (shown as **+ Extra cheese**), so the bill shows what it cost.

New items appear under **NEW — NOT SENT YET**. Until they are sent you can change them freely: **–** / **+** for the quantity, **✕** to remove, tap **Course N** to move the item to the next course, tap **Hold** to keep it back.

The total at the bottom says **Estimated** until the bill is printed; the ERP works out the exact figure.

### 3.4 Send to the kitchen and bar

Tap **Send (N)**. Each station that makes something on the order gets its own slip, with the table, the order number, who is serving, the items with their choices and notes, and the course. The items move under **SENT**, and a message confirms where they went (for example *Sent to Kitchen and Bar.*).

Only the new items are sent: adding a coffee later and tapping **Send** again prints a slip with just the coffee.

**If a slip does not print**, the till lists which station failed and why, with **Print again** for each. The order **is** sent — only the paper is missing. Reprint, or tell the station by voice. **More → Reprint last kitchen/bar slips** prints them again at any time.

If a station has no printer at all, nothing prints at the till: the station gets the order on the **Kitchen Display** in the ERP, or from a PC at the station that prints for every till (3.10).

### 3.5 Courses: hold and fire

To send starters now and mains later, give the mains **Course 2** (tap the course tag, or choose it on a long-press) and tap **Hold**. **Send** then sends only the starters. When the table is ready for the mains, tap **Fire (N)** (and choose the course if more than one is held): the held items are sent with a *COURSE 2* heading on the slip.

### 3.6 Change or void a sent item

A sent item cannot be edited — the kitchen already has it. Tap **Void** on the line, choose how many and a reason (**Wrong item**, **Customer changed mind**, **Food ready**…). If your login may not void, a manager approves it on the till with their own sign-in. The till then asks **Was the food cooked?** Answer honestly: **Yes, already made** counts it as wasted; **No, not made** does not. A **VOID** slip prints at the station so they stop making it, and the item comes off the bill.

### 3.7 Bill and pay

- **Bill** prints the bill on this till's receipt printer (the receipt printer from *Setup*). If any items have not been sent yet, the till asks whether to send them first. The table turns **Bill printed** and the total reads **Bill**. If the printer fails, the bill is shown on screen so you can still tell the customer the total; **Reprint bill** prints it again.
- **PAY** opens the normal payment screen (Chapter 5) with the bill total; its title names the table, the order and the waiter. **Split bill** takes the bill in several payment types at once (for example part cash, part card, the rest mobile), and **÷2**, **÷3**, **÷4** beside it divide the amount into equal payments, each taken by any tender. When payment completes, the receipt prints, the order closes and you return to the floor. The receipt shows **WAITER** and **TABLE / ORDER** under the cashier.

If an item is added after the bill was printed, the order goes back to open and the bill must be printed again. If prices changed in the ERP since the bill, the payment is refused with a message — print the bill again.

### 3.8 Split, merge, move and cancel

All four are under **More** (⋮) in the order header.

- **Split the bill…** — choose items (and how many of each) to move to a **new check** at the same table; each check is billed and paid on its own. To split one amount equally instead, use **÷2 ÷3 ÷4** at payment.
- **Merge another order into this…** — tables pushed together, or a takeaway that sat down: the other order's items move into this one.
- **Move to another table** — the whole order moves; the old table is free.
- **Cancel order** — closes the order without a sale. If anything was already sent, it needs a reason and the void permission (or a manager's approval), the till asks whether the food was cooked, and VOID slips print at the stations.

### 3.9 Waiters

There are two ways to work with waiters; both can run in the same restaurant.

- **Waiters on their own tablet or phone.** A login with the **Waiter** role opens straight onto the floor. A waiter opens orders, sends them and prints bills, but **PAY** is replaced by **Payment is taken at the cashier**: the cashier opens the same order on the till and takes payment. **Sign out** on the floor ends the waiter's session.
- **Waiters signing in on the till itself.** The sign-in screen shows the branch's waiters as **tiles**. A waiter taps their name — the username fills in — and types their password on the **on-screen keyboard**, which appears once a name (or a field) is tapped. With many waiters there is a **Search waiters** box and an **A–Z** strip: tap a letter to see only the names starting with it. On a shared till (below), a waiter signed in this way is signed out after 3 minutes without use, so the next waiter finds the tiles. The tiles come from the ERP each time someone signs in on the till, so a new waiter appears after the next sign-in.
- **Waiters sharing the cashier's till.** A manager chooses **Who is serving?** in **Settings** (3.10):
  - **Don't ask** — orders go to whoever is signed in on the till.
  - **Ask before a new order** — before opening a table or takeaway, the waiter taps their name and types their password. The top of the floor shows **Serving: Name**; the till forgets the waiter after 3 minutes without use, or when you tap **✕** on the chip.
  - **Ask every time a table is opened** — the waiter taps their name and types their password **every time** they open a table, a takeaway or an order from the list. Nothing is remembered. The cashier signed in on the till is a tile too (*Name (cashier)*) and confirms with their own password, so the till always knows who is standing at it.

  **Who is serving?** shows the same tiles, search and keyboard as the sign-in screen. The waiter's name is on the order, the slips and the bill.

A login with only the **Kitchen** role opens the **Kitchen printer** screen (3.10) instead of the floor.

### Whose table is it?

A table belongs to the **waiter serving it** — the one who opened it, or the one it was last moved to. Their name is on the table tile, the order, the bill and the receipt, and the waiter reports credit the bill to them.

- **Another waiter's table opens read-only.** A waiter who opens a colleague's table sees the order with the note **Served by Name — ask a manager to move the table to you**. They cannot add, send, void, bill, split, merge, move or cancel it.
- **Cashiers and managers can work any table** — to take payment, print the bill or fix a mistake.
- **Moving a table to another waiter** (a shift change, a break): open the order, then **More → Transfer to another waiter…** and tap the waiter taking it over. A cashier or manager does this alone; when a waiter does it, a manager approves on the till with their own sign-in. From then on the new waiter serves the table and is credited with its bill when it is paid.
- **Team service.** Some restaurants let any waiter serve any table. A manager can switch on **Team service** in **Settings** for that till; the tables then open normally for every waiter, and the bill is still credited to the waiter holding the table.

### 3.10 Settings — printers on this device

**Settings** on the floor opens **Restaurant settings — this device**. For each station (Kitchen, Bar…) it shows where its slips print from this till, with a **Test** button:

- **Printer:** leave it on the station's network printer from the ERP, or choose **This device — *printer name*** for a printer plugged into this computer by USB.
- **Paper:** 58 mm or 80 mm.
- **Print ALL *station* slips here, from every till** — tick this on the **PC the station printer is plugged into** (for example a kitchen PC with a USB printer). Keep OrbixPOS open on that PC: it fetches new slips from the ERP every few seconds and prints them, whichever till or tablet sent the order. The floor then shows **Printing for: all tills**.

A manager also sets **Who is serving?** and **Team service** here (3.9), and **Restaurant only — this till**: switched on, this till shows only the Restaurant register — Supermarket and Pharmacy are hidden for everyone who signs in on it, and a new shift opens in Restaurant mode.

These settings are kept on this device only.

### 3.11 Service charge

*Only where the office has set a service charge.*

The till adds it to the bill by itself, as a percentage of the food and drinks after any discount. The office chooses whether it is for tables, takeaways or both; deliveries never have it. The order shows *Includes service charge …%* and the bill prints it on its own line.

If a table should not pay it, open **More → Remove service charge** and say why. A manager approves. If the bill was already printed, print it again. **More → Put service charge back** adds it again.

### 3.12 Tips

*Only where the restaurant uses tips.* A tip belongs to the **waiter**. It is not part of the bill and it is not a sale.

- **With the payment:** on the **Payment** screen press **Add** beside **Tip**, type the tip under cash, mobile or card, and **Save**. A mobile tip asks for its number; press **Not available** if there is none. The screen shows the change to give after the tip.
- **After the payment:** in **Orders**, under **Completed today**, press **Tip** on the paid order. This works while your shift is open. A tip typed wrongly can be taken off in the same window, with a reason and a manager.
- If the tip looks too large, the till asks whether it is right. Read the figure again.

**Paying the waiter.** Open **☰ → Pay waiter's tips**, choose the **Waiter**, check the amount and press **Pay out**. A manager approves. Take the cash from the drawer; a slip prints for the waiter to sign. You cannot pay more than is waiting for that waiter.

### 3.13 Bookings and deposits

Press **Bookings** on the floor. The list shows one day; the arrows go to the day before or after.

1. Press **New booking**. Type the guest's name, the phone, the number of people, the date, the time and how long they will stay. Choose the table, or leave it empty and choose when they arrive. **Save**.
2. To take money in advance, open **⋮** on the booking and press **Take a deposit**. You need an open shift. A slip prints for the guest.
3. When the guests come, press **They have arrived**. The order opens at their table.
4. At payment, leave **Use the booking deposit** on. The till takes the deposit off the bill, and **To pay now** shows the rest.

About an hour before a booking, its table shows **Reserved**. If you tap it for other guests, the till warns you; **Seat others here** goes ahead anyway.

**If the guests do not come,** press **Did not come**. The deposit stays until you choose **Give the deposit back** (cash from the drawer) or **Keep the deposit**. Both need a manager. To cancel a booking that has a deposit, give the deposit back first.

### 3.14 Deliveries and riders

*Only where the restaurant uses deliveries.*

1. Press **New delivery**. Type the customer's name, phone and address, check the delivery fee, and choose the rider or **Choose later**. Press **Start order**.
2. Add the items and press **Send**, as for any order.
3. When the food leaves, open **Deliveries** and press **Send out**. If no rider was chosen, the till asks **Which rider?**
4. When the rider reports back, press **Delivered**. If the food came back, choose **It came back** and say why.
5. When the rider brings the money, press **Money from rider**, choose the rider, tick the orders and check **To collect**. Choose how the money came and press **Record**. The orders are paid and a slip prints for the signature.

The delivery fee is on the bill as its own line. To change the address, fee or rider, use **Delivery details**. A manager adds riders under **Riders**. A delivery cannot be split, merged or moved to a table.

### 3.15 Sold out today

When the kitchen has finished something, mark it so that no till sells it.

1. Open **Sold out today**, on the floor or in the **☰** menu.
2. Find the item. Mark it **Sold out**, or type how many are left and press **Sell only this many**. The till counts down by itself.
3. If it is ready again, press **Available again**.

The menu shows **Sold out** or, for example, **3 left** on the item. The list clears by itself for the next business day. Everybody can read the list; only kitchen staff and managers can change it.

### 3.16 When there is no internet

Restaurant orders work offline only on **one main till**, chosen by the office, and only if it may sell offline. Every other device shows *No internet. Use the main till.* What the main till can do is in the *Selling Offline* chapter (Chapter 9).

### 3.17 What the Restaurant register does not do

- Line discounts and pack units are not available on restaurant orders. A discount on the whole order is given on the **Payment** screen.
- Table layout, stations, routing and choices are set up in the ERP, not on the till.
- The till cannot print to a printer it cannot reach: a network printer must be on the same network, and a USB printer must be on this computer or on a PC running OrbixPOS with **Print ALL slips here** ticked.


---

## 4. Quick reference

| Task | Pharmacy | Restaurant |
|---|---|---|
| Add an item | Scan, or type in **Scan or search a drug…** and press **Enter** (adds the first match) | Tap a tile; long-press for choices, course, hold or a note |
| Find an item | Type a code, a name or the generic name; check the line that was added | Type in **Search the menu…**; the grid updates |
| Set who/where the sale is for | Tap the **Customer** tile; press **Prescription** when one is needed | Tap a table on the **Floor**, or **New takeaway** |
| Change a quantity | **–** / **+** on the line, or tap the quantity and type it | **–** / **+** before sending; **Void** after |
| Sell by box/pack | Tap the unit under the name → **Sell by** | Not available |
| Remove a line | **✕** at the end of the line | **✕** before sending; **Void** after (a VOID slip prints) |
| Fire the order to the kitchen | — | **Send (N)**; held courses with **Fire (N)** |
| Print the bill | — | **Bill** (this till's receipt printer) |
| Take payment | **PAY** (right-hand panel) | **PAY** (bottom of the order); **Split bill** for several payment types, **÷2 ÷3 ÷4** to split evenly |
| Take a booking | — | **Bookings → New booking** |
| Send food to a customer's home | — | **New delivery**, then **Deliveries** |
| Mark an item finished | — | **Sold out today** |
| Switch register | Top-bar switcher — only when the sale is empty | Top-bar switcher — open orders stay on the ERP |

> **One more reminder.** The ERP server is always the authority on price, VAT and totals.

---

*Next: see the *Taking Payment* chapter (Chapter 5) for tenders, split payment, change, age confirmation and the receipt; and the *Starting and Ending a Shift* chapter (Chapter 2) for opening, the session menu, closing and reconciling the drawer.*
