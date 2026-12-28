"""Builds ../UAT-Checklist-1.16.0.xlsx: the release checklist for ERP 1.16, till 1.18.1 and OrbixHQ 1.8.0,
with a sheet for the update to 1.17.0.

    python docs/testing/UAT/source/build_checklist_1_16.py      (needs openpyxl)

Each case: (what to test, steps, what should happen, who, must pass?)
"""
import os
from openpyxl import Workbook
from openpyxl.formatting.rule import CellIsRule
from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
from openpyxl.utils import get_column_letter
from openpyxl.worksheet.datavalidation import DataValidation

UAT = 'https://erp-uat.orbixsystems.app'
Y, N = 'Yes', ''

SHEETS = [
 ('1 Start', 'S', 'Do these first. Do not make a test sale until every line here passes.', [
  ('Web opens', f'Open {UAT} and sign in.', 'The home page opens. Your name and branch are right.', 'Everyone', Y),
  ('Till version', 'Install the UAT till build. Look at the bottom of the sign-in screen.', 'It says 1.18.1+44, or the newer number you were given. Nothing had to be uninstalled.', 'Till tester', Y),
  ('Till server address', 'On the sign-in screen, tap the version text at the bottom seven times. Server setup opens.', f'The server is {UAT}. If it is anything else, change it and save before you go on.', 'Till tester', Y),
  ('OrbixHQ version', 'Install the UAT OrbixHQ app and sign in. Look at Version in the app.', 'It says 1.8.0, or the newer number you were given.', 'Phone tester', Y),
  ('OrbixHQ server address', 'On the sign-in screen, tap the text at the bottom seven times. The server address opens.', f'The server is {UAT}.', 'Phone tester', Y),
  ('Test users', 'Sign in once as each test user: cashier, manager of one branch, administrator, waiter, dispenser, pharmacist.', 'Each one can sign in. Do not use the root user for testing: it is allowed everything and hides mistakes.', 'Test lead', Y),
 ]),
 ('2 Till selling', 'T', 'Windows till. Repeat the lines marked Yes on the Android till.', [
  ('Open a shift', 'Sign in as cashier, choose the till, enter the opening float, press Open session.', 'The selling screen opens.', 'Cashier', Y),
  ('Cash sale', 'Add 3 items, press PAY, enter more cash than the total, press Complete sale.', 'The change is right. The receipt shows the items, total, cash given and change.', 'Cashier', Y),
  ('Mobile money and card', 'Make one sale paid by mobile money and one by card. Enter a reference.', 'Both sales finish. The reference is kept with the sale.', 'Cashier', Y),
  ('Two kinds of payment', 'Pay one sale partly in cash and partly by mobile money. Use the Exact button for the last part.', 'Exact fills in only what is left to pay. The two amounts add up to the total.', 'Cashier', Y),
  ('Hold and recall', 'Add items, press Hold, make another sale, then Recall the first one.', 'The held sale comes back with the same items and prices.', 'Cashier', N),
  ('Wrong quantities', 'Try to sell half of an item that is sold by the piece. Try a very large quantity.', 'Both are refused with a clear message.', 'Cashier', N),
  ('Sell by money amount', 'Choose goods sold by weight, for example sugar. Press Amount and enter 2,000.', 'The till works out the quantity. The line is 2,000.', 'Cashier', Y),
  ('Colour or size', 'Sell a product that has variants (web: Products > Variants).', 'The till asks which colour or size. The receipt shows the one chosen.', 'Cashier', N),
  ('IMEI / serial number', 'Sell a phone that is tracked by IMEI. Then try to sell the same IMEI again.', 'The till asks for the IMEI. The second sale of the same IMEI is refused.', 'Cashier', N),
  ('Discount above the limit', 'Set a limit in Sales Settings > Discounts above a limit, with approval. As cashier, give a bigger discount.', 'The till asks for a manager. With the manager\'s sign-in the discount is given.', 'Cashier + manager', Y),
  ('Sale on account', 'Sell to a credit customer and choose On account. Then try to go over the credit limit.', 'The balance and limit show. Going over the limit needs a manager.', 'Cashier + manager', Y),
  ('Customer pays a debt', 'Menu > Customer account. Take a payment from that customer.', 'The balance goes down. A payment receipt prints.', 'Cashier', N),
  ('Return an item', 'Open a receipt, press Return items, return 1 of 3, enter a reason.', 'Only that item is refunded. Stock goes up by 1. You cannot return more than was sold.', 'Cashier + manager', Y),
  ('Damaged goods', 'Return an item and mark it Damaged.', 'The refund is made, and the item does not go back into stock for sale.', 'Cashier + manager', N),
  ('Exchange', 'Put a new item in the basket, open the old receipt, choose Exchange for the basket.', 'The till shows only the difference to pay or to give back.', 'Cashier + manager', N),
  ('Reprint', 'Print an old receipt again.', 'It is marked COPY.', 'Cashier', N),
  ('Network drops during a sale', 'Turn the network off, press Complete sale, turn it on, press it again. Then look in web: Sales > Invoices.', 'The till explains the problem. The sale is there once, not twice.', 'Cashier', Y),
  ('Swahili', 'Set the screen and the receipt to Swahili, then make a sale.', 'Screens and receipt are in clear Swahili. No text is cut off.', 'Cashier', N),
 ]),
 ('3 Till cash', 'C', 'Money in the drawer must always match what the system expects.', [
  ('Safe drop', 'Menu > Safe drop. Move 50,000 from the drawer to the safe.', 'A slip prints. The expected cash goes down by 50,000.', 'Cashier + manager', Y),
  ('Add float', 'Menu > Add float. Add 20,000.', 'The expected cash goes up by 20,000.', 'Cashier + manager', N),
  ('Cash payout or expense', 'Take money out with Cash payout or Till expense. Enter a reason.', 'The expected cash goes down. The payout shows on the X-read.', 'Cashier + manager', Y),
  ('X-read', 'Print an X-read in the middle of the shift.', 'The figures match the sales so far. The shift stays open.', 'Cashier', Y),
  ('Close with the right cash', 'Count the drawer, enter the exact amount, close the shift, print the Z-read.', 'Difference is 0. Opening float + cash sales + float added - refunds - payouts - safe drops = expected cash.', 'Cashier + manager', Y),
  ('Close with cash missing', 'In another shift, enter 5,000 less than expected.', 'A reason is asked for (if above the amount allowed in Sales Settings). The shortage shows on the Z-read.', 'Cashier + manager', Y),
  ('Count notes and coins', 'Switch on Sales Settings > Count notes and coins when closing a shift. Close a shift.', 'The till asks how many of each note and coin, and adds them up correctly.', 'Cashier', N),
  ('Someone else confirms', 'With "Let cashiers confirm their own shift" off, try to confirm the shift as the same cashier.', 'It is refused. Another allowed person can confirm it.', 'Cashier + manager', Y),
  ('Take cash to the bank', 'Web: Bank Deposits > New deposit. Enter the slip number and the shifts.', 'The deposit is saved. The bank account goes up and the cash account goes down by the same amount.', 'Accountant', N),
 ]),
 ('4 Equipment', 'E', 'These could not be tested before UAT, so test them with special care. Write the make and model in Notes.', [
  ('Receipt printer, Windows', 'Print a sale, a return and a Z-read.', 'Nothing is cut off. Columns line up. The paper cuts in the right place.', 'Till tester', Y),
  ('Receipt printer, Android', 'Print over Bluetooth from the Android till. Switch the printer off and on, and print again.', 'It prints both times without setting up again.', 'Till tester', Y),
  ('Cash drawer', 'Switch on "Open cash drawer after printing". Make a cash sale.', 'The drawer opens once.', 'Till tester', Y),
  ('Barcode scanner', 'Scan 20 different items quickly, one after another.', 'All 20 are on the bill, none missing and none twice.', 'Till tester', Y),
  ('Scale label', 'Scan a label printed by the shop scale, with the price in the barcode.', 'The item is found and the price is exactly the price on the label.', 'Till tester', N),
  ('Customer display', 'Server setup > Customer display > Test display. Then make a sale.', 'The customer sees each item, the total and the change.', 'Till tester', N),
  ('Kitchen and bar printers', 'Send an order with food and drinks.', 'Food prints in the kitchen, drinks at the bar, each one time only.', 'Till tester', Y),
  ('Small screens', 'Use the till on the smallest phone or tablet you have.', 'All number keys and the PAY button can be seen and pressed.', 'Till tester', Y),
 ]),
 ('5 Points and offers', 'P', 'Switch on in web: Sales > Points and Vouchers, and Sales Settings > Offers. Use: 1 point for each 1,000 spent, 1 point is worth 10, fewest points to use 100.', [
  ('Switched off', 'Before switching anything on, make a sale.', 'The till does not offer points or vouchers. Everything works as before.', 'Cashier', Y),
  ('Earn points', 'Choose a named customer. Sell for 25,000 cash.', 'The receipt shows 25 points earned and the new balance.', 'Cashier', Y),
  ('Pay with points', 'Same customer with at least 200 points. Sell for 10,000, use 200 points, pay the rest in cash.', '2,000 is paid by points and 8,000 in cash. The sale earns 8 points, not 10.', 'Cashier', Y),
  ('Too many points', 'Try to use more points than the customer has.', 'It is refused.', 'Cashier', Y),
  ('Sell a voucher', 'Menu > Sell a gift voucher, 20,000 in cash.', 'A code prints. The code is shown only once.', 'Cashier', Y),
  ('Pay with a voucher', 'Sell for 15,000 and pay with the voucher. Then use the same voucher again.', '5,000 is left after the first sale. It cannot pay more than is left on it.', 'Cashier', Y),
  ('Wrong voucher code', 'Type a code that does not exist.', 'It is refused, and the sale is still open.', 'Cashier', N),
  ('Return after a voucher sale', 'Return an item that was paid with a voucher.', 'The till says there is no cash to give back. The money goes back on the voucher.', 'Cashier + manager', Y),
  ('Offer', 'Web: Sales > Offers > New offer. Make one for today on one item. Sell that item.', 'The offer price is used and shows on the receipt. Other items keep their price.', 'Manager, cashier', Y),
  ('Two offers on one item', 'Make a second offer on the same item.', 'Only one offer is used: the one that is cheaper for the customer.', 'Manager, cashier', N),
  ('Offer dates', 'Change the offer so it ended yesterday. Sell the item.', 'The normal price is used.', 'Manager, cashier', N),
  ('Offers Report', 'Web: Accounting > Offers Report.', 'It shows the offer sales you made and the money given away.', 'Manager', N),
 ]),
 ('6 Stock and batches', 'B', 'Use one product with batches and expiry dates.', [
  ('Receive a batch', 'Web: Goods Receipts. Receive 20 with a batch number and an expiry date.', 'Stock goes up by 20. Stock Batches shows the batch and its date.', 'Store keeper', Y),
  ('First to expire goes first', 'With two batches in stock, sell 1 at the till without choosing a batch.', 'It comes from the batch that expires first. The batch is on the receipt.', 'Cashier', Y),
  ('Expired stock, approval', 'Sales Settings > Expired stock = "Sell only with approval". Sell from an expired batch.', 'The till asks for a manager before it can be sold.', 'Cashier + manager', Y),
  ('Expired stock, not allowed', 'Set it to "Not allowed" and try again.', 'The sale is refused.', 'Cashier', Y),
  ('Expiring soon', 'Set "Warn when stock expires within (days)" and open Stock Batches.', 'The right batches are counted under Near expiry and Expired.', 'Store keeper', N),
  ('Write off stock', 'Web: Stock Write-offs > New write off. Write off 2 damaged items and get it approved.', 'Stock goes down only after approval, by exactly 2.', 'Store keeper, manager', Y),
  ('Stock count', 'Make a stock count with one item 3 less than the system. Post it.', 'Stock becomes the counted quantity. The difference shows in the count report.', 'Store keeper, manager', Y),
  ('Move stock between branches', 'Web: Stock Transfers. Send 5 from one branch, receive them in the other.', 'One branch goes down by 5, the other goes up by 5.', 'Store keepers', Y),
  ('Shelf labels', 'Web: Products > Print Labels. Print a page.', 'The price and barcode are right. The barcode scans at the till.', 'Store keeper', N),
 ]),
 ('7 Restaurant', 'R', 'Set up first in web: Restaurant Setup (tables, stations, service charge, delivery fee, riders).', [
  ('Table order', 'As waiter, open a table, add food and drinks, send. Add one more item and send again.', 'Only the new item prints the second time.', 'Waiter', Y),
  ('Kitchen screen', 'Web: Kitchen Display. Press Done on an item.', 'It leaves the kitchen screen.', 'Cook', N),
  ('Bill and payment', 'Print the bill, then take the payment.', 'The bill says it is not a receipt. After payment the table is free.', 'Waiter, cashier', Y),
  ('Split the bill', 'Split a bill between 2 people. They pay in different ways.', 'The two parts add up to the whole bill.', 'Cashier', Y),
  ('Service charge', 'Set 10% in Restaurant Setup. Bill 20,000. Then remove it from another bill.', 'The charge is on the bill. Removing it needs a manager.', 'Cashier + manager', Y),
  ('Tips', 'Take a tip with the payment. Later use Pay waiter\'s tips.', 'The tip is not counted as a sale. You cannot pay out more than the waiter is owed.', 'Cashier + manager', Y),
  ('Sold out', 'Mark a dish as sold out today. Try to order it on another till.', 'It cannot be ordered. When you put it back, it can.', 'Manager, waiter', Y),
  ('Book a table', 'Make a booking with a deposit of 20,000. When the guests come, seat them, serve and take the payment.', 'The deposit is taken off the bill. It is counted once, not twice.', 'Cashier', Y),
  ('Cancel a booking', 'Cancel a booking that has a deposit, and give the deposit back.', 'The cash expected in the drawer goes down by the deposit.', 'Cashier + manager', N),
  ('Same table, same time', 'Try to book a table that is already booked for that time.', 'It is refused with a clear message.', 'Cashier', N),
  ('Delivery', 'Make a delivery order, choose a rider, send it out, mark it Delivered. The rider then pays.', 'The delivery fee is on the bill. The rider owes nothing after paying.', 'Cashier', Y),
  ('Waste and staff meals', 'Web: Waste and Staff Meals. Record 1 dish thrown away.', 'Stock changes only after a manager approves.', 'Cook, manager', N),
  ('Restaurant reports', 'Web: Restaurant Dashboard, and Tips, Food Cost and Bookings.', 'Sales, tips and bookings match what you entered today.', 'Manager', Y),
 ]),
 ('8 Pharmacy', 'M', 'Use made-up patients only. Switch on in Sales Settings > Pharmacy. The pharmacist should check that these rules match the law.', [
  ('Switched off', 'With "No check", sell a prescription medicine.', 'It sells as before.', 'Cashier', Y),
  ('Set the medicine class', 'As pharmacist, open a product and set its class: general, prescription or controlled.', 'It is saved. A cashier cannot change it.', 'Pharmacist', Y),
  ('Prescription needed', 'Set "Require a prescription". Sell a prescription medicine without one.', 'It is refused.', 'Dispenser', Y),
  ('Part of a prescription', 'Record a prescription for 21 capsules. Sell 10, then try to sell 12.', '10 is allowed. 12 is refused, because 11 are left.', 'Dispenser', Y),
  ('Same medicine, other brand', 'Search by the name of the ingredient, for example amoxicillin.', 'The till shows other brands with the same ingredient and their stock.', 'Dispenser', N),
  ('Pharmacist allows it', 'Sell without a prescription, with a reason and the pharmacist\'s sign-in.', 'It is allowed, and it is listed in web: Pharmacy > Sales to Check.', 'Dispenser + pharmacist', Y),
  ('Controlled medicine', 'Sell a controlled medicine without a prescription, even as the pharmacist.', 'It is always refused.', 'Pharmacist', Y),
  ('Two people', 'Switch on "Two people for every controlled medicine sale". Sell one with a prescription.', 'A second person must sign in. The same person cannot sign twice.', 'Dispenser + pharmacist', Y),
  ('Controlled Register', 'Web: Pharmacy > Controlled Register.', 'Each sale is there with patient, prescriber and both people. The balance matches the shelf.', 'Pharmacist', Y),
  ('Patient privacy', 'Sign in as a normal cashier.', 'The cashier cannot open Patients or Prescriptions.', 'Cashier', Y),
 ]),
 ('9 Dashboard and rights', 'D', 'Some users saw an empty dashboard before. This is where that fix is tested.', [
  ('Manager of one branch', 'Sign in as a manager with a role in one branch only. Open Analytics > Dashboard.', 'Sales and stock of that branch show. A note says company-wide figures are not shown.', 'Branch manager', Y),
  ('Only their branch', 'Compare those sales with the Sales Summary for the same branch and dates.', 'The figures are the same. No other branch is included.', 'Branch manager', Y),
  ('Administrator', 'Sign in as an administrator of the whole company. Open the dashboard.', 'Finance, cash, working capital and profit show.', 'Administrator', Y),
  ('Export', 'Download the dashboard as PDF and Excel, as both users.', 'The files show the same figures as the screen.', 'Both', N),
  ('Cashier rights', 'Sign in to the web as a cashier. Try to open Users, Trial Balance and Payroll.', 'The cashier cannot open them.', 'Cashier', Y),
  ('Sales agent', 'As cashier, web: Point of Sale. Choose an agent and make a sale.', 'The agent list opens. The sale is saved with that agent.', 'Cashier', N),
  ('Conflicting Duties', 'Web: Administration > Conflicting Duties.', 'The page lists people who can do both halves of a job, such as entering and paying a bill.', 'Administrator', N),
 ]),
 ('10 Buying and accounts', 'A', 'The accountant should do these after the other testers have entered sales.', [
  ('Buy stock', 'Make a purchase order, receive the goods, enter the supplier bill, record the payment.', 'Stock goes up. The supplier balance goes up with the bill and back down with the payment.', 'Buyer, accountant', Y),
  ('Payment needs a second person', 'Set an approval policy for supplier payments. Record a payment above the limit.', 'It waits under Approvals > Waiting to Post. The person who entered it cannot approve it.', 'Accountant, manager', Y),
  ('Invoice for a business', 'Make an invoice for a customer with a TIN. Print it.', 'The buyer\'s name and TIN are on the printed invoice.', 'Accountant', Y),
  ('VAT', 'Check one sale with VAT, one exempt sale and one return.', 'The VAT is right on the receipt and on the VAT return.', 'Accountant', Y),
  ('Trial Balance', 'Web: Accounting > Trial Balance.', 'It says Balanced.', 'Accountant', Y),
  ('Reports agree', 'Compare the profit in the Income Statement with the Balance Sheet for the same period.', 'Both reports agree. The Balance Sheet balances.', 'Accountant', Y),
  ('Sales agree', 'Compare today\'s total in Sales Summary, Payment Summary and the Z-reads.', 'All three agree, after taking off returns.', 'Accountant', Y),
  ('Posting Exceptions', 'Web: Accounting > Posting Exceptions.', 'There are no new errors from today\'s tests.', 'Accountant', Y),
  ('Payroll', 'Run payroll for 2 test employees.', 'Tax, NSSF and net pay are what the accountant works out by hand.', 'Accountant', N),
 ]),
 ('11 OrbixHQ phone app', 'H', 'Android phone. Test on mobile data as well as on Wi-Fi.', [
  ('Dashboard', 'Sign in as the owner. Compare today\'s sales with the web dashboard.', 'The figures are the same.', 'Owner', Y),
  ('Change branch', 'Change to another branch, then to all branches.', 'The figures change to match.', 'Owner', Y),
  ('Quick sale', 'Operations > Quick sale. Sell 2 items.', 'The sale is saved. It shows on the web once.', 'Seller', Y),
  ('Receive goods', 'Operations > Receive goods. Receive 5 of an item.', 'Stock goes up by 5.', 'Store keeper', Y),
  ('Stock adjustment', 'Correct the quantity of an item.', 'Only the reasons this user may use are offered. Stock is right after.', 'Store keeper', N),
  ('Find a phone by IMEI', 'Find IMEI / serial number. Enter one you sold.', 'It shows the item and its sale.', 'Seller', N),
  ('Close a till', 'Tills. Take an X read, then close a till.', 'The figures match the till.', 'Manager', N),
  ('App PIN', 'Protect the app with a PIN. Leave it until it locks.', 'It asks for the PIN. A wrong PIN does not open it.', 'Owner', Y),
  ('No internet', 'Turn off the internet and open a page.', 'A clear message shows. The app does not crash.', 'Owner', N),
 ]),
 ('12 Next update', 'U', 'Do this sheet only after ERP 1.17.0 is on UAT, with till 1.18.4+47 and OrbixHQ 1.9.0. Update all three together.', [
  ('Phone charges the offer price', 'Make an offer on one item. Sell 2 of it on the till, and 2 in Quick sale on the phone.', 'Both charge the same total. The phone shows the offer, what it saves, and names it on the receipt.', 'Cashier, seller', Y),
  ('Quantity price on the phone', 'Web: Pricing > Price Tiers. Give a lower price from 10 pieces. In Quick sale, sell 9, then 10.', '9 are at the normal price. 10 are at the lower price, marked Quantity price.', 'Seller', Y),
  ('Offer ends during a sale', 'Fill a basket on the phone with an offer item. End the offer on the web. Then complete the sale on the phone.', 'The phone says the price has changed and shows the new total. Nothing is charged until you press Charge again.', 'Seller, manager', Y),
  ('Offers off', 'Switch offers off in Sales Settings. Close and open the phone app, then sell.', 'The normal price is charged. Nothing about offers shows.', 'Seller', Y),
  ('Colours and sizes on the phone', 'In Quick sale, search an item that has variants and tap it. Then scan the barcode of one variant.', 'The search shows one row and asks which one, with price and stock. The scan adds that variant directly.', 'Seller', N),
  ('Prescription on the phone', 'With "Require a prescription" on, put a prescription medicine in the phone basket and press Charge.', 'The phone says to sell it at the till, before it asks for payment.', 'Dispenser', N),
  ('Points and vouchers on the phone', 'With points and vouchers on, open the payment box in Quick sale.', 'It says to use the till for points or a gift voucher.', 'Seller', N),
  ('Counting blind', 'As a cashier who may not confirm shifts, take an X-read and close a shift. Look at the till, the web Session report and the phone.', 'Sales totals and payments are hidden and marked as hidden. The float, payouts and number of sales show.', 'Cashier', Y),
  ('Counting blind, manager', 'Open the same shift as a manager who may confirm it.', 'All the figures show.', 'Manager', Y),
  ('Item kept in two places', 'Phone: Stock adjustment. Choose an item the branch keeps in two places.', 'The phone asks which place. Only that place changes.', 'Store keeper', Y),
  ('Approval roles', 'Web: Approvals > Policies. Make a policy and choose who approves each step.', 'Roles are chosen from a list by name. No code has to be typed.', 'Administrator', N),
  ('Submit for approval', 'Open a draft sales order, first with order approval off, then with it on.', 'Submit for Approval shows only when approval is on.', 'Sales manager', N),
  ('Find an account', 'Web: chart of accounts. Search by a name and by a code that is not on the first page.', 'The account is found both times.', 'Accountant', Y),
  ('Add a posting account', 'Web: posting accounts. Press Add Posting Account, choose a use that has no account yet, choose the account and save.', 'It is saved and shows in the list.', 'Accountant', N),
  ('Journal texts', 'Make a sale, a supplier return and a journal reversal. Open their journals.', 'The text names the document, for example Sale SI-..., and no long code of letters and numbers.', 'Accountant', N),
  ('Lists a user may not read', 'As a user with few rights, open Sales Summary and look at the filters.', 'A filter whose list is closed to this user says so. The report still opens.', 'Branch manager', N),
  ('Dates and money', 'Open 5 lists you use every day, on a computer and on a phone.', 'Dates stay on one line. Money has commas. Nothing runs off the page.', 'Everyone', N),
  ('Mobile money without a number', 'On the till, pay a sale by mobile money and press Not available. Then take a debt payment by mobile money without a number.', 'The sale finishes and its reference is NA. The debt payment is refused until a number is typed.', 'Cashier', Y),
  ('One point', 'On the till, choose a customer who has exactly 1 point.', 'It says 1 point, not 1 points.', 'Cashier', N),
 ]),
]

