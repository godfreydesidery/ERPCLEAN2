# Taking Payment

This chapter covers the moment of truth at the till: turning a basket of items into money in the drawer (or on the card terminal) and a receipt in the customer's hand. It explains the **Payment** screen, the ways a customer can pay, how to take a simple cash sale, how to split one sale across several payments, how to sell on account and take a debt payment, how points and gift vouchers work, and — importantly — what to do when you are not sure whether a payment went through.

Everything here works the same way in all three OrbixPOS modes — Supermarket, Pharmacy and Restaurant. The register differs, but the **Payment** screen is identical, because all three share one payment, receipt and session flow.

> Before you can take payment you must be signed in and have an **open** shift (an open session on a till). If you have not opened a shift yet, see the *Starting and Ending a Shift* chapter (Chapter 2). The **PAY** button is greyed out while the basket is empty.

---

## Opening the Payment screen

**What it is.** The **Payment** screen is a single panel that appears on top of your register when you are ready to collect money. On the left it shows the amount the customer owes and a running list of what they have paid so far; on the right it shows the amount box, a number pad and the buttons that finish the sale.

**Why it exists.** Ringing items and taking money are two separate steps on purpose. You build the basket first, check it with the customer, and only then move money.

**When it happens.** Once every item is in the basket and the customer is ready to pay.

**How it works.** When you press the **PAY** button on the register (it also shows the basket total), OrbixPOS makes two quick checks and then opens the **Payment** screen with the basket total as the amount due. Nothing is sent to the server yet. The sale is only created when you press **Complete sale**.

To open it:

1. Finish adding items to the basket on the register.
2. Read the total back to the customer.
3. Press **PAY** (bottom-right of the register).

Before the **Payment** screen opens, the till may stop you with one of these:

