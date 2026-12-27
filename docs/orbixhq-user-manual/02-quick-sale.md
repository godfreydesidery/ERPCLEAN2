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