NAVY, GREY, LIGHT = '12263F', 'D0D7E2', 'EEF3FA'
thin = Side(style='thin', color=GREY)
BOX = Border(left=thin, right=thin, top=thin, bottom=thin)
WRAP = Alignment(wrap_text=True, vertical='top')
MID = Alignment(horizontal='center', vertical='top', wrap_text=True)
RESULTS = ('Pass', 'Fail', 'Blocked', 'Not needed')
COLOURS = {'Pass': 'C6EFCE', 'Fail': 'FFC7CE', 'Blocked': 'FFEB9C', 'Not needed': 'E7E6E6'}


def fill(c):
    return PatternFill('solid', start_color=c, end_color=c)


def head(ws, row, names, widths):
    for i, (n, w) in enumerate(zip(names, widths), 1):
        c = ws.cell(row, i, n)
        c.font, c.fill, c.border = Font(bold=True, color='FFFFFF'), fill(NAVY), BOX
        c.alignment = Alignment(wrap_text=True, vertical='center')
        ws.column_dimensions[get_column_letter(i)].width = w
    ws.row_dimensions[row].height = 32


def title(ws, text, note=None):
    ws['A1'] = text
    ws['A1'].font = Font(bold=True, size=15, color=NAVY)
    if note:
        ws['A2'] = note
        ws['A2'].alignment = WRAP
        ws['A2'].font = Font(italic=True, color='444444')