| What appears | Why | What to do |
|---|---|---|
| An **Unfinished sale** dialog | An earlier sale on this till was interrupted before the till knew whether it went through. It must be settled first, so the same customer is never charged twice. | Press **Check sale** — see **An unfinished sale from before** below. |
| The **Medicines in this sale** window | The basket has a medicine that needs a prescription or a second person. | Complete what it asks, then press **Continue** (Chapter 4). |
| **Select a customer before completing the sale.** and the **Customer** list | Every sale needs a customer, and this basket has none (usually because your company's walk-in customer could not be found). | Pick the customer — usually the walk-in / cash customer — from the list. You can search by name, code or phone. If you close the list without choosing, the Payment screen does not open. |

> You cannot open **Payment** with an empty basket — the **PAY** button is dimmed and does nothing until at least one line is on the ticket.

---

## What you see on the Payment screen

The **Payment** screen has two halves.

### The left half — what is owed and what is paid

| Area | What it shows |
| --- | --- |
| **AMOUNT DUE** | A large highlighted figure at the top, labelled **AMOUNT DUE** with the currency in brackets (for example **AMOUNT DUE (TZS)**). This is the basket total the customer must cover. |
| Payment-type buttons | **Cash**, **Mobile**, **Cheque**, **Card** and **Complimentary** — used to choose how the *next* payment is being made. The selected one is highlighted. **Voucher** and **Points** appear below them when the office has switched them on. |
| Customer account | For a named customer: what they owe, their limit and what is still available, with the switch **Put the unpaid rest on account**. |
| Tender list | The space below the buttons lists each payment you have added so far. Until you add one it reads *"Quick-cash or add a tender →"*. |
| **Total / Paid / Remaining / Change** | A short summary at the bottom: **Total** (the amount due), **Paid** (the payments you have added so far), **Remaining** (what is left to pay) or **On account** (what the customer will owe), and **Change** (shown only when the customer has handed over more than the total). When they apply it also shows **You saved** (offers), the service charge, the delivery fee, **Booking deposit**, **To pay now** and **Tip**. |

### The right half — the amount box and number pad

| Control | What it does |
| --- | --- |
| Amount box | A dark box at the top where the amount you are entering appears. It shows a faint **0** until you enter something. The cursor is already in it, so you can **type the amount on the keyboard** — digits and one decimal point, no commas (type `10000`, not `10,000`). Pressing **Enter** here is the same as pressing **Complete sale**. |
| Quick-cash buttons | A grid of suggested amounts: **Exact** and a few round amounts above it. **Exact** is always **what is left to pay**: the whole total at first, and only the rest after you have added a payment, a voucher, points or a deposit. For 12,500 left to pay, the others are **13,000**, **14,000**, **15,000** and **20,000**. One tap fills the amount box. |
| Number pad | Keys **0**–**9** for typing an amount by touch or mouse. **C** clears the amount box; the backspace key (⌫) deletes the last digit. The pad and the keyboard edit the same box. |
| **Discount** / **Bill discount** | Takes money off the whole bill. **Discount** is on restaurant orders; **Bill discount** is on other sales, when the office has switched offers on. See **Bill discount** below. |
| **Split bill** | Opens a form for paying one bill several ways at once — an amount for **Cash**, **Mobile**, **Cheque**, **Card** and **Complimentary** — and completes the sale when the bill is covered (see split payments below). On a restaurant order the **÷2 ÷3 ÷4** buttons sit beside it and divide what is left to pay. |
| **Add tender** | Records the amount in the box as one payment of the selected type, and adds it to the tender list. If the box is empty, it adds the **remaining balance** as that type. Use this for split payments (see below). |
| **Complete sale** | The big green button (it also shows the total) that finishes the sale, sends it to the server, and shows the receipt. |

> The amount you enter, the quick-cash buttons, and the **Change** figure are a **preview** to help you and the customer. The real price, tax and totals are calculated by the ERP server when you press **Complete sale**, and the receipt is built from what the server sends back. If a server figure ever differs from the on-screen preview, the server figure is the correct one.

> **If a line has no price yet,** the on-screen total cannot be known, so the till shows no **Change** figure and lets the server price the sale. If the product truly has no price, the server refuses the sale and tells you why.

---

## The payment types

**What a tender is.** A *tender* is one way of paying — the form the money takes. These are always there:

| Tender | Button label | What it means |
| --- | --- | --- |
| Cash | **Cash** | Notes and coins handed across the counter, paid into the drawer. |
| Mobile money | **Mobile** | A mobile-money transfer (for example M-Pesa, Tigo Pesa or Airtel Money), confirmed on the customer's or the shop's phone. |
| Cheque | **Cheque** | A bank cheque. |
| Card | **Card** | A debit or credit card, processed on your separate card terminal. |
| Give-away | **Complimentary** | Nothing is paid. The till asks who it was given to; a name is required, and a manager approves. |

These appear only for some shops and customers:

| Way to pay | When it is there |
| --- | --- |
| **On account** | The customer has a credit account and the till is online. See **Selling on account** below. |
| **Voucher** | The office has switched gift vouchers on. |
| **Points** | The office has switched points on, and a named customer is on the sale. |

**Why there are several.** Customers do not all pay the same way, and one customer may use more than one method for a single basket. Recording the method per payment means the receipt and the books show exactly how the money arrived — and only **Cash** counts towards the cash expected in your drawer.

**How it works.** Click a tender-type button to select it; it highlights. Whatever you do next (enter an amount, press **Add tender**, or press **Complete sale**) applies to that type. **Cash** is selected when the screen opens.

> **Card data is never typed into OrbixPOS.** When the customer pays by **Card**, you run the card on your external card terminal (the physical card machine beside the till). OrbixPOS only records *that* a card payment of a given amount was taken — it never asks for, stores, or shows a card number, PIN, or CVV. The approval number it asks for is the short number on the card machine's slip, not the card number.

> **Confirm mobile money before you complete.** OrbixPOS does not send a payment request to the customer's phone. Wait until the transfer is confirmed on the phone, then record it as **Mobile**.

---

## References for mobile money and card

When a payment is **Mobile** or **Card**, the till asks for its number before it completes the sale. The number helps the office to find the payment later.

- **Mobile:** the **Mobile money reference** box opens. Type the transaction number from the message on the phone. Check that the message is new and the amount is right. If the customer has no number, press **Not available**: the sale goes on and the payment is saved with the reference **NA**. Tills on version 1.18.3 or older insist on the number.
- **Card:** the **Card approval number** box opens. Type the approval number from the card machine's slip, or press **Skip** if there is none.

If you close the mobile money box, you see *Sale not completed — no payment reference. Press Complete sale when you have it.* Nothing was charged.

---

## Task: a simple cash sale

This is the everyday case — the customer pays the whole basket in cash.

1. With the basket ready, press **PAY** on the register. The **Payment** screen opens with **Cash** already selected and **AMOUNT DUE** showing the total.
2. Take the cash from the customer.
3. Enter how much cash they gave you, in one of these ways:
   - press a **quick-cash** button that matches (for example **Exact** if they paid the exact total, or **20,000** if they handed over a 20,000 note); **or**
   - type the amount on the keyboard or the number pad.
4. Check the **Change** figure at the bottom-left. If the customer gave you more than the total, OrbixPOS shows the change you owe them. If they paid the exact amount, no change is shown.
5. Press **Complete sale** (or press **Enter**).
6. Hand over the change shown, then give the customer their receipt (see **After payment** below).

> For an exact-cash sale you do not have to enter anything at all — just press **Complete sale** and the till settles the basket in cash for its exact total. Entering the cash given is only needed so the till can show you the **Change**.

> If you enter **less** than the total and press **Complete sale**, the till stops and says *"Tendered … is less than the total …. Use Add tender to split, or key the full amount."* Enter the full amount, or take the rest by another method (see split payments).

**What happens behind the scenes.** When you press **Complete sale**, OrbixPOS sends the basket and the payment to the ERP server. The server prices every line, adds tax, finalises the sale, and returns a finished invoice. OrbixPOS clears the basket, saves the receipt on this device, and shows it to you.

---

## Task: a single non-cash payment

If the customer pays the whole basket by **Card**, **Mobile** or **Cheque**:

1. Press **PAY**.
2. Click the tender type (for example **Mobile**).
3. Take the payment on the card terminal or confirm it on the phone, for the exact total.
4. Press **Complete sale**, and type the reference if the till asks for it. With nothing entered, the whole total is recorded under the type you selected — it is never silently recorded as cash.

If you do enter an amount, it must be the full total; for part-payments use **Add tender** (next section).

---

## Task: split or multi-tender payment

**What it is.** A *split* (or *multi-tender*) payment is one sale paid with two or more payments — for example part on **Card** and the rest in **Cash**, or a mobile-money transfer plus some cash.

**Why it exists.** Customers do not always have enough of one tender. Splitting lets a single basket be settled however the customer can actually pay, while still producing one sale and one receipt.

**How it works.** The quickest way is **Split bill**: you enter every part on one form and the sale completes when they add up to the bill. You can also add each payment one at a time with **Add tender**.

To take a split payment with **Split bill**:

1. Press **PAY** to open the **Payment** screen.
2. Press **Split bill** (under the amount box). The **Split the bill** form opens, showing the **Amount due** and one line per payment type.
3. Type each part on its line — for a bill of 35,000, for example, `10000` on **Cash** and `15000` on **Card**.
4. For the last part, press **Rest** beside its type (for example **Mobile**): it fills in exactly what is still to pay. **Remaining** shows what is left until the bill is covered; if cash is more than needed, **Change (cash)** shows what to give back.
5. Press **Complete sale** on the form. It stays greyed out until the bill is covered. The sale completes and the receipt comes up, ready to print, listing each payment.

A **Complimentary** part still asks who it was given to, and needs a manager if you may not approve it yourself. To change the parts before completing, press **Split bill** again — the form opens with the amounts already entered.

To take a split payment one payment at a time with **Add tender**:

1. Press **PAY** to open the **Payment** screen.
2. Choose the tender type for the first payment (for example click **Mobile**).
3. Enter that payment's amount (for example the mobile-money portion).
4. Press **Add tender**. The payment appears in the tender list on the left, and **Paid** increases by that amount.
5. For the last payment, click its tender type (for example **Cash**) and either enter the cash handed over, or leave the box empty — **Add tender** with an empty box adds exactly the remaining balance.
6. Press **Add tender** again, and watch **Paid**. When it reaches the **Total**, the sale is fully covered. (If the last tender is cash and the customer over-pays, the **Change** figure tells you what to give back.)
7. Press **Complete sale**.

> **Removing a payment you added by mistake.** Each row in the tender list has a small **×** on the right. Click it to remove that payment before you complete the sale. The **Paid** total updates immediately.

> **Keep non-cash payments exact.** Make any **Card**, **Mobile** or **Cheque** payment the precise amount for that portion, and let **Cash** be the one that absorbs any over-payment (the change). Change is given only on cash; over-paying on a non-cash tender is refused by the server.

### Split-payment troubleshooting

| What you see | What to do |
| --- | --- |
| **Complete sale** on the **Split the bill** form stays greyed out | The parts do not yet cover the bill — look at **Remaining** and enter the rest. If it says *"Only cash gives change"*, the card, mobile, cheque and complimentary parts add up to more than the bill: lower them and let **Cash** take the extra. |
| *"Tendered … is less than the total …."* when you press **Complete sale** | The payments you added do not yet cover the **Total**. Add another tender for the shortfall, then press **Complete sale** again. |
| You added the wrong amount or wrong type | Click the **×** on that row in the tender list to remove it, then add it again correctly. |
| The customer changes their mind about how to pay | Remove the tenders with **×** and start the payment again, or close the **Payment** screen (the **×** at the top, or **Esc**) to return to the basket. |

---

## Selling on account (credit)

**What it is.** The customer takes the goods now and pays later. It works only for a **named customer with a credit account**, and only while the till is online.

1. Choose the customer before you press **PAY**. The **Payment** screen shows what they **owe**, what is **overdue**, their **limit** and what is still **available**.
2. If they pay a part now, add that payment.
3. Turn on **Put the unpaid rest on account** (*Take part payment now, or none — the rest is owed.*). The summary shows the rest as **On account**.
4. Press **Complete sale**. Read the question **Put it on account?** to the customer, then press **Put on account**.
5. The receipt shows **ON ACCOUNT** with a line for the customer's signature. Keep the signed copy if your shop asks for it.

| What you see | What to do |
| --- | --- |
| *This customer has no credit account, so they pay in full.* | Take full payment. The office opens accounts. |
| *This customer's account is on hold. Take full payment.* | The office has stopped credit for this customer. No manager can approve it at the till. |
| **Get manager approval to go over the limit** on a red banner | The sale takes the customer over their credit limit. A manager approves in **Manager approval — over credit limit**, or the customer pays more now. |

### Taking a debt payment

1. Put the customer on the sale screen, or choose them in the window. Open **☰ → Customer account**. It shows the balance.
2. Press **Take payment**. Type the **Amount paid (TZS)** and choose cash, mobile or card. Mobile money needs its reference. For card, type the approval number from the slip if there is one; tills on version 1.18.0 or older insist on it.
3. Confirm. You see *Payment … recorded*, with what the customer still owes, and a **payment receipt** prints.

The payment clears the **oldest** unpaid invoices first. Anything over what is owed stays on the account for next time. You need an open shift, and cash goes into your drawer. If there is no answer, press **Take payment** again: it is never recorded twice.

---

## Bill discount

A bill discount takes money off the whole sale. On a restaurant order it is on the **Discount** row; on other sales it is on the **Bill discount** row, which shows only when the office has switched offers on.

1. Press **Add** on the row, before you take any payment.
2. Choose **Percent (%)** or **Amount (TZS)** and type it.
3. Choose the **Reason**, for example **Damaged goods** or **Loyal customer**, and press **Apply**.

The new total shows at once. Offers and line discounts come off first. If you had already added payments, they are removed, because the total has changed: take them again. If the discount is more than you may give alone, the till asks for a manager.

If you see *The price changed. The new total is …. Take the payment again.*, an offer or a price changed while you were at the payment screen. Tell the customer the new total and start the payment again.

---

## Points and gift vouchers

*Points and vouchers are off until the office switches them on. Each can be on without the other. Both need the internet.*

### Paying with points

A customer earns points on what they buy and can spend them later as money.

1. Put the **named customer** on the sale. The walk-in customer cannot hold points.
2. On the **Payment** screen, read the line under **Points**: how many points the customer has and what they are worth.
3. Press **Points**. **Points to use** already shows the most that can be used. Lower it if the customer wants, check **Worth …**, and press **Use points**.
4. Take the rest in any other way. **Exact** shows what is left.

The receipt shows the points used, the points earned and the new balance. If the till says *Use at least … points* or *No more than … points can be used here*, type a number inside that limit.

### Paying with a gift voucher

1. Press **Voucher**.
2. Scan or type the **Voucher code** and press **Use voucher**.
3. The till uses as much of the voucher as the sale needs and says what is left on it. If the voucher does not cover the sale, take the rest in another way.

Money left on a voucher stays on it for next time. It is not given as cash. The receipt shows the last 4 characters of the code and what is left.

| What you see | What to do |
| --- | --- |
| *No voucher has that code. Check it and try again.* | Read the code again, character by character. |
| *This voucher ended on ….* / *This voucher was cancelled.* / *Nothing is left on this voucher.* | It cannot be used. Take another payment; send questions to the office. |
| *This voucher is already on this payment.* | You scanned it twice. Nothing to do. |
| *The voucher could not be checked. Try again.* | Check the connection and try again. |

### Selling a gift voucher

A gift voucher is **not** a sale of goods: it has no VAT and does not show in sales. The customer pays now, and the voucher is used later.

1. Open **☰ → Sell a gift voucher**. You need an open shift.
2. Type the amount and choose how it is **Paid by**: cash, mobile money or card. Mobile money needs its reference.
3. Press **Sell voucher**. The **New voucher** window shows the code, the amount and **Valid until …**, and the voucher prints.
4. Give the paper to the customer. **The code is shown only now**: if it did not print, press **Print again** or write it down. Then press **Customer has it**.

If the server does not answer, press **Send again** in the **Finish this first** box. Do not sell a second voucher: the first may already be recorded.

> **Treat a voucher like cash.** Anyone who has the code can spend it.

---

## Restaurant: deposit, service charge and tip

For a restaurant order the summary also shows the **service charge**, the **delivery fee** and any **booking deposit**. Leave **Use the booking deposit** on to take the deposit off; **To pay now** is the rest. If the deposit is larger than the bill, the part not used stays held, to be given back under **Bookings**. A **Tip** is added on its own row and does not change the bill. All of these are explained in Chapter 4.

---

## The change preview

**What it is.** The **Change** figure on the **Payment** screen is how much money you owe the customer back when they have handed over more than the basket total.

**Why it is a preview.** The figure is calculated on the till as a convenience so you can count out the change quickly. The receipt prints the change too, taken from the finalised sale.

**How it appears.** **Change** is shown at the bottom-left, under **Total** and **Paid**, only when there is change to give:

- in a plain cash sale, it is the cash you entered minus the total;
- in a split sale, it is the total of the payments added minus the total owed.

> If **Change** does not appear, there is no change to give — the customer paid the exact amount, has not yet covered the total, or a line has no price yet.

---

## Completing the sale

**What it is.** **Complete sale** is the button that turns your prepared payment into a real, recorded sale on the ERP server and produces the receipt.

**Why it is the only step that commits.** Up to this point everything on the **Payment** screen is local preparation. **Complete sale** is the single action that sends the sale to the server and finalises the invoice. Nothing is charged before you press it.

**How it works.** When you press **Complete sale**:

1. OrbixPOS checks that the payments cover the total. If they do not, it warns you (*"Tendered … is less than the total …"*) and stops — fix the payments and try again.
2. If the basket contains an **age-restricted** item, you are asked to confirm the customer's age first (see below).
3. The sale is sent to the server. The button is disabled, and the **Payment** screen cannot be closed, until the server answers.
4. On success, the basket clears, the receipt is saved on this device, and the **Sale complete** receipt appears.

> **Press it once and wait.** While the sale is being sent, the button is disabled so a second press cannot fire. If the connection is slow, give it a moment rather than pressing repeatedly.

### Age-restricted items

**What it is.** Some products (for example alcohol, tobacco or certain medicines) have a minimum legal age. OrbixPOS flags these and asks you to confirm the customer is old enough before the sale can complete.

**How it works.** If the basket contains a restricted item, pressing **Complete sale** opens an **Age-restricted items** prompt: "This basket contains 18+ items. Confirm you have verified the customer meets the minimum age." (or 21+).

1. Verify the customer's age — by checking ID where required.
2. If they meet the minimum age, press **Age verified** and the sale continues.
3. If they do not, press **Cancel**. The sale is stopped (you will see *"Sale stopped: age not verified."*); remove the restricted item before completing.

> Only press **Age verified** once you have genuinely checked. Pressing it records that the check was done.

> **Supervisors with the age-override right:** **Cancel** always stops the sale, for everyone. An account allowed to override the age check also sees a third button, **Override without check**, in the **Age-restricted items** prompt. Pressing it completes the sale without the age confirmation. Use it only when your shop's policy allows it.

### When the server refuses the sale

If the server definitely refuses the sale — for example the session has been closed, an item is out of stock, or a discount is larger than you may give — a red banner appears on the left with the server's reason and the line **"Nothing was charged. Fix it and try again."** The same reason appears briefly at the bottom of the screen. The basket is still there.

1. Read the reason.
2. Fix the cause (close the Payment screen to change the basket if needed).
3. Press **Complete sale** again.

The banner can offer a button that solves the problem:

| Button on the banner | When | Who can approve |
| --- | --- | --- |
| **Get manager approval for the discount** | The discount is more than you may give alone. | A sales or branch manager |
| **Get manager approval to go over the limit** | A sale on account passes the customer's credit limit. | A sales or branch manager |
| **Get manager approval to sell expired stock** | A batch in the sale is past its expiry date, and your company allows approval. | A sales or branch manager |
| **Check the medicines** | A prescription, a reason or a second person is missing. | See Chapter 4 |
| **No connection — finish this sale offline** | The server cannot be reached, and this till may sell offline. | No approval (Chapter 9) |

If the refusal is about a **discount** above what a cashier may give alone, the banner also offers **Get manager approval for the discount**. A manager types their username and password in the **Manager approval — discount** dialog; the till then retries the same sale with the approval attached and shows **Approved by …** with the manager's name.

If the till says **"This basket is too old to complete. Nothing was charged — ring it again."**, the basket waited too long before reaching the server. Nothing was charged; ring it again.

---

## "Did that go through?" — the safe retry

**What it is.** Sometimes you press **Complete sale** and the till cannot tell whether the sale succeeded — the network drops, the server takes too long to answer, or the server reports an error after it may already have saved the sale. OrbixPOS handles this so you can safely try again **without charging the customer twice**.

**Why it exists.** A slow or broken network at the moment money changes hands is a real risk: retry the wrong way and you might charge twice; do not retry and you might lose the sale. OrbixPOS removes that dilemma.

**How it works.** Every sale carries a hidden reference that stays the same across every retry, and the till saves it on the device *before* sending the sale. The server remembers the reference. If the first attempt actually reached the server, retrying with the same reference simply returns that *same* sale — it does not create a second one. If it never reached the server, the retry creates the sale normally. Either way you end up with exactly one sale.

When the outcome is unknown, a yellow banner appears on the left:

> *"No answer from the ERP, so we cannot tell whether this sale went through. Press Retry — it is safe. If the sale was already recorded you will get that same receipt back, never a second charge."*

At the same time the green button changes from **Complete sale** to **Retry this sale**. If the server did send an explanation, it is shown in smaller text under the banner, starting **"The ERP said:"** — for example that a product has no price yet.

What to do:

1. Read the yellow banner. It means: the till is not sure whether the sale was recorded.
2. Press **Retry this sale**.
3. One of two things happens:
   - if the sale had gone through, the original receipt appears — no second charge;
   - if it had not, the sale is created now and the receipt appears.
4. You can press **Retry this sale** as many times as it takes; it is always safe.
5. If it keeps failing, read the **"The ERP said:"** line and show it to your supervisor. A retry cannot fix a problem such as an unpriced product — the product must be fixed in the ERP first.

| What you see | What it means | What to do |
| --- | --- | --- |
| Yellow *"No answer from the ERP…"* banner and a **Retry this sale** button | The till could not confirm the sale. | Press **Retry this sale**. It returns the original sale if it went through, or completes it if it did not. |
| The same, plus *"The ERP said: …"* | The server gave a reason, but the till still cannot be sure nothing was saved. | Retry once. If it fails again with the same reason, fix that reason (ask your supervisor). |
| Red banner with *"Nothing was charged. Fix it and try again."* | The server definitely refused the sale. Nothing was saved. | Fix the cause and press **Complete sale** again. |
| The receipt appears (**Sale complete**) | The sale succeeded. | Hand over change and the receipt; you are done. |

> Do **not** clear the basket and ring the items again after an unknown outcome. Always use **Retry this sale** on the same **Payment** screen — that is what protects against a double charge.

### An unfinished sale from before

If you close the **Payment** screen while the outcome is still unknown — or the app is closed, the PC restarts, or the power fails in the middle of a sale — the till remembers that sale. The next time you reach the register, or press **PAY**, it shows an **Unfinished sale** dialog: "A sale of TZS … started at … was interrupted before we knew whether it went through."

| Button | What it does |
| --- | --- |
| **Check sale** | Asks the ERP what happened. It only reads — it charges nothing. This is the one to press. |
| **Not now** | Leaves the question open. The till will not let you take another payment until it is settled. |
| **Leave unresolved…** | Gives up without an answer. It needs a manager's approval and is recorded on the ERP. Use it only when the ERP cannot answer and a supervisor decides. |

After **Check sale**, one of these follows:

| What the till says | What to do |
| --- | --- |
| **That sale went through as …** (the receipt number) **Nothing more to do.** and the receipt | The customer was charged. Give them the receipt if they are still there. Do not ring it again. |
| **Nothing was recorded** — "The ERP has no sale under this reference, so the customer was not charged." | If the customer is still there and wants the goods, press **Complete the sale** — it is sent under the same reference, so it can never charge twice. If they have left, press **Discard** (*"Discarded — nothing was charged."*). |
| **That sale is still going through. Give it a moment, then check again.** | The ERP is still working on it. Wait a few seconds and press **Check sale** again. |
| **Cannot reach the ERP to check. Try again when the connection is back.** | The till is offline. Fix the connection, then check again. |

If a manager approves **Leave unresolved…**, the till says *"Left unresolved … Check Today's sales before ringing it again."* Do exactly that: look for the sale in **Today's sales** before ringing the customer's goods again.

---

## After payment: the receipt

When the sale completes, OrbixPOS shows the **Sale complete** receipt straight away — on screen, laid out exactly as it will print. Press **Print** to print it on the receipt printer, unless the till is set to print it by itself. If the till is set to open the cash drawer, the drawer opens now, as a cash sale completes, whether you print or not (it does not open again for a second copy or a reprint).

From the same screen you can produce a **Gift receipt** (which hides prices), or — with the right permission and while your session is open — **Refund / reverse** the whole sale (for a cashier, a manager approves it). The receipt is also saved on this device so you can reprint it later without creating a new sale.

If no printer is set up, **Print** shows **No receipt printer set — configure one in Setup.** The sale is still complete and the receipt can be reprinted later.

The full set of receipt actions — printing, gift receipts, reprints and refunds — is covered in the next chapter, *Receipts and Refunds* (Chapter 6).

---

## Quick reference

| You want to… | Do this |
| --- | --- |
| Open the payment screen | Press **PAY** on the register (basket must not be empty). Settle any **Unfinished sale** first. |
| Take exact cash | Press **Complete sale** (no need to enter anything). |
| Take cash and give change | Enter the cash given (keyboard, pad, or a quick-cash button), check **Change**, press **Complete sale** or **Enter**. |
| Take one card / mobile / cheque payment | Click the tender type, take the payment for the exact total, press **Complete sale**. |
| Record a mobile money or card payment | Take the payment, press **Complete sale**, type the reference. |
| Sell on account | Choose the customer first; on the Payment screen turn on **Put the unpaid rest on account**. |
| Take a debt payment | **☰ → Customer account → Take payment**. |
| Take money off the whole bill | **Add** on the **Bill discount** (or **Discount**) row. |
| Use points or a gift voucher | **Points** or **Voucher** on the Payment screen, then take the rest. |
| Sell a gift voucher | **☰ → Sell a gift voucher**. |
| Split across methods | Pick a type, enter the amount, press **Add tender**; repeat (an empty box adds the remaining balance); press **Complete sale**. |
| Remove a payment you added | Click the **×** on its row in the tender list. |
| Sell an age-restricted item | Press **Complete sale**, check ID, then **Age verified**. |
| Recover from an unknown outcome | Press **Retry this sale** under the yellow banner — it never double-charges. |
| Settle an interrupted sale | **Unfinished sale → Check sale**, then follow what it says. |
| Get a discount approved | **Get manager approval for the discount** on the red banner; a manager signs in to the approval dialog. |
| Print the receipt | Press **Print** on the **Sale complete** screen. |
| Abandon the payment | Press the **×** at the top of the **Payment** screen (or **Esc**) to return to the basket. |
