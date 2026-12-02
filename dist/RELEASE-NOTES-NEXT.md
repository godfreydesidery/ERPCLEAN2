This update brings everything added since 1.11.0: new stock count tools, a full report for
every till session, refunds by item at the till, selling while the internet is down, a menu
and prices per branch, and many smaller fixes. Most of it was asked for by shops using the
system every day.

**Please read "Before and after updating" at the end before you install it.**

### Stock counts

- **Find an item quickly while counting.** One search box finds an item on the count by its
  code, any of its barcodes, or its description. Scan a barcode and the cursor jumps straight to
  that item's "Counted qty", ready to type.
- **Items found on the shelf are counted, not lost.** If an item is on the shelf but not on the
  count sheet, search for it and tap **Add to count**. It is added as a new line (usually with a
  system quantity of 0) and counted like any other.
- **Blind counting.** Staff who count but do not post counts no longer see the system quantity,
  the variance or the cost - they count what is on the shelf. Whoever posts the count (a
  supervisor or accountant) still sees everything.
- **Count sheet and count report, in Excel or PDF.** Before posting, download a printable count
  sheet. After posting, download the **Stock Count Report**: every item with system quantity,
  counted quantity, variance, unit cost and variance value, a total, and the gains, losses and
  net - with who created and who posted the count.

### Till sessions and reports

- **Session Reports** (Point of Sale > Session Reports). Find any till session by date, till,
  status, session number or cashier, and see everything that happened in it: sales, discounts
  and VAT, payment types, cash, departments, categories, each cashier's or waiter's sales and
  bills, and every item sold - with PDF and Excel downloads. A session that is not yet
  reconciled is marked "provisional".
- **The Z-read shows the shift's sales** - a summary, categories, departments and sales per
  team member - after the cash figures it always showed.
- **Excel downloads now contain real numbers**, so amounts and quantities can be added up,
  sorted and filtered directly in Excel. Every report download benefits.
- **Item returns are deducted everywhere** - in the sales register, sales summary, profitability,
  Z-read and dashboards.
- **Sales report shows each item's category.**
- **Stock value at selling price** is shown beside the value at cost.

### At the till (OrbixPOS)

- **Refund by item.** Return one or more items from a sale instead of reversing the whole sale.
  The refund is exactly what the customer paid for those items (VAT included), stock goes back
  and the reports are corrected. Refunds are paid in cash from the drawer.
- **Pay one bill with several payment types** (for example part cash, part mobile money).
- **Session reports at the till:** anyone allowed to view sessions can look back over the last
  30 days of shifts,
  reprint a shift's Z-read (marked REPRINT) and print the items sold in a shift.
- **Keep selling when the internet is down** (optional, per till, off until a manager switches
  it on). Sales made offline are sent to the server automatically when the line comes back.
- **No more false "Your session ended" sign-outs** during a shift.
- **A shift time limit per company** - a number of hours, or no limit. Until you change it, the
  limit is the same as before.
- **A sales dashboard at the till**, even without opening a shift.
- **Add a new product from the till**, ready to sell straight away.
- **Android tills and Bluetooth printers** are supported, and the till fits phones and tablets.
- A till that was deactivated can be **reactivated**.

### Products, prices and branches

- **A menu and prices per branch.** Choose which items each branch sells and give a branch its
  own price for an item. Items with no branch choice keep selling everywhere, at the normal
  price, exactly as today - nothing changes until you set it.
- **Set branch menus and prices in bulk** with an Excel sheet, and **start a new branch from an
  existing one** (its menu, prices and kitchen routing).
- **New items can be limited to chosen branches** when they are created.
- **Stock / non-stock** can be switched on an item, and is refused while the item still has
  stock on hand.
- **Stock transfers** can carry an entered unit cost per line, for reference.

### OrbixHQ (the Kilimanjaro phone app)

- Close a till from the phone, create and edit items, see stock value at cost and at selling
  price, search items sold, sort sales, a "last month" view, and the Z-read sales sections.
  Install **Kilimanjaro 1.4.6** to get them. If the phone refuses to install it over the old
  app (the old app was signed differently), uninstall the old app once, install 1.4.6, and enter
  the server address again.

### Restaurants

- Table orders, kitchen and bar slips, bills, waiters (with PIN sign-in), split bills and
  restaurant reports were added for restaurant customers. Nothing changes for a shop that does
  not use them; they stay out of the way.

### Before and after updating

#### Before you update

- **The update changes the database (11 small changes).** They were tried on a copy of this
  system's own data from 2 December 2026: they take about two seconds and the system started
  normally with no warnings. The update takes a backup first, as always, and stops if the
  backup fails. Keep that backup until you have checked the system after the update.
- **Update OrbixPOS on every till to 1.15.0+38 on the same day, after the server** (Windows:
  OrbixPOS-1.15.0+38-windows.zip; Android: OrbixPOS-1.15.0+38-android.apk). The new till
  features need this server, and older tills have not been tested against it.

#### After you update

- **Refresh the browser** (Ctrl+F5) on every computer so it loads the new screens.
- **Check the till sessions:** open Point of Sale > Session Reports, open yesterday's session
  and check its sales match the Z-read you printed.
- **Stock counts:** staff who should count without seeing the system quantity need the
  permissions to view and create stock counts, but not to post them. Give the post permission
  to supervisors only.
- **Offline selling** is off on every till. A manager can switch it on per till under
  Point of Sale > POS Tills if wanted.
- **Report downloads:** Excel files now hold numbers instead of text. Spreadsheets you built on
  top of old downloads may need their formulas checked once.