def paper(ws, repeat):
    ws.page_setup.orientation, ws.page_setup.paperSize = 'landscape', 9
    ws.page_setup.fitToWidth, ws.page_setup.fitToHeight = 1, 0
    ws.sheet_properties.pageSetUpPr.fitToPage = True
    ws.print_title_rows = repeat
    ws.oddFooter.center.text = '&A   page &P of &N'


def choice(ws, cells, values):
    d = DataValidation(type='list', formula1='"%s"' % ','.join(values), allow_blank=True)
    d.error, d.errorTitle, d.showErrorMessage = 'Choose one from the list.', 'Not in the list', True
    ws.add_data_validation(d)
    d.add(cells)


wb = Workbook()
ws = wb.active
ws.title = 'Read first'
title(ws, 'UAT checklist: ERP 1.16 and the update after it')
ws.column_dimensions['A'].width, ws.column_dimensions['B'].width = 24, 105
rows = [
 ('What you are testing', f'ERP 1.16.1 at {UAT}, Orbix POS till 1.18.1+44 (Windows and Android), and OrbixHQ 1.8.0 (Android). Sheet 12 is for ERP 1.17.0, till 1.18.4+47 and OrbixHQ 1.9.0: start it when the test lead says that update is on UAT.'),
 ('Why', 'Clients get this version only after UAT passes. Try to break it: a problem found here is one a shop never sees.'),
 ('CHECK THE SERVER FIRST', f'A till or phone that was set up before keeps its OLD server after the update. That can be a real shop. Before any test sale, make sure the server is {UAT} (see sheet 1 Start).'),
 ('Test data only', 'Use made-up customers and patients. If something sends a message, use your own phone number or email. Never type a real patient\'s details.'),
 ('How to fill it in', 'Do sheet 1 first, then your own sheet. Follow the steps and compare with "What should happen". Choose a Result, and write your name and the date.'),
 ('Result', 'Pass: it did what it should.   Fail: it did something else.   Blocked: you could not test it, say why.   Not needed: your shop type does not use it.'),
 ('When something fails', 'Write what happened in Notes, and add a line in the Problems sheet: the steps, the receipt or invoice number, the time, and a photo or screenshot.'),
 ('Also try', 'Things a busy shop really does: two people at the same time, pressing a button twice, a slow network, closing the app in the middle of a sale.'),
 ('Not in this round', 'Selling while offline, because it is switched off for all clients. The iPhone web app, because it has no UAT address yet.'),
 ('Ready for clients when', 'Every line marked "Must pass" has Pass (or Not needed), and no Critical or High problem is open. See the Summary sheet.'),
 ('The full test plan', 'ERP-UAT-Test-Plan.xlsx has 696 older cases for every module. Use it for the parts this checklist does not cover.'),
]
for i, (a, b) in enumerate(rows, 3):
    for col, v in ((1, a), (2, b)):
        c = ws.cell(i, col, v)
        c.alignment, c.border = WRAP, BOX
    ws.cell(i, 1).font = Font(bold=True)
    ws.cell(i, 1).fill = fill(LIGHT)
    ws.row_dimensions[i].height = 34
