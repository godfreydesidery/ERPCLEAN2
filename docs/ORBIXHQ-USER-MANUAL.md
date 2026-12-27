# OrbixHQ User Manual

_ERPCLEAN2 — modular-monolith ERP (Spring Boot + Angular + PostgreSQL). Generated from the live codebase + the verified test-case suite._

## Contents

1. [Getting started](#getting-started)
    - [Install the app](#install-the-app)
    - [Sign in for the first time](#sign-in-for-the-first-time)
    - [The app lock](#the-app-lock)
    - [Find your way around](#find-your-way-around)
    - [Choose the branch](#choose-the-branch)
    - [Refresh](#refresh)
2. [Dashboard](#dashboard)
    - [The figures](#the-figures)
    - [Needs attention](#needs-attention)
    - [Quick actions and notifications](#quick-actions-and-notifications)
3. [Quick sale: selling from the phone](#quick-sale-selling-from-the-phone)
    - [Before you start (for the manager)](#before-you-start-for-the-manager)
    - [Who lands on Quick sale](#who-lands-on-quick-sale)
    - [Start selling](#start-selling)
    - [Add items](#add-items)
    - [Change a line](#change-a-line)
    - [Choose the customer](#choose-the-customer)
    - [Charge](#charge)
    - [The receipt](#the-receipt)
    - [Close my till](#close-my-till)
    - [When Quick sale says you cannot sell](#when-quick-sale-says-you-cannot-sell)
    - [What Quick sale does not do](#what-quick-sale-does-not-do)
    - [Find who bought a phone](#find-who-bought-a-phone)
4. [Approvals](#approvals)
5. [Stock and items](#stock-and-items)
    - [Receive goods](#receive-goods)
    - [Stock adjustment](#stock-adjustment)
    - [Products](#products)
    - [New item](#new-item)
    - [Pack sizes](#pack-sizes)
    - [New supplier](#new-supplier)
6. [Reports](#reports)
    - [Sales and money](#sales-and-money)
    - [Stock](#stock)
    - [Restaurants](#restaurants)
    - [Send a report](#send-a-report)
7. [Tills](#tills)
    - [X read](#x-read)
    - [Close a till](#close-a-till)
    - [Closed tills and reconciling](#closed-tills-and-reconciling)
8. [Your settings](#your-settings)
    - [Security](#security)
    - [What you can do](#what-you-can-do)
    - [Receipt printer](#receipt-printer)
    - [About](#about)
9. [When something goes wrong](#when-something-goes-wrong)

---

# Getting started

OrbixHQ is the phone app of your ERP. Owners and managers use it to see how the business is doing, approve documents and look after stock and tills. Shop attendants can use it as a small till, called **Quick sale**.

The app shows live figures from your company's server, so the phone needs an internet connection.

> **You may see less than this manual describes.** Each person sees only what their role allows. If a page says *You do not have access to this*, ask your administrator.

## Install the app

- **Android:** open the app file your administrator sent you and follow the steps on the phone. A newer version installs over the old one. You do not need to remove the old one.
- **iPhone:** open the web address your administrator gave you in Safari, tap **Share**, then **Add to Home Screen**. It opens like any other app. In this manual, a note says where the iPhone works differently.

Some companies have their own version of the app with their own name and colours. It works the same way.

## Sign in for the first time

1. If the app says *This phone is not connected to a server yet*, tap **Enter server address**, type the address your administrator gave you and save it. You do this once.
2. Type your **Username** and **Password** and tap **Sign in**.
3. If you were given a temporary password, the app asks you to choose your own.
4. The app asks you to choose an app PIN of 4 to 6 digits. Type it, then type it again.
5. On Android, the app may offer to open with your fingerprint or face. Tap **Use fingerprint** or **Not now**.

## The app lock

The app locks after a few minutes without use, and when you leave it for more than about half a minute. Enter your PIN to go on. It also locks when you choose **Lock now**.

Five wrong PINs in a row sign you out. You then sign in with your password and choose a new PIN.

**Forgot your PIN?** Tap **Forgot PIN? Sign out**, sign in with your password and choose a new one.

## Find your way around

There are four tabs at the bottom:

| Tab | What it is for |
|---|---|
| **Dashboard** | Today's figures, and what needs your attention |
| **Reports** | Sales, money, stock and till reports |
| **Operations** | Things you do: approve, sell, receive goods, correct stock, close a till |
| **You** | Your branch, your PIN and password, and what you may do |

An attendant who only sells opens straight on **Quick sale**. Tap **⋮**, then **Reports and more** for the rest of the app.

## Choose the branch

The branch you work in is shown at the top. Tap it to choose another one. Every figure follows what you pick.

If you may see several branches you can also choose **All branches**. Stock on hand is kept for each branch, so some stock pages ask you to choose one branch first. Receiving goods, correcting stock and Quick sale are always done at one branch.

## Refresh

Pull the page down to load the latest figures.

---

# Dashboard

The dashboard opens first for owners and managers. It shows only the figures you may see.

## The figures

| Figure | What it means |
|---|---|
| **Today's sales** and **This month** | Finalised sales, with VAT, less returns |
| **Gross margin** | Sales less what the goods cost. *Partial* means some items sold have no recorded cost and are left out |
| **Items sold today**, **VAT today** | From today's finalised sales |
| **Stock value (cost)** | What the stock on hand cost you |
| **Sales value** | What the same stock would sell for |

Below these you find **Sales by branch**, **Cash and bank**, **Sales breakdown** and stock that has expired or soon will. Tap one to open the full report.

## Needs attention

This list shows items below zero and items at or below their reorder level.

- **Below zero** means more was sold than the system had on record. Count the item and correct it with **Stock adjustment**.
- **Below reorder level** means it is time to buy. **Reports › Reorder list** shows how much and from whom.

## Quick actions and notifications

The buttons under **Quick actions** open **Receive goods**, **Stock adjustment** and **Approvals**.

The bell at the top opens **Notifications**, for example low stock or an approval waiting for you. Tap one to mark it read, or tap **Mark all read**.

---

# Quick sale: selling from the phone

Quick sale turns the OrbixHQ app (and the Orbix App on iPhone) into a simple till. It is meant
for small shops where the attendant's phone is the till: find the item, take the money, hand
over the receipt. Everything else (prices, the cash account, the customer) comes from the
shop's normal settings.

> **Teaching an attendant?** Give them the two-page picture guide,
> [Quick sale on your phone](../ORBIXHQ-QUICK-SALE-GUIDE.pdf)
> ([Word version](../ORBIXHQ-QUICK-SALE-GUIDE.docx)). This page has the full detail.

> **Phone receipts are not fiscal receipts.** A sale made in Quick sale is a real sale in the
> books, but no EFD/VFD receipt is issued for it. Every phone receipt says *Not a fiscal
> receipt*. Where a fiscal receipt is required, sell from the Windows POS.

## Before you start (for the manager)

Quick sale works when all of these are true:

- The tenant's subscription has the **Mobile POS** add-on. It needs the **OrbixHQ app** add-on
  too: Mobile POS cannot be switched on without it, and switching OrbixHQ off switches Mobile
  POS off. (Installs without a subscription plan, such as a shop's own server, are not limited.)
- The user has the permission to sell at the till (`POS.SALE.CREATE`) and is assigned to the
  branch they sell at.
- The company has a cash account (the till's money goes there, as for any till).
- The item is sold at the branch and has a price there.

You do **not** create the phone till. The first time an attendant starts selling, the server
creates a till for them at that branch, named **Mobile — (their name)**. It appears in
**Point of Sale › POS Tills** on the web with a **Phone** tag, and it counts towards the plan's
till limit. Each attendant has their own phone till per branch; only they can open it.

## Who lands on Quick sale

A user who can sell but cannot reconcile tills or see stock values (a typical attendant) opens
the app straight on **Quick sale**. **Reports and more** in its **⋮** menu leads to the rest of
the app. Owners and managers open the app as before and find Quick sale under **Operations ›
Sell › Quick sale**.

## Start selling

At the start of the day Quick sale shows **Start selling**.

1. If there is cash in the drawer, enter it in **Cash in the drawer now (optional)**. Leave it
   empty if you start with none.
2. Tap **Start selling**. The till's shift opens and the basket appears.

The header shows the branch, and how many sales and how much this till has sold today.

## Add items

The basket is the main screen. It only shows what you are selling now.

- **Search:** type part of the name or the code in **Search item or type a code**. Tap the
  item to add it. The search box clears and you are back in the basket, with the item at the
  top.
- **Scan with the camera:** tap the scan button next to the search box (or **Scan** on an
  empty basket) and point the camera at the barcode. On iPhone, allow the camera when asked.
- **Scanner gun:** a Bluetooth barcode gun types the code into the search box and presses
  Enter; the item is added at once.
- **Show all items:** on an empty basket, tap **Show all items** to see every item sold at the
  branch. Each tap adds one (*Added (item)* shows briefly); tap **Back to basket** when done.

**Colours and sizes:** an item that comes in several colours or sizes is one row in the list,
marked *Choose the colour or size*. Tap it and pick the one you are selling. Each shows its price,
and its stock if you may see stock. Scanning the barcode of one of them adds it directly.

Adding the same item again adds one more to its line. Scanning a scale label with a price
(an item weighed and priced at the counter) adds a line that totals exactly that price; the weight
is worked out from today's price.

**Phones and other items with an IMEI:** when you add one, a box asks for its **IMEI / serial
number**. Type or scan the number of each unit, then tap **Done**. You cannot charge until every
unit has its number. The receipt shows the numbers and the warranty.

## Change a line

- Tap **+** or **−** on a line to add or take away one. Taking the last one away removes the
  line.
- Tap the item's name to open it. You can type the **Quantity**, give a **Discount on this
  line (amount)**, or **Remove** it. Tap **Save**.

A discount shows under the line in green (*Less TZS 1,500*). The discount comes off before VAT,
exactly as on the Windows POS.

### Offers and quantity prices

Where the shop runs offers, the phone charges the same as the till. The line shows the offer and
what it saves in green (*Weekend offer: saves TZS 500*), or *Quantity price* when buying many
is cheaper. The total already has the saving taken off, and the receipt names the offer.

- If an offer starts or ends while you are selling, the app says *The price has changed* and shows
  the new total. Tell the customer, then tap **Charge** again.
- If the app says *The offers could not be checked*, check the network and tap **Try again**. The
  sale waits until the price is known.

### Discounts that need a supervisor

Small discounts go through. If a discount is more than the attendant may give, the sale is
refused when you charge, with a message and the button **Supervisor approves the discount**.
The supervisor enters their **Username** and **Password** on the same phone and taps
**Approve**. The line then shows *approved by (name)*; tap **Charge** again.

## Choose the customer

The sale is to the **Walk-in customer** unless you change it. Tap **Change**, type part of the
customer's name, phone or code, and tap the customer. The whole basket is priced again for
that customer, so a customer with their own prices pays them. To go back, choose **Walk-in
customer**.

## Charge

1. Tap **Charge**.
2. Choose how the customer pays: **Cash**, **Mobile money** or **Card**.
3. For cash, type what the customer hands over in **Cash given (optional)**. The change is
   shown. Leave it empty if they pay the exact amount.
4. If the basket has an age-restricted item, tick the box to confirm you checked the customer's
   age.
5. Tap **Complete sale**.

**Sale complete** shows the invoice number, the total, the change, each line with its discount,
and *You saved* when there was a discount.

### If the connection drops

If the network drops before the sale is confirmed, a yellow message says so. Tap **Try again**:
the customer is never charged twice. If you decide not to finish it, tap **Cancel this sale**;
the app checks with the server and tells you whether the sale went through (*Here is its
receipt*) or was not made (*Nothing was charged*).

## The receipt

- **Print receipt** (Android): prints on a paired Bluetooth receipt printer. The first time,
  tap **Choose a printer**, pick it from the paired printers and choose **58 mm** or **80 mm**
  paper. You can change it later under **⋮ › Receipt printer** or in **Settings**. Pair the
  printer in the phone's Bluetooth settings first.
- **Share receipt:** sends the receipt as a PDF or text by WhatsApp, SMS, e-mail or any app on
  the phone. On iPhone this is how the customer gets a receipt.
- **New sale** starts the next sale with an empty basket.

## Close my till

At the end of the day, open **⋮ › Close my till**, count the cash and close it, as for any till.
A manager reconciles it on the web like other till sessions.

If yesterday's shift is still open, Quick sale shows *Your till shift from an earlier day is
still open. Close it first, then start selling.* with a **Close my till** button.

## When Quick sale says you cannot sell

| Message | What to do |
|---|---|
| Mobile POS is not part of your plan. Please contact your provider to add it. | The provider adds the Mobile POS add-on. |
| The system is read-only until the subscription is paid. | The subscription must be paid. |
| You are not allowed to sell. Ask your manager. | The user needs the sell permission. |
| Your sales agent record is not active. Ask your manager to reactivate it. | Reactivate the user's sales agent record. |
| Your phone till has been switched off. Ask your manager. | Activate the till in **POS Tills**. |
| This till has been switched off, so it cannot take new sales. | The manager switched the till off during the shift. Ask them to close the shift or switch the till back on. |
| Your plan's till limit is reached, so a phone till cannot be added. Ask your provider. | Free a till or raise the limit. |
| The company has no cash account for a till. Ask your manager. | Create a cash account. |
| (Item) has no price at this branch. Ask your manager. | Price the item at the branch. |

## What Quick sale does not do

Quick sale is online only: the phone needs a connection for each sale. It does not do returns,
held sales, split payments, credit sales or fiscal receipts. Use the Windows POS or the web for
those.

Two things work at the tills but not on the phone:

- **Points and gift vouchers.** A customer who wants to pay with them pays at a till. The payment
  box on the phone says so.
- **Medicines that need a prescription or a second person.** Where the shop requires one, the app
  says *Sell it at the till* before any money is taken.

## Find who bought a phone

Open **Operations**, then **Find IMEI / serial number**. Type the number or scan it with the camera
and tap **Find**. You see where the unit is, the goods receipt it came in on, each customer it was
sold to with the date and receipt number, and whether it is still under warranty. You need
permission to view stock.

---

# Approvals

Open **Operations › Approvals**. Under **Waiting for you** are the documents you can approve, oldest first: purchase orders, supplier payments and others your company has set up.

1. Tap a request to open it. You see who asked, when, the branch and the approval steps.
2. Write a **Note** if you want to. A note is needed to reject.
3. Tap **Approve** or **Reject**, and confirm.

**Reject** ends the approval. The person who asked sees your reason.

When a document needs more than one person, your approval passes it to the next step. The steps show who has approved and who is still to act.

If nothing is waiting, the page says *Nothing waiting for you*.

---

# Stock and items

All of these are under **Operations**.

## Receive goods

Use this when a supplier delivers goods and there is no purchase order. Stock goes up when you save.

1. Tap **Receive goods**, then choose the **Supplier**.
2. Type the **Delivery note number** if the supplier gave you one.
3. Tap **Add an item** and choose the item. If it comes in more than one unit, choose the unit it was delivered in, such as the carton.
4. Enter the quantity and the **Cost per** unit. The page shows how many pieces this adds to stock.
5. For phones and other items with an IMEI, enter the number of each unit.
6. Add the other items, check the **Total value** and tap **Receive into stock**.

If something is missing, the page says *Still needed* and names it.

> **Type the cost.** With no cost typed, the goods are received at zero cost, and your margin and stock value will be wrong.

Goods that come on a purchase order are received on the web, so that the order is closed correctly.

## Stock adjustment

Use this when the count on the shelf is not what the system says.

1. Tap **Stock adjustment** and choose the item.
2. If the branch keeps the item in more than one place, choose the **Place**.
3. Enter how much to add or take away. The page shows **On hand now** and **After this change**.
4. Choose the **Reason**. Only the reasons you may use are listed.
5. Add a **Note** if it helps, and tap **Post adjustment**.

Damaged, expired, missing or other lost stock is entered on the web as a stock write-off, because it needs approval.

## Products

**Products** lists your items with unit, buying price, selling price and stock on hand. Search by name or code. Tap an item to see its details and its pack sizes. **Not priced** means the item has no selling price yet.

To change an item, open it and tap **Edit item**. You can change its name, department, supplier, cost price, selling price and VAT.

If your role allows it, **Branch menu** sets what this branch does:

- **Sold here:** switch it off if this branch does not sell the item.
- **Price here:** a price for this branch only. Leave it empty to use the company price.

**Deactivate item** stops an item from being sold. Its history is kept, and you can reactivate it.

## New item

1. Tap **New item** and type the **Item name**. Leave **Item code** empty to have it numbered for you.
2. Scan or type the **Barcode** if there is one.
3. Choose the unit it is counted in. Choose the **smallest** unit you ever sell, usually the piece.
4. Enter the **Selling price**, and say whether **VAT applies**.
5. If you want, choose the supplier, the cost price and the opening stock. Opening stock needs a supplier.
6. If you want, tap **Add a carton, box or outer** and say how many pieces are inside.
7. Tap **Create item**.

*Item created with gaps* means the item was saved but part of it was not, for example a pack size. The message says what is missing and where to add it.

## Pack sizes

A pack size tells the system how many pieces are in a carton, box or outer. Choose the item, tap **Add a carton, box or outer**, enter how many pieces are inside, and save.

A pack can have its own price. If you leave the price empty, it sells at the price of one piece times the number inside.

## New supplier

Enter the **Supplier name** and, if you have them, the phone, email, address and payment terms. Switch on **VAT registered** if they give VAT invoices, and type their tax identification number. Tap **Create supplier**.

---

# Reports

Open the **Reports** tab. A report you may not see is marked. Most reports let you choose the period: **Today**, **Yesterday**, **This week**, **Last 7 days**, **This month**, **Last month**, **This year** or **Custom**.

## Sales and money

| Report | What it answers |
|---|---|
| **Sales report** | What sold, how many, for how much, and the margin, item by item. Order it by **Most sold** or **Highest sales** |
| **Sales by branch** | Which branch sold what, side by side |
| **Sales breakdown** | The busy hours and days, what each cashier sold, and how customers paid |
| **Cash and bank** | What is in each cash box and bank account, by the books |

Good to know:

- Sales include VAT and are net of returns. Draft invoices are not counted.
- *Margin (partial)* means some items sold have no recorded cost. They are left out of the margin.
- In **Sales report** a restaurant can split food from drinks. Choose which categories are drinks once; the phone remembers it.
- Money in another currency is shown on its own and never added to shillings.

## Stock

| Report | What it answers |
|---|---|
| **Stock report** | What is on hand right now at the branch, and what is low or below zero |
| **Reorder list** | What to order, how much, from whom, and about what it will cost |
| **Expiring stock** | What has expired or will in the next 30, 60 or 90 days, soonest first |
| **Stock valuation** | What the stock is worth at cost and at the selling price |

An item appears in the **Reorder list** only if it has a reorder level, and in **Expiring stock** only if it was received with a lot number and an expiry date.

## Restaurants

A company with a restaurant also sees **Restaurant dashboard** (sales against the period before, tables open, bills waiting to be paid, busy hours, best sellers) and **Restaurant reports** (waiters, bills, pending bills, hours and payments).

## Send a report

Tap **Export and share** at the end of a report. Choose a PDF, a spreadsheet or plain text and send it by WhatsApp, e-mail or any other app on the phone. The file holds the same figures as the screen.

---

# Tills

Open **Operations › Tills**. The page lists the tills that are open now at your branch.

## X read

Tap an open till to take an **X read**. It shows the sales so far, how customers paid, and the cash the drawer should hold. It only looks at the till: the shift stays open.

> **Figures hidden?** Someone who may not confirm (reconcile) a till sees no takings until the till is settled. This is on purpose, so that the cash is counted without knowing the answer. The opening cash, the money paid out and the number of sales still show.

## Close a till

1. Open the till and tap **Close this till**.
2. Count the cash in the drawer, with the cash the day started with, and type it in **What you counted**.
3. Add a note if it helps, such as who counted.
4. Tap **Close till**, and confirm.

Closing ends the cashier's shift. A sale they try after this is refused until a new shift starts.

If you may reconcile, you can switch on **Reconcile now** to do both at once.

## Closed tills and reconciling

**Closed tills** lists the shifts that have ended. Those marked **Waiting to be reconciled** still need a manager.

Open one to see the **Z read**: what was expected in the drawer, what was counted, and whether it is **Balanced**, **Over** or **Short**. Tap **Reconcile** to accept the count. The difference is then posted to the books.

**Export and share** sends the X read or Z read as a PDF or spreadsheet.

---

# Your settings

The **You** tab holds your own settings.

## Security

| Setting | What it does |
|---|---|
| **Change app PIN** | Choose a new PIN. You enter the current one first |
| **Unlock with fingerprint** | Open the app with a fingerprint or your face. Android only |
| **Lock after** | How long the app waits before it locks: 1, 2, 5, 10 or 15 minutes |
| **Lock now** | Locks at once, so that you can hand the phone over safely |
| **Change password** | Changes your ERP password and signs out your other devices |
| **Sign out all devices** | For a lost phone or a password someone else knows |

> **Lost your phone?** Sign in on another phone or on the web and use **Sign out all devices**. A device that is open at that moment can keep working for up to 15 minutes. Change your password too, and tell your administrator.

## What you can do

This list shows what your role allows, such as **See sales reports** or **Adjust stock**. If something is missing that you need for your work, show this list to your administrator.

## Receipt printer

For people who sell from the phone. It chooses the Bluetooth receipt printer and the paper width. Printing works on Android only. On iPhone, share the receipt instead.

## About

Shows the server the phone is connected to and the app version. Your support contact may ask for both.

# When something goes wrong

| What you see | What to do |
|---|---|
| *That username or password is not right* | Type them again. Check for capital letters. After several wrong tries the account locks for a while |
| *This phone is not connected to a server yet* | Tap **Enter server address** and type the address from your administrator |
| The page does not load | Check the internet on the phone, then pull the page down to try again |
| *You do not have access to this* | Ask your administrator for the permission |
| Figures are lower than you expect | Look at the branch at the top and the period of the report |
| *The system is read-only until the subscription is paid* | You can look but not save. The subscription must be paid |
| A sale was not confirmed because the connection dropped | Tap **Try again**. The customer is never charged twice. See *Quick sale* |