for col in (1, 2):
    ws.cell(5, col).fill = fill('FFC7CE')
    ws.cell(5, col).font = Font(bold=True, color='9C0006')
paper(ws, '1:1')

sm = wb.create_sheet('Summary')
title(sm, 'Summary', 'This fills itself in from the other sheets.')
sm.merge_cells('A2:I2')
head(sm, 4, ['Part', 'Checks', 'Pass', 'Fail', 'Blocked', 'Not needed', 'Not done yet', 'Must pass', 'Must pass, still open'], [30, 10, 10, 10, 10, 12, 14, 12, 16])

NAMES = ['No.', 'What to test', 'Steps', 'What should happen', 'Who', 'Must pass', 'Result', 'Notes (what happened)', 'Tester', 'Date']
WIDTHS = [7, 24, 48, 48, 17, 8, 12, 36, 16, 12]
r = 5
for name, code, note, cases in SHEETS:
    ws = wb.create_sheet(name)
    title(ws, name, note)
    ws.merge_cells('A2:J2')
    ws.row_dimensions[2].height = 32
    head(ws, 3, NAMES, WIDTHS)
    for i, (what, steps, should, who, must) in enumerate(cases, 1):
        row = 3 + i
        for col, v in enumerate([f'{code}{i}', what, steps, should, who, must, None, None, None, None], 1):
            c = ws.cell(row, col, v)
            c.border, c.alignment = BOX, MID if col in (1, 6, 7) else WRAP
        ws.cell(row, 2).font = Font(bold=True)
        ws.cell(row, 10).number_format = 'dd mmm yyyy'
        ws.row_dimensions[row].height = 15.5 * max(2, -(-len(steps) // 46), -(-len(should) // 46), -(-len(what) // 21)) + 4
    last = 3 + len(cases)
    choice(ws, f'G4:G{last}', RESULTS)
    for k, colour in COLOURS.items():
        ws.conditional_formatting.add(f'G4:G{last}', CellIsRule(operator='equal', formula=[f'"{k}"'], fill=fill(colour)))
    ws.freeze_panes, ws.auto_filter.ref = 'C4', f'A3:J{last}'
    paper(ws, '3:3')
    g, f = f"'{name}'!$G$4:$G${last}", f"'{name}'!$F$4:$F${last}"
    vals = [name, f"=COUNTA('{name}'!$A$4:$A${last})"] + [f'=COUNTIF({g},"{k}")' for k in RESULTS]
    vals += [f'=B{r}-SUM(C{r}:F{r})', f'=COUNTIF({f},"Yes")', f'=H{r}-COUNTIFS({f},"Yes",{g},"Pass")-COUNTIFS({f},"Yes",{g},"Not needed")']
    for col, v in enumerate(vals, 1):
        sm.cell(r, col, v).border = BOX
    r += 1
for col in range(1, 10):
    L = get_column_letter(col)
    c = sm.cell(r, col, 'Total' if col == 1 else f'=SUM({L}5:{L}{r - 1})')
    c.font, c.fill, c.border = Font(bold=True), fill(LIGHT), BOX

pb = wb.create_sheet('Problems')
title(pb, 'Problems found', 'One line for each problem. Critical: wrong money or stock, lost sale, or cannot sell.  High: an important job cannot be done.  Medium: there is another way.  Low: wording or looks.')
pb.merge_cells('A2:J2')
pb.row_dimensions[2].height = 32
head(pb, 3, ['No.', 'Check no.', 'What happened', 'Steps to see it again', 'Receipt or invoice no.', 'How serious', 'Found by', 'Date and time', 'Status', 'Answer from the developers'], [6, 10, 44, 44, 18, 12, 16, 18, 14, 36])
for i in range(1, 61):
    for col in range(1, 11):
        c = pb.cell(3 + i, col, i if col == 1 else None)
        c.border, c.alignment = BOX, WRAP
choice(pb, 'F4:F63', ('Critical', 'High', 'Medium', 'Low'))
choice(pb, 'I4:I63', ('Open', 'Fixed', 'Tested again', 'Closed'))
pb.freeze_panes = 'C4'
paper(pb, '3:3')

R = r + 2
sm.cell(R, 1, 'Critical or High problems not closed')
sm.cell(R, 2, '=COUNTIFS(Problems!$F$4:$F$63,"Critical",Problems!$I$4:$I$63,"<>Closed")+COUNTIFS(Problems!$F$4:$F$63,"High",Problems!$I$4:$I$63,"<>Closed")')
sm.cell(R + 1, 1, 'Ready for clients?')
sm.cell(R + 1, 2, f'=IF(AND(I{r}=0,B{R}=0),"YES","NOT YET")')
for x in (R, R + 1):
    sm.cell(x, 1).font = sm.cell(x, 2).font = Font(bold=True, size=12)
    sm.cell(x, 1).alignment = WRAP
sm.row_dimensions[R].height = 34
sm.conditional_formatting.add(f'B{R + 1}', CellIsRule(operator='equal', formula=['"YES"'], fill=fill('C6EFCE')))
sm.conditional_formatting.add(f'B{R + 1}', CellIsRule(operator='equal', formula=['"NOT YET"'], fill=fill('FFC7CE')))
for k, who in enumerate(('Tested by (name, date)', 'Approved by (name, date)')):
    sm.cell(R + 3 + k, 1, who).font = Font(bold=True)
    sm.merge_cells(start_row=R + 3 + k, start_column=2, end_row=R + 3 + k, end_column=6)
    for col in range(1, 7):
        sm.cell(R + 3 + k, col).border = BOX
    sm.row_dimensions[R + 3 + k].height = 26
paper(sm, '4:4')

out = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'UAT-Checklist-1.16.0.xlsx')
wb.save(out)
print(os.path.abspath(out), sum(len(s[3]) for s in SHEETS), 'checks,', sum(c[4] == Y for s in SHEETS for c in s[3]), 'must pass')
