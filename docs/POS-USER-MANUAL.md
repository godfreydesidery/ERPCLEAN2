# OrbixPOS — User Manual

_ERPCLEAN2 — modular-monolith ERP (Spring Boot + Angular + PostgreSQL). Generated from the live codebase + the verified test-case suite._

## Contents

1. [Getting Started](#getting-started)
    - [What OrbixPOS Is](#what-orbixpos-is)
    - [Installing OrbixPOS on a Windows Till](#installing-orbixpos-on-a-windows-till)
    - [Installing OrbixPOS on an Android Device](#installing-orbixpos-on-an-android-device)
    - [Trusting Your Server's Certificate (https only)](#trusting-your-servers-certificate-https-only)
    - [First-Run Setup — Pointing the Till at Your Server and Printer](#first-run-setup--pointing-the-till-at-your-server-and-printer)
    - [Signing In](#signing-in)
    - [The Screen Layout](#the-screen-layout)
    - [The Three Business Modes](#the-three-business-modes)
    - [Signing Out](#signing-out)
    - [Where to Go Next](#where-to-go-next)
2. [Starting and Ending a Shift](#starting-and-ending-a-shift)
    - [What a till and a cash session are](#what-a-till-and-a-cash-session-are)
    - [Opening your shift](#opening-your-shift)
    - [How long a shift can stay open](#how-long-a-shift-can-stay-open)
    - [Getting back into a shift that is still open](#getting-back-into-a-shift-that-is-still-open)
    - [When a till is in use by someone else](#when-a-till-is-in-use-by-someone-else)
    - [The session number and status chips](#the-session-number-and-status-chips)
    - [The session menu](#the-session-menu)
    - [Manager approval](#manager-approval)
    - [X-read — a mid-shift drawer report](#x-read--a-mid-shift-drawer-report)
    - [Recording a cash payout](#recording-a-cash-payout)
    - [Safe drop and Add float](#safe-drop-and-add-float)
    - [Recording a till expense](#recording-a-till-expense)
    - [Closing the session](#closing-the-session)
    - [Reconcile / Z-read (supervisor only)](#reconcile--z-read-supervisor-only)
    - [Printing drawer reports](#printing-drawer-reports)
    - [End-of-shift checklist](#end-of-shift-checklist)
3. [Selling — Supermarket](#selling--supermarket)
    - [1. The supermarket screen at a glance](#1-the-supermarket-screen-at-a-glance)
    - [2. Adding items](#2-adding-items)
    - [3. Working with lines in the grid](#3-working-with-lines-in-the-grid)
    - [4. Age-restricted items](#4-age-restricted-items)
    - [5. Choosing the customer](#5-choosing-the-customer)
    - [6. Reading the running total](#6-reading-the-running-total)
    - [6a. Putting a sale on hold — Hold and Recall](#6a-putting-a-sale-on-hold--hold-and-recall)
    - [7. Finishing the sale — Pay](#7-finishing-the-sale--pay)
    - [8. Quick troubleshooting](#8-quick-troubleshooting)
4. [Selling — Pharmacy and Restaurant](#selling--pharmacy-and-restaurant)
    - [1. Switching modes](#1-switching-modes)
    - [2. The Pharmacy register](#2-the-pharmacy-register)
    - [3. The Restaurant register](#3-the-restaurant-register)
    - [4. Quick reference](#4-quick-reference)
5. [Taking Payment](#taking-payment)
    - [Opening the Payment screen](#opening-the-payment-screen)
    - [What you see on the Payment screen](#what-you-see-on-the-payment-screen)
    - [The payment types](#the-payment-types)
    - [References for mobile money and card](#references-for-mobile-money-and-card)
    - [Task: a simple cash sale](#task-a-simple-cash-sale)
    - [Task: a single non-cash payment](#task-a-single-non-cash-payment)
    - [Task: split or multi-tender payment](#task-split-or-multi-tender-payment)
    - [Selling on account (credit)](#selling-on-account-credit)
    - [Bill discount](#bill-discount)
    - [Points and gift vouchers](#points-and-gift-vouchers)
    - [Restaurant: deposit, service charge and tip](#restaurant-deposit-service-charge-and-tip)
    - [The change preview](#the-change-preview)
    - [Completing the sale](#completing-the-sale)
    - ["Did that go through?" — the safe retry](#did-that-go-through--the-safe-retry)
    - [After payment: the receipt](#after-payment-the-receipt)
    - [Quick reference](#quick-reference)
6. [Receipts and Refunds](#receipts-and-refunds)
    - [1. The receipt screen](#1-the-receipt-screen)
    - [2. Printing a receipt](#2-printing-a-receipt)
    - [3. Gift receipts (hiding prices)](#3-gift-receipts-hiding-prices)
    - [4. Reprinting an earlier receipt](#4-reprinting-an-earlier-receipt)
    - [5. Refunding (reversing) a whole sale](#5-refunding-reversing-a-whole-sale)
    - [6. Returning some items (refund by item)](#6-returning-some-items-refund-by-item)
    - [7. There is no cash-drawer refund payout](#7-there-is-no-cash-drawer-refund-payout)
    - [8. Quick reference and troubleshooting](#8-quick-reference-and-troubleshooting)
7. [Troubleshooting and Good Practice](#troubleshooting-and-good-practice)
    - [How OrbixPOS tells you something went wrong](#how-orbixpos-tells-you-something-went-wrong)
    - [Cannot reach the server](#cannot-reach-the-server)
    - [Sign-in problems](#sign-in-problems-1)
    - [Shift and till problems](#shift-and-till-problems)
    - [You do not have permission](#you-do-not-have-permission)
    - [A sale is refused or its outcome is unclear](#a-sale-is-refused-or-its-outcome-is-unclear)
    - [Scanning and search problems](#scanning-and-search-problems)
    - [Printer and cash drawer problems](#printer-and-cash-drawer-problems)
    - [Customer display problems](#customer-display-problems)
    - [Reprinting a receipt (and why it never makes a new sale)](#reprinting-a-receipt-and-why-it-never-makes-a-new-sale)
    - [Good habits that prevent problems](#good-habits-that-prevent-problems)
    - [Quick reference — symptom to fix](#quick-reference--symptom-to-fix)
8. [For Supervisors and Store Managers](#for-supervisors-and-store-managers)
    - [What each role can and cannot do](#what-each-role-can-and-cannot-do)
    - [Manager approval at the till](#manager-approval-at-the-till)
    - [Segregation of duties — why two people, not one](#segregation-of-duties--why-two-people-not-one)
    - [Close, reconcile and the Z-read](#close-reconcile-and-the-z-read)
    - [X-read, payouts and reviewing a shift](#x-read-payouts-and-reviewing-a-shift)
    - [Freeing a till that is in use](#freeing-a-till-that-is-in-use)
    - [Operating multiple tills and branches](#operating-multiple-tills-and-branches)
    - [Creating and retiring tills](#creating-and-retiring-tills)
    - [Provisioning cashiers — who is allowed to sell](#provisioning-cashiers--who-is-allowed-to-sell)
    - [End-of-day close-out across tills](#end-of-day-close-out-across-tills)
    - [Restaurant dashboard and reports (ERP web app)](#restaurant-dashboard-and-reports-erp-web-app)
    - [Quick reference](#quick-reference-1)
9. [Selling Offline](#selling-offline)
    - [Is this till allowed to sell offline?](#is-this-till-allowed-to-sell-offline)
    - [Going offline](#going-offline)
    - [What you can do offline](#what-you-can-do-offline)
    - [What you cannot do offline](#what-you-cannot-do-offline)
    - [The restaurant's main till](#the-restaurants-main-till)
    - [Opening a shift while offline](#opening-a-shift-while-offline)
    - [If the till restarts during an outage](#if-the-till-restarts-during-an-outage)
    - [When the server is back](#when-the-server-is-back)
    - [For managers: reviewing offline sales](#for-managers-reviewing-offline-sales)
    - [Quick reference](#quick-reference-2)

---

# Getting Started

Welcome to OrbixPOS — the till app you use to ring up sales, take payment, and print receipts. This chapter is for a first-time cashier or waiter and for whoever sets up the till. It explains what OrbixPOS is and the devices it runs on, how to install it on a Windows till or an Android device, how to connect it to your ERP server and your receipt printer, how to sign in (and what to do when sign-in fails), how to read the screen, the three business modes, and how to sign out.

You do not need to read it cover to cover before your first shift. A cashier can skim the headings and read **Signing In** and **The Screen Layout**. The person setting up the till should work through **Installing OrbixPOS on a Windows till** or **Installing OrbixPOS on an Android device**, **Trusting Your Server's Certificate** (only if the server address starts with `https://`), and **First-Run Setup** once.

---

## What OrbixPOS Is

**What it is.** OrbixPOS is the front-of-counter till program. You use it to scan or pick items, take a customer's payment (cash, card, mobile money, cheque, a split of several, on account, or a complimentary give-away; also gift vouchers and points where the shop uses them), and hand over a printed receipt. In a restaurant it also runs the floor: tables, kitchen and bar slips, and bills. It is the screen you will spend your whole shift on.

**Why it exists.** A shop needs a fast, reliable till that any cashier can pick up in minutes. OrbixPOS is built for exactly that: a clean, scanner-first counter screen that does the ringing and the paying, and leaves the bookkeeping to the central system behind it.

**When you use it.** Every shift, from the moment you sign in and open your till to the moment you count your drawer and close it at the end of the day.

**How it works.** OrbixPOS does not keep your shop's prices, stock, or customers itself. It is a *client*: every time you add an item or take a payment, it asks your ERP server — the central system your shop runs on — over the network, and shows you what the server says. This matters in one important way:

> The server is the single source of truth for price, VAT (tax), totals, and your cash variance. The money you see on screen **before** you take payment is a helpful preview, not the final word. The figures that matter — and the printed receipt — come from the finalised invoice the server sends back **after** you take payment. If a preview total and a printed total ever differ, the printed receipt is correct.

Because OrbixPOS leans on the server for everything important, it needs to know where that server is. That is the first thing you set up. (A till that your manager has allowed to *sell offline* can keep taking simple cash, mobile money and card sales while the server cannot be reached — see the *Selling Offline* chapter, Chapter 9.)

> **Your branch's own menu and prices.** The till shows only the items your branch sells, at your branch's prices. A company with several branches can sell some items at one branch only, or charge a different price at each branch; the till always follows the branch you are signed in to.

### The devices it runs on

OrbixPOS is one app that runs on Windows tills, on Android POS devices, tablets and phones, and (where your supplier provides it) in a web browser. The screens, buttons and steps in this manual are the same everywhere; the screen simply rearranges itself to fit (see **Phones and tablets** below). What differs is how each device prints:

| Device | Receipt printer | Kitchen and bar printers (restaurant) | Cash drawer |
|---|---|---|---|
| **Windows desktop till** | A receipt printer installed in Windows (USB or network), usually an 80 mm or 58 mm thermal printer. | A network printer set up in the ERP, or a printer plugged into this PC. | Plugged into the receipt printer's drawer port; opens when a sale's receipt prints. |
| **Android POS device, tablet or phone** | A **paired Bluetooth printer**. The built-in printer of most Android POS devices (Sunmi, iMin, Telpo and similar) shows up as a paired Bluetooth printer — on Sunmi it is called *InnerPrinter*. A standalone Bluetooth receipt printer works the same way once it is paired in Android's Bluetooth settings. | A network printer set up in the ERP, or a paired Bluetooth printer. | Opens only if the printer has a drawer port and the drawer is plugged into it. |
| **Web browser** | None — the web version cannot print receipts, bills, slips or drawer reports. | None. | None. |

> **About the barcode scanner.** A USB scanner on a Windows till works as a *keyboard wedge*: it simply "types" the barcode into whatever field is focused and presses Enter, exactly as if you had typed it yourself very fast. The built-in scanner of an Android POS device works the same way. You do not configure the scanner in OrbixPOS — you just make sure the right field is focused (the app does this for you on the sell screen) and scan. On Android the on-screen keyboard does not pop up after every scan; tap the search box when you want to type a name.

> **About the printer and cash drawer.** OrbixPOS prints receipts, bills and drawer reports straight to the receipt printer chosen in **Setup & diagnostics** (see **Setting up the receipt printer** below). A cash drawer plugged into the printer's drawer port can be opened automatically when a sale's receipt prints. Weighing scales are not connected to OrbixPOS; weighed items come through weight barcodes or a typed quantity.

### Phones and tablets

OrbixPOS fits phones, tablets, Android POS devices and every common till screen. On a narrow screen — a phone, or a tablet held upright — the screens rearrange themselves:

- the top bar hides the branch and session chips (the session number is still in the **Session** menu), and the mode switch becomes a small drop-down showing the current mode;
- the **Open shift** screen stacks the mode cards and puts **Open session** full width;
- the supermarket register becomes one column: the search box at the top, the basket as cards, and the customer, **Hold**, **Recall** and **PAY** at the bottom; the number pad opens with the keypad button and folds away again;
- the pharmacy register puts the total and **PAY** under the lines;
- the restaurant order screen shows the menu and the order as two tabs, **Menu** and **Order (N)**;
- the payment screen is one column that scrolls, with **Complete sale** always in view.

A phone held sideways shows the controls beside the basket instead. Everything else works exactly as described in this manual.

---

## Installing OrbixPOS on a Windows Till

*This section is for the person who sets up the till.*

**What it is.** OrbixPOS for Windows comes as an installer named like `OrbixPOS-<version>-setup.exe`. The same version also comes as a zip (`OrbixPOS-<version>-windows.zip`) for a PC where the installer cannot be used; both hold the same program.

**Before you start.** Install the receipt printer in Windows first, using the driver that came with it (or the one your supplier recommends), and print a Windows test page so you know the printer itself works. Make sure the till PC is connected to the same network as the ERP server.

To install:

1. Run the installer, `OrbixPOS-<version>-setup.exe`. If Windows says "Windows protected your PC", click **More info**, then **Run anyway**.
2. Leave **Put an OrbixPOS shortcut on the desktop** ticked and **Reset this till's settings** unticked, then click **Install** and **Finish**. No administrator password is needed.
3. OrbixPOS starts. The window is titled **Orbix POS**; next time, start it from the **OrbixPOS** shortcut on the desktop or in the Start menu.
4. Carry on with **First-Run Setup** below.

To upgrade to a new version:

1. Ask the cashier to finish the sale in progress and close OrbixPOS. An open shift is kept.
2. Run the new version's setup.exe. It replaces the installed version: do **not** uninstall first. If OrbixPOS is still open, the installer asks you to close it.
3. Start OrbixPOS again. Your server setup, printer setup, sign-in and certificate files are kept.
4. Check the server address (next note).

> **An updated till keeps its OLD server address.** The new version does not change it. If your ERP server has moved, the till still looks for the old one, and shows *Cannot reach the ERP* or signs in to the wrong server. After every update, tap the version text at the bottom of the sign-in screen **seven times** to open **Server setup**, compare **ERP host** with the address your administrator gave you, press **Test connection**, then **Save**. This is the same on Windows and Android.

A till that was set up from the zip before the installer existed is upgraded the same way: the installer finds the old copy through its shortcut and installs over it, in the same folder.

> **If OrbixPOS will not get past its loading screen**, run the setup.exe again and tick **Reset this till's settings**. The till forgets its server address, printers and sign-in (write them down first) and starts as new; nothing is lost on the server.

**Using the zip instead.** Unzip the whole folder to a fixed place, for example `C:\OrbixPOS`, and run **pos_app.exe** inside it. Keep every file together, and to upgrade copy the new files *over* the old folder so a `certs` folder or `erp-ca.pem` file you added (see the next section) is kept.

> **Which version is installed?** The folder contains a `README.txt` that names the version and what changed (the full history is in `Docs\RELEASE-NOTES.txt`). You can also right-click `pos_app.exe`, choose **Properties**, open the **Details** tab and read **Product version**. OrbixPOS also shows its version on screen, in small grey text — at the bottom of the sign-in screen, and at the bottom of the **Session** menu — for example **OrbixPOS 1.14.1+37**. When reporting a problem, always say which version the till runs.

> **One setup per Windows user.** OrbixPOS remembers its settings for the Windows user account that ran it. If the till PC has more than one Windows login, do the First-Run Setup under each login that will run the till.

> **Only one OrbixPOS at a time.** Opening OrbixPOS while it is already running brings the open till to the front instead of starting a second copy.

---

## Installing OrbixPOS on an Android Device

*This section is for the person who sets up the device.*

**What it is.** OrbixPOS for Android is delivered as one app file named like `OrbixPOS-<version>-android.apk`. It runs on Android POS devices (Sunmi, iMin, Telpo and similar), Android tablets and phones.

**Before you start.** If the device will print, pair the printer first in Android's **Bluetooth** settings — a built-in printer of an Android POS device is usually already listed there (for example as *InnerPrinter*). Make sure the device is on the same network (Wi-Fi) as the ERP server.

To install:

1. Copy the APK file to the device and open it.
2. If Android asks, allow installing apps from this source, then install.
3. Open **OrbixPOS**. The first time, Android asks to allow **Nearby devices** — answer **Allow**, or printing cannot reach the Bluetooth printer.
4. Carry on with **First-Run Setup** below: tap the version text at the bottom of the sign-in screen seven times to open **Server setup**.

To upgrade, install the new APK over the old one. Your server setup, printer setup and sign-in are kept, **including the old server address**: check it in **Server setup** as described in the note above. The version shows at the bottom of the sign-in screen and of the **Session** menu.

> **A plain `http://` server works on Android too**, for example `http://192.168.1.10:8081` on the shop's own network.

---

## Trusting Your Server's Certificate (https only)

*This section is for the person who sets up the till. Skip it if your ERP address starts with `http://`.*

**What it is.** When the ERP address starts with `https://`, the connection is encrypted and OrbixPOS checks the server's security certificate before it will talk to it. A server with a normal public certificate is trusted automatically. Many shops' servers, however, use a **private certificate** issued by their own certificate authority — common when the server has no public web address. OrbixPOS will refuse to connect to such a server until it is told to trust that authority.

**Why it matters.** Until the certificate is trusted, the till simply cannot reach the server: **Test connection** reports **Could not reach the ERP at this host.** even though the server is perfectly healthy. Trusting the authority fixes this without switching off any security check.

**How it works.** Your administrator gives you the server's *root certificate* — a small file ending in `.pem` or `.crt`. Some servers run by the OrbixPOS team are already trusted by the app; your administrator will tell you if no file is needed.

To trust a server's certificate on a **Windows** till:

1. Close OrbixPOS.
2. In the OrbixPOS folder (the one holding `pos_app.exe`), create a folder named `certs`.
3. Copy the certificate file into `certs`. If this till talks to more than one server, put one file per server in the same folder — any number of `.pem` and `.crt` files is fine.
   - As an alternative to the `certs` folder, you can name a single file `erp-ca.pem` and place it directly beside `pos_app.exe`.
4. Start OrbixPOS again. It reads the certificate files only when it starts, so a file added while it is running has no effect until you restart it.
5. Open **Server setup** and press **Test connection** (see below). It should now turn green.

> **On Android** there is no `certs` folder to fill. An Android device reaches a server with a public certificate, a server whose certificate is already built into the app, or a plain `http://` address on the shop's network. If an `https://` server with a private certificate cannot be reached from an Android device, ask your administrator which address to use.

> **Use the server name the certificate was issued for.** Type the ERP host exactly as your administrator gives it — usually a name, not a number. A certificate issued for a name does not match the server's numeric IP address, and the connection is refused.

> **If a working till suddenly cannot connect over https.** If the server was rebuilt, it may have created a new certificate authority, and the old file no longer matches. Ask your administrator for the new root certificate, drop it into `certs`, and restart OrbixPOS. No reinstall is needed.

> **For IT staff.** On Windows, certificate files can also be supplied through the `POS_ERP_CA_FILE` environment variable (one or more file paths, separated by `;`). This is added to the `certs` folder and `erp-ca.pem`, not instead of them.

---

## First-Run Setup — Pointing the Till at Your Server and Printer

**What it is.** A one-time step where you tell OrbixPOS the network address of your ERP server — called the **ERP host** — and which receipt printer to use.

**Why it exists.** OrbixPOS owns no data — it calls the server for everything. Until it knows the server's address it cannot sign you in or ring a single sale, and until it knows the printer it cannot print.

**When it happens.** Once, when OrbixPOS is installed on a new device — typically done for you by the person who set up your till. You will only need it yourself if you are setting up a brand-new device, if the till says it cannot reach the server (for example after a network change), or if the printer changes.

**How it works.** You open the **Setup & diagnostics** dialog from the sign-in screen, type the host, press **Test connection**, choose the printer settings, press **Test print**, and **Save**. Everything is remembered on the device, so you do not repeat it every day.

> **Setup is only on the sign-in screen, and it is hidden.** So that nobody changes the server or printer by accident, there is no Server setup button in normal use: tap the version text at the bottom of the sign-in screen (for example *OrbixPOS 1.14.1+37*) **seven times** in quick succession. From the fourth tap the till says how many taps are left (for example *3 more taps for Server setup.*); taps more than two seconds apart start the count again. The one exception: when the till cannot reach the ERP at all, a **Server setup** link appears below **Sign in** by itself, so a till pointed at the wrong server can always be put right.
>
> To change the server or printer during a shift, sign out (your shift stays open), open **Server setup**, make the change, **Save**, and sign in again. OrbixPOS takes you straight back to your open shift.

### Setting the ERP host

1. On the sign-in screen, tap the version text at the bottom seven times in quick succession (or tap the **Server setup** link, if the till has just failed to reach the ERP). The **Setup & diagnostics** dialog opens, with the line "Point the till at your ERP server and receipt printer."
2. In the **ERP host** field, type the address your administrator gave you. Type the scheme and the server **only** — `http://` or `https://`, the server name or IP address, and a port if your administrator gave one. For example:
   - `http://192.168.1.10:8081` — a server on your shop's network;
   - `http://localhost:8081` — the ERP running on this same PC;
   - `https://erp.yourshop.co.tz` — a server with its own web address.

   Do **not** add `/api/v1` or any other path after the address — the dialog reminds you: "The /api/v1 path is added automatically." Typing `/api/v1` yourself makes the till look in the wrong place and the test fails. A trailing slash is harmless; the till removes it.
3. Tap **Test connection**. The till tries to reach the server and tells you the result:

| What the dialog says | What it means | What to do |
|---|---|---|
| **Reachable — ERP is UP.** (green) | The till reached the server and the server is healthy. | Carry on to the printer settings, then **Save**. |
| **Reached host, status unclear.** (red) | The till reached *something* at that address, but it did not answer as a healthy ERP. | The server may still be starting — wait a minute and test again. If it persists, check the address and port with your administrator. |
| **Could not reach the ERP at this host.** (red) | The till could not get an answer from an ERP at that address. | Check for typos, make sure you did not add `/api/v1`, check the network cable or Wi-Fi, and — for an `https://` address — check the certificate (see the previous section). Then ask your administrator whether the server is running. |

> When the dialog first opens, the ERP host may already show `http://localhost:8081`. That is only correct if the ERP runs on the till PC itself; otherwise replace it with your server's address.

### Setting up the receipt printer

Below the host, the **Receipt printer** section holds four settings.

| Setting | What to choose |
|---|---|
| **Printer** | The receipt printer. On Windows the list shows the printers installed in Windows. On Android it shows the **paired Bluetooth printers**, each with its name and address (for example *InnerPrinter · 00:11:22:33:44:55*). **— none —** means no printer: the till still sells, but **Print** only reminds you to set one up. |
| **Paper width** | **80 mm · 48 cols** or **58 mm · 32 cols** — match the paper roll in the printer. The wrong width makes lines wrap or look squashed. |
| **Print mode** | **Thermal (ESC/POS + cut)** for a thermal receipt printer — it prints and cuts the paper. **Plain text** for any other printer that accepts plain text; it prints the text and ejects the page, with no cut. |
| **Open cash drawer after printing** | Tick this if a cash drawer is plugged into the printer's drawer port. The drawer then opens when a sale's receipt prints for the first time, straight after the sale. It does not open on a reprint, a gift receipt, a second copy or a reversed sale, and drawer reports (X-read, Z-read) never open it. It works only with **Thermal (ESC/POS + cut)** mode. |

If the printer list is empty, a line under it explains why:

- on Android: "No paired printers. Pair the printer in Android's Bluetooth settings, allow "Nearby devices" for OrbixPOS, then open this screen again.";
- on the web version: "No printers detected (Windows desktop only)." — the web version cannot print.

Then check it:

1. Tap **Test print**. A sample receipt is sent to the chosen printer. You will see **Test sent to …** followed by the printer's name. If you have not picked a printer you will see **Choose a printer first.**
2. Check the paper: the text should be clean, the lines should fit the paper width, and (in thermal mode) the paper should be cut. If you ticked the drawer option, the drawer should open.
3. If the test page prints strange symbols or nothing at all, see the printer section of the *Troubleshooting* chapter (Chapter 7).

> **Android: try each paired printer.** Some Android POS devices list more than one paired printer. Try **Test print** on each and keep the one that prints. A Bluetooth printer takes one device at a time, so make sure no other phone or till is connected to it.

Restaurant kitchen and bar printers are not set here; they are chosen in the restaurant's **Settings** on the floor (see the *Selling — Pharmacy and Restaurant* chapter, Chapter 4).

### Setting up a customer display

**What it is.** A small display that faces the customer and shows the amounts as you sell. OrbixPOS can use one on a **Windows** till, connected by a serial (COM) cable or a USB cable that Windows shows as a COM port. On Android and the web version this section does not appear. It is off until you switch it on, and it is set for each till separately.

> **New: test it first.** OrbixPOS uses the commands published for common displays, but not every make and model has been tried. Always use **Test display** before opening the till with it. A display wired *through the receipt printer* is not supported: it needs its own cable to the till.

**Before you start.** Plug the display in. If it has a USB cable and came with a driver, install the driver first. To see its port, open Windows **Device Manager → Ports (COM & LPT)**.

1. In **Setup & diagnostics**, under **Customer display**, tick **A customer display is connected to this till**.
2. Choose the settings:

| Setting | What to choose |
|---|---|
| **Display type** | **Numbers only (LED)** if it can show digits but no letters. **Two lines of text** if it shows words. |
| **Command set** (text only) | Start with **CD5220**. If the display's manual says ESC/POS or Epson, choose **ESC/POS**. **Plain text** is for a display that understands neither. |
| **COM port** | The port the display is on, for example **COM3**. |
| **Speed (baud)** | Usually **2400** for numbers only and **9600** for text. The display's manual or a label underneath gives the right one. |
| **Use the TOTAL and CHANGE lights** (numbers only) | Leave it ticked. Untick it if the display has no such lights and shows odd digits. |
| **Text between sales** (text only) | What to show when nobody is being served. Leave it empty for the shop's name. |

3. Tap **Test display** and **look at the display**. A numbers display should read **12345.67**. A text display should show **TEST 1234567890** and **12,345.67** below it.
4. If it is blank or shows rubbish, change the speed and test again, then the port, then (for text) the command set.

"Sent to COM3" means the port took the message. Only the display itself can tell you that it is right.

What the customer sees:

| Moment | Two lines of text | Numbers only |
|---|---|---|
| Nobody being served | The shop's name and WELCOME | 0 |
| You add or change an item | The item, quantity, price and line total | The total so far |
| Payment screen open | TOTAL | The total |
| Sale completed | PAID and CHANGE | The change |

The change stays for a few seconds, or until you scan the next item. The words are in the till's screen language. The display never shows customer names, debts or the cashier's name.

### Saving

Tap **Save**. The dialog closes and the host, printer and customer display settings are stored on this device together. Tap **Cancel** instead to leave everything unchanged.

> **Save does not check the connection.** The dialog lets you save an address that failed its test. Always get a green **Reachable — ERP is UP.** before you save.

> **Offline sales block a server change.** If this till still holds sales it made offline that have not reached the server, **Save** refuses a new ERP host with a message such as *2 offline sales are still waiting for the current server. Sync them before changing the server.* Sync them first (Chapter 9).

---

## Signing In

**What it is.** Signing in proves who you are to the system. You give the username and password your administrator created for you (a waiter may use a 4-digit PIN instead); the system checks them and starts your personal session. From that moment on, everything you ring is recorded against *you*.

**Why it exists.** Only named people should be able to take money and open a till, and the shop needs to know which cashier or waiter did what. Signing in is what ties each sale, each drawer, and each receipt to a real person.

**When it happens.** At the start of every shift, and again any time your session ends — for example if you sign out, or if the server ends the session.

**How it works.** When your details are accepted, OrbixPOS loads your details, the company and branch you work in, and what you are allowed to do (your permissions). Actions you are not permitted to use simply do not appear, so you never see a button you cannot use. Then:

- if you already have a shift open on a till (for example the app was closed or the power went off mid-shift), OrbixPOS takes you **straight back to your register** in that shift;
- a **waiter** (a login that takes restaurant orders but does not run a till) goes straight to the restaurant **Floor** — there is no shift to open;
- a **kitchen** login goes straight to the **Kitchen printer** screen (Chapter 4);
- everyone else lands on the **Open shift** screen, where you pick your mode and till and start your shift.

To sign in with a username and password:

1. Open OrbixPOS. The **Sign in** screen appears, headed "Sign in" with the line "Open your till and start your shift."
2. In the **Username** field, type the username your administrator gave you. (Press **Enter** to move to the password.)
3. In the **Password** field, type your password. It is hidden as you type.
4. Tap **Sign in** (the large button), or press **Enter** in the password field.

The button shows a brief spinner while the till checks your details, then the next screen opens. Opening a shift is covered in the next chapter.

> **A till without a keyboard.** Tap **Show keyboard** under the **Sign in** button to bring up on-screen keys (letters, a **?123** key for numbers and symbols, and **space**); **Hide keyboard** folds them away.

### Waiters: tap your name

In a restaurant, the sign-in screen also shows the branch's **Waiters** as tiles — "Tap your name, then enter your PIN or password." (The tiles show everyone with the **Waiter** role at this branch. The till refreshes the list each time someone signs in on it, so a new waiter appears after the next sign-in.)

1. Tap your name.
2. **If you have a PIN**, a number pad opens with your name and "Enter your PIN". Type your four digits — you are signed in as soon as the fourth digit is in. A wrong PIN shows a message and the pad clears for another try. **Use password instead** takes you to the password box; **Cancel** backs out.
3. **If you have no PIN** (or chose **Use password instead**), your username fills in and the on-screen keyboard comes up. Type your password and press **Sign in** on the keys.

With more than six waiters a **Search waiters** box appears above the tiles; with more than twelve the tiles become compact and an **A–Z** strip appears — tap a letter to see only the names starting with it, or **All** to see everyone.

> **PINs are for waiters only.** Cashiers and managers always sign in with their password, and a PIN can never approve anything a manager approves. A manager sets, resets or removes a waiter's PIN in the ERP (**Users**, the waiter's **POS PIN**); a waiter can change their own on the till (Session menu → **Change my PIN**, see Chapter 4). Easy PINs such as 1111 or 1234 are refused, and five wrong PINs in a row lock that waiter out for 15 minutes, the same rule as passwords.

> **If OrbixPOS was closed without signing out**, it may sign you straight back in when it reopens, without asking for your password, as long as your sign-in is still valid. Always sign out when you leave the till for good.

> Keep your password and PIN to yourself. Because every sale and every drawer count is recorded against the person signed in, never sign in for a colleague or let someone use your session.

### Signing in when the server cannot be reached

If the till cannot reach the ERP and it is allowed to sell offline, a red box appears under **Sign in**: **No connection to the ERP** — "If you signed in on this till while it was online in the last 14 days, you can sign in offline and keep selling. Sales are kept on the till and sent once you sign in online again." Type your username and password (or tap your tile and enter your PIN) and tap **Sign in offline**. See the *Selling Offline* chapter (Chapter 9).

### Sign-in problems

If something is wrong, a red banner appears just above the **Sign in** button with a short message. Here is how to read the common ones:

| What you see | What to do |
|---|---|
| A red banner saying your details were not accepted | Re-type your username and password carefully (mind the Caps Lock key). If it still fails, or the message says your account is locked, ask your administrator. |
| **Your session ended. Please sign in again.** or **Your session has expired. Please sign in again.** | The server ended your previous session. Just sign in again. Nothing you finalised is lost, and an open shift is still open. |
| **Cannot reach the ERP. Check the connection and host.** | The till cannot reach the server. Tap the **Server setup** link that appears below **Sign in**, press **Test connection**, and follow the table above. |
| **The server certificate was rejected.** | The till does not trust the server's https certificate. See **Trusting Your Server's Certificate** above. |
| **The server did not respond in time. The request may or may not have completed.** | The network or server is slow. Wait a moment and sign in again. |
| **This user is not assigned to any company.** or **No branches found for …** | Your account is not yet attached to a company or branch. Ask your administrator. |
| **You do not have permission for this action.** right after signing in | Your account lacks one of the basic rights the till needs to start (for example, to see your branch). Ask your administrator to check your role. |
| An amber strip: "Using branch … — we couldn't confirm your usual branch. Check this is correct before selling." | The till could not confirm your usual branch and picked another. Make sure the branch named is the shop you are standing in before you sell; if it is wrong, sign out and ask your administrator. |
| **The server is back. Sign in to send the offline sales and carry on.** | You were signed in offline and the server answers again. Sign in as usual; the offline sales are then sent (Chapter 9). |

> **Every sale is credited to you.** Each sale is recorded against the person signed in at the till, as their own sale. There is nothing to set up first: if your account has never sold before, the system creates your sales-agent record for you on your first sale. The shop's top-level super-admin account is not a salesperson and cannot ring sales — sell with the personal cashier account your administrator gave you, never a shared admin login. If a sale is refused with a message about a sales agent, see the *Troubleshooting* chapter (Chapter 7).

---

## The Screen Layout

Once you have signed in and opened a shift, you spend your shift on the **register** (the sell screen). The middle and lower part of this screen changes with your business mode — that is covered under **The Three Business Modes** below. The strip along the very top, the **top bar**, is the same in every mode.

From left to right, the top bar contains:

- **The OrbixPOS brand** — the diamond mark (◆) and the word **OrbixPOS** on the far left. It is just a label (hidden on a phone).
- **The branch chip** — a small pill with a shop icon showing the **branch** you are working in, with your **company** name beside it. A branch is the specific shop or location this till belongs to. You do not switch branches from here.
- **The session chip** — a green pill reading **Session** followed by your session number (for example `POS-0001`). It confirms your till session is open. If it shows a dash (**—**) instead of a number, the till reopened your shift without being able to load its details — see the *Starting and Ending a Shift* chapter (Chapter 2).
- For a waiter, a **Waiter · Orders only** chip instead; for a kitchen login, **Kitchen printer · Prints slips**.
- **The mode switcher** — a pill-shaped switch in the centre showing the business modes (**🛒 Supermarket**, **💊 Pharmacy**, **🍽 Restaurant**). The mode you are in is highlighted. On a narrow screen it is a drop-down showing the current mode (tooltip **Change mode**). A till set to *Restaurant only* shows only **🍽 Restaurant**, and a waiter or kitchen login has no mode switcher at all.
- **The session menu button** — the **☰** icon toward the right (tooltip **Session menu**). Tap it to open the **Session** panel that slides in from the right. This holds the shift actions — **Offline sales**, **X-read**, **Cash payout**, **Safe drop**, **Add float**, **Till expense**, **Customer account**, **Sell a gift voucher**, **Today's sales**, **Recent receipts**, **Language**, **Close session** and more — each one only if your account is allowed to use it and your shop uses it. These are covered in Chapter 2.
- **Your avatar** — a small round badge on the far right showing your initials, so you can see at a glance who is signed in.

On a screen narrower than a full till (a tablet held upright, a phone), the branch and session chips are left out to make room.

> **Messages.** Short messages ("toasts") appear for a few seconds near the bottom of the screen — dark for information and problems, green when something succeeded. Read them; the *Troubleshooting* chapter (Chapter 7) explains each one.

> **Coloured strips under the top bar.** A strip may appear just under the top bar: amber **No connection to the ERP.** when the server cannot be reached, red **OFFLINE — sales are kept on this till until the server is back** while the till sells offline, or a blue line counting offline sales still waiting to be sent. See Chapter 9.

> **Slow connection.** When the network is slow, a request can take up to about 45 seconds. After 5 seconds of waiting, an amber line appears — **Slow connection — still waiting for the ERP…** — under the supermarket search box, on the payment screen and on the restaurant screens. Wait for it to go away by itself; do not tap again or close the app.

> The **Session** panel (opened from **☰**) also has its own **Sign out** button at the bottom.

### English or Swahili

The till can work in English or Swahili. The receipt can use a different language from the screen.

1. Open the **☰** menu and tap **Language** (*Screen and receipt language*). On newer tills you can also tap **Screen and receipt language** on the sign-in screen, before anyone signs in.
2. Under **Screen language**, choose **English** or **Kiswahili**.
3. Under **Receipt language**, choose **Same as the screen**, **English** or **Kiswahili**. Receipts, kitchen and bar slips, bills and shift reports print in this language.
4. Tap **Save**. You see *Language changed.*

The choice belongs to **this till**, not to you: the next person who signs in sees the same language. It also works offline. Product names, and some messages that come from the ERP, stay as they were written. This manual uses the English labels.

---

## The Three Business Modes

**What they are.** OrbixPOS comes in three flavours of sell screen — called **business modes** — each tuned for a different kind of shop. The way you take payment, print receipts, and run your session is identical in all three; only the *register* (how you add items to the sale) changes.

**Why they exist.** A grocery cashier wants to scan barcodes fast; a pharmacy needs prescriptions and medicine checks; a restaurant works in tables and order tickets. One till would feel wrong for all three, so OrbixPOS gives each its own register while keeping everything else the same — so the skills you learn in one mode carry straight over.

**When you choose a mode.** You pick a mode when you open your shift (covered in the next chapter), and you can switch between modes during your shift using the switcher in the top bar — as long as you are not in the middle of a sale.

**How it works.** The three modes are:

| Mode | Best for | What the register looks like |
|---|---|---|
| **🛒 Supermarket** | Fast, scanner-first grocery checkout | A wide, Excel-style grid of sale lines on the left with a number pad on the right. You scan or type a code and the item drops in; you can adjust quantity and discount inline. Category buttons let you browse by department. |
| **💊 Pharmacy** | Dispensing with prescriptions | A **Customer** tile and, where it is used, a **Prescription** button above a dispensing line table, with the running totals down the side. |
| **🍽 Restaurant** | Table service | The floor of tables and takeaways; orders stay open on the ERP, **Send** prints kitchen and bar slips, **Bill** prints the bill, **PAY** closes the order. |

> **Restaurant-only tills.** A manager can set a till to *Restaurant only* (in the restaurant **Settings**, Chapter 4). That till then shows only the Restaurant register, for everyone who signs in on it, and a new shift opens in Restaurant mode.

### Switching mode

1. Make sure the current sale is finished or cleared — you cannot switch mode while a sale has items in it.
2. In the top bar, tap the mode you want (**🛒 Supermarket**, **💊 Pharmacy**, or **🍽 Restaurant**), or pick it from the drop-down on a narrow screen. The new mode highlights and the register changes immediately.

> If you try to switch while a sale has items in it, OrbixPOS will not switch and shows the message **"Finish or clear the current sale before switching mode."** Complete or clear the sale first, then switch.

---

## Signing Out

**What it is.** Signing out ends your sign-in and returns OrbixPOS to the sign-in screen, ready for the next person.

**Why it exists.** Because every action is recorded against the signed-in person, you should sign out when you step away or finish, so nobody can ring sales under your name.

**When you do it.** At the end of your shift — normally after you have closed your session — or any time you are leaving the till and want to secure it.

**How it works.** Signing out clears your sign-in on this device and shows the **Sign in** screen again. It does not undo any sale: every sale you finalised is safely on the server. There are three places to sign out:

1. **From the Open shift screen** (before you have opened a session): tap the **Sign out** icon (the door-with-arrow icon) at the top right, next to your name.
2. **From the Session panel** (any time during your shift): tap the **☰** session menu button in the top bar, then tap **Sign out** at the bottom of the panel.
3. **A waiter on the Floor**: tap **Sign out** at the top of the floor.

> **Signing out does not close your shift.** If you sign out with the drawer still open, the shift stays open on the server, and the next time you sign in OrbixPOS takes you straight back into it. At the end of the day the right order is: **Close session** (count the drawer) → **Reconcile (Z-read)** (a supervisor step) → **Sign out**. These steps are covered in the *Starting and Ending a Shift* chapter (Chapter 2).

> **Signing out while offline.** If the till is offline, or still holds offline sales waiting to be sent, a **Sign out?** box explains what that means first (only people who signed in on this till while it was online in the last 14 days can sign in again until the connection is back). The offline sales stay safely on the device. Tap **Sign out** to go ahead, or **Back**.

---

## Where to Go Next

Now that you can connect the till, sign in, read the screen, and choose a mode, you are ready to start your day:

- **Opening your shift** — picking a till, entering your opening float, and getting back into a shift that is still open (Chapter 2).
- **Ringing a sale** — adding items in each mode, and running the restaurant floor (Chapters 3 and 4).
- **Taking payment** — cash, card, mobile money, cheque, on account, vouchers, points, complimentary and split payments, and what to do when you are not sure a sale went through (Chapter 5).
- **Receipts** — printing, gift receipts, reprints, refunds and item returns (Chapter 6).
- **Troubleshooting** — every message, its cause, and the fix (Chapter 7).
- **Supervisors and managers** — approvals, reconciling, tills and staff set-up (Chapter 8).
- **Selling offline** — what to do when the internet is down (Chapter 9).

---

# Starting and Ending a Shift

Every selling day at the till runs inside a *shift*. This chapter explains what a till and a cash session are, how to open your shift in the morning, how to get back into a shift that is still open after the app closed or the power went off, how long a shift may stay open, how to use the session menu through the day (mid-shift reports, cash payouts, till expenses, looking up sales), and how to count down and close the drawer at the end. It is written for cashiers; the steps marked **supervisor** are for the person who is allowed to approve reports and finalise the day.

You should already be signed in and at the **Open shift** screen. If you are not yet signed in — or the app is asking you to set the ERP host and **Test connection** — see the *Getting Started* chapter (Chapter 1) first, then come back here.

> **Waiters do not open shifts.** A waiter's login goes straight to the restaurant floor: waiters take orders and print bills, and the cashier's shift takes the money. Everything in this chapter is for the person who runs the till.

---

## What a till and a cash session are

**What a till is.** A *till* (also called a register) is a named point-of-sale station on your branch — for example **Front counter 1** or **Pharmacy desk**. It is set up by your store manager and lives on the ERP server, not on this device. Several devices can, over the day, use the same till, but only one cashier can have it open at a time.

**What a cash session is.** A *cash session* (your *shift*) is one cashier's turn on one till. It begins when you declare how much cash is in the drawer to start (the *opening float*), it gathers every sale and every cash payout you make, and it ends when you count the drawer and the server works out whether the cash matches. A session has a human-readable number (for example `POS-0001`) and moves through exactly three states, one way only:

```
OPEN  →  CLOSED  →  RECONCILED
```

| State | What it means |
|---|---|
| **OPEN** | The shift is live. You can ring sales, take payment, record payouts, and run a mid-shift report. |
| **CLOSED** | The drawer has been counted. No more sales can be rung against this session. The server has calculated the difference between counted and expected cash (the *variance*). The till is free for the next shift. |
| **RECONCILED** | A supervisor has finalised the session and posted any cash difference to the accounts. The session is locked for good. |

**Why this exists.** The session is how the business accounts for cash. Because it records the float you started with, every cash sale, and every payout, the server always knows how much money *should* be in the drawer. At close, that expected figure is compared against what you actually counted, so over- and short-drawers are caught on the same shift they happen.

**Who is authoritative.** OrbixPOS owns no money figures of its own. The ERP server is the authority for sales totals, expected cash, and the variance. The figures that count are the ones the server sends back at X-read, close, and reconcile.

> **Only a counted close ends a shift.** A shift never closes by itself — not when you sign out, not when the app is closed, not when the power goes off. It stays OPEN on the server until someone counts the drawer and closes it. This protects the cash: the system never invents a count. It also means that if the app closes unexpectedly, your shift is waiting for you — see **Getting back into a shift that is still open** below.

---

## Opening your shift

**What opening a shift is.** Opening a shift creates a new OPEN session: you choose how the till behaves (the business mode), pick which till you are working on, and declare the starting cash. From the moment it opens, every sale you ring belongs to this session.

**When it happens.** Once at the start of each shift, before you ring your first sale. If you sign in and you have no open shift, the app takes you straight to the **Open shift** screen. (If you *do* still have a shift open, it takes you straight back to your register instead.)

**How it works.** The screen shows the company and branch you are working in at the top, with your name and **@username** on the right (on a phone, just your avatar). Below that are three things to set, in order: the **Business mode**, the till (**Choose a till**), and the **Opening float**. When you press **Open session** the app asks the server to create the session and then drops you onto the register, ready to sell.

### Step by step

1. Check the header. Under the **Open shift** title you will see your **company · branch**. Make sure this is the branch you mean to sell on. (To change who you are, use the **Sign out** icon at the top right.) If an amber strip says "Using branch … — we couldn't confirm your usual branch", check that the branch named is correct before you go on.

   > **Only want to look at sales?** If your account may view sales invoices (the standard Cashier role and the manager roles can), two buttons sit under the company · branch line: **Sales dashboard** and **Today's sales**. They open straight from this screen — **you do not need to choose a till or open a shift**. Opening a shift just to look would start a real cash session that someone then has to close and reconcile. Close the dashboard (the back arrow) to come back here.
2. Under **Business mode**, choose how this till should behave by tapping one of the cards:

   | Mode | Card label | Best for |
   |---|---|---|
   | 🛒 | **Supermarket** | Fast scanner-first grocery checkout |
   | 💊 | **Pharmacy** | Dispensing with patient & Rx capture |
   | 🍽 | **Restaurant** | Table service with order tickets |

   The selected card is highlighted. You can change mode later from the register's top bar, but only while no sale is in progress — so it is best to pick the right one now. On a till set to *Restaurant only*, only the **Restaurant** card is shown.
3. Under **Choose a till**, tap the till you are working on. Only **active** tills for your branch are shown. Each tile shows the till **name** and a coloured dot:

   | Tile shows | Meaning |
   |---|---|
   | The till code and a **green** dot | The till is free. Tap it to select it; the tile highlights. |
   | The till code, **· Your shift**, and an **amber** dot | You already have a shift open on this till. Tap it to resume or close it — see **Getting back into a shift that is still open**. |
   | A colleague's name, a **red** dot, and a faded tile | Someone else has a shift open on this till. Tap it to see who and what to do — see **When a till is in use by someone else**. |

   Use **Refresh** (above the tiles, on the right) to reload the list — for example after a supervisor frees a till. On a touch screen you can also pull the screen down to refresh. You never need to restart the app to see a change.

   > If the list reads **No active tills on this branch yet**, ask your store manager to create or activate a till for you. Store managers (anyone allowed to manage tills) see a **New till** button next to **Refresh**: it asks for a **Till name** and creates the till on the spot (**Till created.**). A till that was taken out of use (deactivated) is switched back on in the ERP — see the *For Supervisors and Store Managers* chapter (Chapter 8).
   >
   > If the till list shows an error message with a **Retry** button, your connection to the server dropped. Tap **Retry**. If the till may sell offline, a card under the message offers to open an offline shift instead — see the *Selling Offline* chapter (Chapter 9).
4. In **Opening float**, type the amount of cash you are starting the drawer with, in your branch currency (the field label shows the currency, e.g. **Opening float (TZS)**). Count the float first and enter the exact figure, digits only (for example `50000`). If you are starting with an empty drawer, leave it as `0`.
5. Press **Open session**.

The app creates the session and takes you to the register. The button shows a busy spinner while it works; if anything goes wrong, a short message appears at the bottom of the screen — read it, fix the cause, and try again.

| What you see | What to do |
|---|---|
| **Pick a till first.** | You pressed **Open session** without selecting a till tile. Tap a free till, then try again. |
| **This till already has an OPEN session.** | Someone opened a shift on that till a moment ago. Tap **Refresh**, then pick a free till. |
| **You already have a shift open on …. Close it before you open another.** | One person can have only one open shift, so that one person answers for each drawer. Go back to the till named in the message, count that drawer and close the shift, or ask a supervisor to close it. |
| **You do not have permission for this action.** | Your account is not allowed to open a shift. Ask your administrator to check your role. |
| An amber strip: "We couldn't check whether you already have a shift open. If your till shows as in use, open it again from the list below." | The till could not look up your open shift when you signed in. If one of the tiles shows **· Your shift**, tap it and choose **Resume shift**. You can close the strip with its **×**. |

---

## How long a shift can stay open

**What it is.** Your company sets a **till shift time limit**: how long a shift may stay open and still take sales. Unless your company changed it, a shift takes sales for **36 hours** after it was opened. The limit exists so that each cash count and Z-read covers one trading day.

**What you see.** Once a shift is older than the limit, the till refuses the next sale with a red banner on the payment screen: *This till session has been open too long to take new sales. Close and reconcile it, then open a new session.* Nothing is charged.

**What to do.** Close the session (count the drawer), have a supervisor reconcile it, open a new shift, and ring the sale again. Open restaurant bills are not lost: they are not tied to a shift and can be paid from the new one.

> **Changing the limit.** A manager sets it in the ERP under **Sales › Sales Settings**, **Till shift time limit**: *Use the server setting* (normally 36 hours), *Set my own limit* (12 to 168 hours), or *No limit*. With **No limit** a shift can stay open for days, and its cash count and Z-read then cover every day it was open. The change applies to the next sale on every till; no till update or restart is needed.

---

## Getting back into a shift that is still open

**What it is.** If OrbixPOS was closed in the middle of a shift — the app was shut, the PC restarted, the power failed, or you simply signed out — your shift is still OPEN on the server, with the float and every sale safely recorded. OrbixPOS lets you carry straight on with it, or count the drawer and close it.

**Why it exists.** Because only a counted close ends a shift, a shift you could not get back into would lock you out of your own till. Resuming puts you back exactly where you were.

**How it works.** In most cases you do not have to do anything: when you sign in, OrbixPOS looks for an open shift of yours and, if it finds one, opens the register in that shift straight away.

If you land on the **Open shift** screen instead, your till shows **· Your shift** with an amber dot. Tap it. A dialog titled **Your shift is still open** says "You already have a shift open on …" (the till's name and the time it was opened) "… Carry on where you left off, or count the drawer and close it." It offers:

| Button | What it does |
|---|---|
| **Resume shift** | Re-enters the register in that shift, in the business mode selected on the screen. Carry on selling. |
| **Close shift** | Counts the drawer and closes the shift right here (see **Closing an abandoned shift from the till list** below). Shown only if you are allowed to close sessions; otherwise the dialog says "If you're not carrying on, ask a supervisor to close it for you." |
| **Cancel** | Does nothing. |

> **After resuming, check for an unfinished sale.** If the app closed while a payment was going through, the register asks about that **Unfinished sale** as soon as it opens. Answer it before ringing anything else — see the *Taking Payment* chapter (Chapter 5).

### When resuming cannot load the shift's details

Sometimes the till can reopen your shift but cannot read its details — for example your account is not allowed to view sessions, or the network dropped at that moment. OrbixPOS still lets you in, so you are never locked out of your own till, but:

- the **Session** chip in the top bar shows a dash (**—**) instead of the session number;
- the session menu hides the **Session** number and **Float** tiles and shows "Shift figures unavailable — reconnect to refresh."

You can sell normally. The figures reappear once the till can read the session again (for example after you record a payout while connected).

If the shift cannot be reopened at all, a dialog titled **Couldn't reopen your shift** says "Your shift on … is still open, so nothing has been lost. Ask a supervisor for POS session access, or count the drawer and close the shift." Choose **Not now** to leave it, or **Close shift** (if shown) to count up. If a dialog titled **Your shift** says it "could not load it just now", tap **Got it**, then **Refresh** on the Open shift screen and try again.

### Closing an abandoned shift from the till list

Use this when you do not want to carry on with the old shift — for example it was left open overnight. This is a real cash-up, exactly like closing at the end of a shift.

1. Count all the cash in that till's drawer.
2. Tap your **· Your shift** tile, then **Close shift**.
3. In the **Close your shift** dialog ("Count the cash in the … drawer and enter the total. This is what the shift is settled against."), type the count into **Counted cash (TZS)**. The field starts empty on purpose — type what you actually counted.
4. Tap **Close shift**. The dialog changes to **Shift closed** with the note "A supervisor reconciles the shift to post the variance. The till is free to use now."
5. Tap **Done**. You see **Shift closed. The till is free again.** and the till list refreshes. You can now open a fresh shift.

If you leave **Counted cash** empty you are told **Count the drawer and enter the cash total.** If the shift still has offline sales on this device that have not reached the server, a **Sync before closing** box stops you first (see **Closing the session** below).

---

## When a till is in use by someone else

**What you see.** The tile shows a colleague's name with a red dot and looks faded. Tapping it opens **Till in use**: "… has a shift open on …" (the colleague's name, the till, and since when) "… A shift only ends once the drawer is counted — that cashier can close it from their own sign-in, or an administrator can close it in the ERP." Tap **Got it**.

**What to do.**

- Pick a different free till, **or**
- ask that cashier to sign in and close their shift (counting the drawer), **or**
- if that cashier is not available, ask a **branch manager** or an administrator to close it. They do this in the ERP, on the **POS Sessions** screen, by counting the drawer and entering the count. Once it is closed, tap **Refresh** and the till turns green.

> Nobody should close another person's shift without physically counting that drawer. A guessed count hides a real shortage or overage.

---

## The session number and status chips

Once your shift is open, look at the **top bar** of the register. From the left you will see:

- The **OrbixPOS** brand mark.
- A **store** chip showing your **branch** and **company**.
- A green **Session** chip showing your session number (for example `POS-0001`) — your at-a-glance confirmation that a shift is live on this device. A dash means the shift was resumed without its details (see above).
- In the middle, the **mode switcher** (🛒 Supermarket / 💊 Pharmacy / 🍽 Restaurant) — switching is blocked while a sale is in progress.
- On the right, the **Session menu** button (the ☰ icon) and your avatar.

On a narrow screen the store and session chips are left out; the session number is at the top of the session menu.

---

## The session menu

**What it is.** The session menu is a side panel that holds every shift-level action that is not part of ringing a sale: drawer reports, money in and out of the drawer, till expenses, customer accounts, sales look-ups, offline sales, the language, and closing or reconciling the drawer.

**How to open it.** On the register's top bar, tap the **Session menu** button — the ☰ icon near your avatar on the right. The **Session** panel slides in from the right. Tap the **✕** at its top (tooltip "Close the session menu"), or tap the dimmed area beside it, to close it again.

**What it shows.** At the top, a small grid of facts about the current session:

| Tile | Meaning |
|---|---|
| **Session** | The session number (e.g. `POS-0001`). |
| **Status** | `OPEN`, `CLOSED`, or `RECONCILED`. |
| **Opened** | The time the shift was opened. |
| **Float** | The opening cash you declared. |

Below the facts is the list of actions. **You only see the actions your account is allowed to use** — an action you have no permission for is not shown at all. An action you *are* allowed but cannot use right now stays in the list, faded, with the reason underneath (for example "Close the session first", or "Needs the server — the till is offline" while the till sells offline).

| Action | What it does | Who sees it |
|---|---|---|
| **Offline sales** | How many offline sales are waiting to be sent, the last sync, sales the server held, and the offline switch. See Chapter 9. | Tills allowed to sell offline (and any till that still holds offline sales). Not shown to waiters. |
| **Change my PIN** | Sets or changes your own 4-digit sign-in PIN (see Chapter 4). | Waiters. |
| **X-read** | A mid-shift drawer report. Resets nothing. A cashier's X-read leaves out the expected cash. | Anyone working the till. A cashier without permission to view sessions needs a manager's approval each time. |
| **Cash payout** | Records cash leaving the drawer (a paid-out). Reason required; a manager approves it at the till. | Cashiers allowed to open shifts. Only while the session is OPEN. |
| **Safe drop** | Moves cash from the drawer to the safe. A manager approves it. | The same people, when the office has set up a safe for this till. |
| **Add float** | Moves cash from the safe into the drawer, for example when you run out of change. A manager approves it. | As **Safe drop**. |
| **Till expense** | Records cash paid out of the drawer for a business expense, under a category (transport, cleaning, …). A manager approves it at the till. | Anyone allowed to record till expenses (the standard Cashier role is). Only while the session is OPEN. |
| **Pay waiter's tips** | Hands a waiter their tips from the drawer (see Chapter 4). | Restaurant tills. Needs the server. |
| **Sold out today** | Marks what the kitchen has finished, or how many are left (see Chapter 4). | Kitchen and restaurant managers. |
| **Sell a gift voucher** | Takes money now for a voucher to be spent later (see Chapter 5). | Cashiers, when the office has switched vouchers on. |
| **Customer account** | Shows what a customer owes and takes a debt payment (see Chapter 5). | Anyone allowed to see customer accounts. Not shown to waiters. Needs the server. |
| **Today's sales** | Lists today's sales at this branch, reprints a receipt, and opens it for a refund or item return. | Anyone allowed to view sales invoices (the standard Cashier role is). |
| **Sales dashboard** | This branch's sales for today, yesterday, the last 7 days, this month or chosen dates (see below). Also on the **Open shift** screen, without a shift. | Anyone allowed to view sales invoices. |
| **Add a product** | Creates a new product from the till: name, price, department, unit, VAT, track stock, barcode and code (see Chapter 3). | Anyone allowed to manage products (usually purchasing staff and administrators). |
| **Recent receipts** | Reprints a receipt saved on **this device** (works offline). | Everyone. |
| **Language** | Chooses English or Swahili for the screen and for the receipts of this till (see Chapter 1). | Everyone. |
| **Close session** | Count the drawer; the server computes the variance. | Anyone allowed to close sessions. Only while OPEN. |
| **Reconcile (Z-read)** | Posts the variance to the accounts and finalises the session. | **Supervisors only.** Only after the session is CLOSED. You cannot confirm your own shift unless the office allows it. |
| **Z-read (reprint)** | Shows and reprints the final figures again. | Anyone working the till (a manager's approval may be needed). Only after the session is RECONCILED. |
| **Session reports** | Past shifts of this till (or the branch): the full report, a Z-read copy and the items sold. | Anyone allowed to view sessions. Needs the server. |

At the very bottom of the panel is **Sign out**. Signing out does **not** close your session — your shift stays OPEN on the server until you actually close it. Under **Sign out**, in small grey text, is the version of OrbixPOS on this till (for example **OrbixPOS 1.14.1+37**) — quote it when you call for support.

### The sales dashboard

**Sales dashboard** shows this branch's sales without opening anything else. Choose the period along the top — **Today**, **Yesterday**, **Last 7 days**, **This month** or **Choose dates…** — and read:

- **Sales (TZS)**, **Number of sales** and **Average sale**;
- **By day** (when the period covers more than one day), with the number of sales each day;
- **By payment type** (cash, mobile money, card, cheque, complimentary);
- **By department** — tap a department to see the items sold in it, with quantities and amounts.

No cost or profit is shown. The refresh button at the top reloads the figures; **No sales in these dates.** means nothing was sold in the period. Close it with the back arrow.

---

## Manager approval

Some actions need a supervisor or manager standing at the till. When that is the case, a dialog titled **Manager approval — …** opens (for example **Manager approval — X-read**). It says what is being approved and for which session.

1. The manager types their own **Manager username** and **Manager password**.
2. The manager taps **Approve**. (**Cancel** backs out; nothing happens.)

The till stays signed in as you throughout — the dialog says "You stay signed in — this only checks the manager’s authority for this one action." The approval covers that **one** action only; the next report asks again. A waiter's PIN never approves anything here — the manager always types their password.

| What the dialog shows | What it means |
|---|---|
| **Enter the manager username and password.** | One of the fields is empty. |
| **Those details were not accepted. Check the username and password and try again.** | Wrong username or password. Only the password is cleared, so the manager can retype it. |
| **That user is not allowed to approve this action.** | The password was right, but that person may not approve this — or the person signed in at the till tried to approve their own action. The approver must be a **different person** who holds the supervisor right for this action. |
| **Too many failed approval attempts. Please wait a moment and try again.** | Several wrong attempts in a row. Wait, then try again. |

For drawer reports, cash payouts, safe drops, added float and till expenses, the approver must be someone allowed to reconcile tills (a supervisor or branch manager). If a report is still refused after approval, the till shows **That approval was not accepted. Ask a supervisor who can reconcile the till.** The full list of actions that need a manager is in the *For Supervisors and Store Managers* chapter (Chapter 8).

> **Cash leaving the drawer always has a second name on it.** Every **Cash payout**, **Safe drop**, **Add float** and **Till expense** asks for a manager's approval before it is recorded, and the manager who approved it is named on the record. If you are yourself allowed to reconcile tills (a supervisor or branch manager working a till), you are not asked — the payout is recorded in your own name.

---

## X-read — a mid-shift drawer report

**What it is.** An *X-read* is a snapshot of where the drawer stands right now: total sales by tender, the float you started with, cash sales, payouts, and the cash the server expects to be in the drawer. It is read-only.

**Why it exists.** It lets you (or a supervisor) check the drawer mid-shift — for a spot count, a cash drop decision, or a shift handover — without ending the session. It changes nothing and can be run as many times as you like.

**When it happens.** Any time while the session is **OPEN** — and also after it is **CLOSED**, until it is reconciled. Once the session is **RECONCILED**, use the Z-read instead (the till says the session "has been reconciled — open its Z-read for the final figures"). The X-read needs the server, so it is faded while the till sells offline.

**How it works.** Depending on your account, one of two things happens when you tap **X-read**:

- if you are allowed to view sessions, the report opens straight away;
- if not, a **Manager approval — X-read** dialog opens first ("Show the mid-shift drawer report for this session."). Once a manager approves, the report opens for that one view.

### Step by step

1. Open the **Session menu** (the ☰ button).
2. Tap **X-read**. If asked, have a manager approve it.
3. Read the report:

   | Line | What it means |
   |---|---|
   | **Sales (all tenders)** | Everything taken on this session so far, whatever the payment type. Under it, **By tender** splits it — for example `Cash 32,020.00 · Mobile 14,000.00`. |
   | **Opening float** | The cash you declared at open. |
   | **Cash sales** | The cash part of your sales — the only part that ends up in the drawer. |
   | **Payouts** | Cash that has left the drawer, shown as a negative, with a line for each type — **Paid out**, **Expense**, and **Refund** (cash given back for returned items) — with how many of each, for example **Paid out (2)**. |
   | **Float added** / **Safe drops** | Cash moved from the safe into the drawer, and from the drawer to the safe. |
   | **Waiters' tips (not in sales)** / **Tips in cash** | Restaurant tips. They are not sales, but tips left in cash are in the drawer. |
   | **Booking deposits in cash** | Deposits taken for restaurant bookings. |
   | **Expected cash** | What the server says should be in the drawer right now: float + float added + cash sales − payouts − safe drops, with cash tips and deposits counted too. **Shown only to a supervisor** (someone allowed to reconcile the till) or when a manager approved this X-read at the till. A cashier counts the drawer *blind* — without knowing the figure — so the count is honest. |

   Lines that do not apply to your shift are left out. The footer shows how many invoices have been rung (for example `23 invoices`) and the reminder "An X-read does not close the shift and resets nothing."
4. To print it, tap **Print** (on a Windows till or an Android device; not on the web version). You see **Printed.** — or **No receipt printer set — configure one in Setup.** if no printer is set up.
5. Tap **Close** to dismiss the report. Nothing has changed — your shift is still open.

> An X-read is a **cash-drawer** report, not an accounting report. **Sales (all tenders)** is usually bigger than the cash in the drawer because card, mobile money and cheque payments do not go into the drawer, and complimentary sales bring in no money at all.

---

## Recording a cash payout

**What it is.** A *cash payout* (a **Paid out**) records money physically leaving the drawer during the shift that is not change on a sale, not a drop to the safe and not a business expense. It reduces the cash the server expects in the drawer, and it is booked to the ledger as an expense against the drawer, filed under the reason you type — so the reason matters.

> **A cash payout is never a refund.** To give a customer their money back, open the sale in **Today's sales** (or its receipt) and use **Return items** or **Refund / reverse** — see Chapter 6. That puts the stock back and corrects the sales and VAT figures; a payout does none of that. The **Cash payout** box says so at the top.

> Putting cash in the safe is a **Safe drop**, not a cash payout. A payout is booked as an expense; a safe drop is still the shop's money, only in another place. If **Safe drop** is not in your menu, no safe is set up for this till: ask your supervisor how to record it.

> Paying for something the business needs out of the till — transport, cleaning, a small repair — is a **till expense**, not a cash payout. Use **Till expense** (see **Recording a till expense** below) so the cost is filed under the right category.

**Why it exists.** If you take cash out of the drawer without telling the system, your end-of-shift count will look short by that amount. Recording the payout keeps the expected figure matched to reality, so a genuine over/short is not masked.

**When it happens.** Whenever cash leaves the drawer for a reason that is not change on a sale. The session must be **OPEN** and the till online. A manager approves every payout at the till (unless you are yourself allowed to reconcile the till).

### Step by step

1. Open the **Session menu** and tap **Cash payout** ("Cash paid out of the drawer — manager approves").
2. In **Amount (TZS)**, type how much cash is leaving, digits only. It must be greater than zero.
3. In **Reason (required)**, type what the cash is for — for example `given to the owner`. A few words at least.
4. Tap **Record**. The **Manager approval — cash payout** prompt opens: the manager types their own username and password and taps **Approve**.
5. Count out and remove the cash from the drawer.

You will see **Payout recorded.** (or **Payout recorded and posted to the ledger.**), and the dialog closes. The amount is now subtracted from your expected cash, and the manager who approved it is named on the record. To cancel without recording anything, tap **Cancel**.

| What you see | What to do |
|---|---|
| **Enter an amount.** | The amount was blank or zero. Type a positive amount and tap **Record** again. |
| **Say what the cash is for (at least a few words).** | The reason is missing or too short. Type a clear reason. |
| **That manager is not authorised to approve cash out of the till.** | The person who approved may not settle the till. Ask a manager who can reconcile the till. |
| **Cash payout** is faded with "Only while the session is open" | The shift has already been closed or reconciled — payouts are only allowed while OPEN. |
| A message saying the session is not OPEN | Same cause: the shift was closed. |

---

## Safe drop and Add float

**What they are.** A **Safe drop** moves cash from your drawer to the shop's safe, so that too much money does not sit in the drawer. **Add float** moves cash from the safe to your drawer, usually because you have run out of change. Neither is a sale or an expense: the money only changes place.

You see both rows only when the office has set up a safe for this till. The shift must be **OPEN** and the till online.

1. For a safe drop, count the cash and put it in the safe. For added float, take the cash from the safe and put it in the drawer.
2. Open the **Session menu** and tap **Safe drop** or **Add float**.
3. Type the **Amount (TZS)**. A **Note (optional)** can say more.
4. Tap **Record**. A manager approves in the **Manager approval — safe drop** or **Manager approval — add float** box (not asked if you may yourself reconcile the till).

You see *Safe drop recorded: …* or *Float added: …*. The cash expected in your drawer changes by the same amount, and both show on the X-read and the Z-read.

> **If the server does not answer**, a **Finish this first** box says the entry may or may not be recorded. Press **Send again**. It is never recorded twice. **Later** leaves it for now, but you are asked again before the next such entry. **Remove it** needs a manager.

---

## Recording a till expense

**What it is.** A *till expense* records cash you pay out of the drawer for something the business needs — a boda-boda for a stock run, cleaning supplies, a small repair, a meal for staff on a long day. Like a payout, it reduces the cash the server expects in the drawer. Unlike a payout, it is filed under a **category**, so the managers can see what the till money was spent on.

**Why it exists.** Small expenses paid from the till add up. Recording each one under its category keeps your drawer count honest *and* tells the managers what the money was spent on, instead of a pile of "paid out" lines they have to read one by one.

**When it happens.** Whenever you pay a business cost in cash from the drawer. The session must be **OPEN** and the till online. You see **Till expense** in the Session menu only if your account is allowed to record till expenses — the standard Cashier role is.

### Step by step

1. Pay the cash and keep the paper receipt from the seller, if there is one, for your supervisor.
2. Open the **Session menu** and tap **Till expense** ("Cash paid out for the business — by category").
3. In the **Till expense** dialog, type the amount into **Amount (TZS)**, digits only. It must be greater than zero.
4. Under **Category (required)**, tap one of the quick choices — **Transport**, **Cleaning**, **Repairs**, **Meals**, **Utilities**, **Stationery** — or type your own category (2 to 40 letters), for example `Security`.
5. In **What was it for? (required)**, say in a few words what you paid for — for example `boda to collect sugar from depot`.
6. Tap **Record**. The **Manager approval — till expense** prompt opens: the manager types their own username and password and taps **Approve** (you are not asked if you are yourself allowed to reconcile the till).

You will see **Expense recorded and posted to the ledger.** and the dialog closes. The amount is now subtracted from your expected cash. To back out without recording anything, tap **Cancel**.

The expense appears on the **X-read** and **Z-read** as its own **Expense** line under **Payouts**, and is posted to the ledger under its category.

| What you see | What to do |
|---|---|
| **Enter an amount.** | The amount was blank or zero. Type a positive amount. |
| **Choose or type a category (2 to 40 letters).** | The category is empty or too long. Tap a quick choice or type a short category. |
| **Say what the cash is for (at least a few words).** | **What was it for?** is missing or too short. |
| **Till expense** is faded with "Only while the session is open" | The shift has already been closed — expenses can only be recorded while it is OPEN. |
| **Till expense** is not in the menu | Your account is not allowed to record till expenses. Ask your supervisor. |

> **Cash payout** records only a **Paid out** — there is no expense or refund choice there. Business expenses always go through **Till expense**; money back to a customer always goes through **Return items** or **Refund / reverse** on the sale.

---

## Closing the session

**What it is.** *Closing* the session ends selling for the shift. You physically count the cash in the drawer and enter the total; the server compares it against the expected figure and works out the **variance** — the difference between what you counted and what should be there.

**Why it exists.** The close is the moment of truth for the drawer. It pins down, on the spot, whether the till is balanced, over, or short, and it freezes the session so no further sales can be added. It also frees the till for the next shift.

**When it happens.** Once, at the end of your shift, after the last sale and any final payouts. The session must be **OPEN** and the till online. **No money is posted to the accounts at this step** — that is the separate reconcile step that follows.

**How it works.** You enter the counted cash; OrbixPOS sends it to the server. The server computes:

- **Expected cash** = opening float + float added + cash sales − payouts − safe drops (cash tips and booking deposits are counted too)
- **Variance** = counted cash − expected cash

A **positive** variance means the drawer is **over** (more cash than expected); a **negative** variance means it is **short** (less cash than expected); **zero** means it balances exactly.

### Step by step

1. Count all the cash in the drawer carefully, including the opening float.
2. Open the **Session menu** and tap **Close session** ("Count the drawer → variance").
3. The till may stop you first with one of these:
   - **Sync before closing** — the shift still has offline sales that have not reached the server ("Close it once they have synced, so the Z-report includes them."). Tap **Sync now**, wait until they have gone, and try again. See Chapter 9.
   - **N restaurant orders are still open** — it lists the tables and takeaways, and says "They stay open for the next shift and are paid from any till. Close this session anyway?" Tap **Back** to go and settle them, or **Close session** to carry on; the orders are not lost.
4. In the **Close session** dialog, enter what you counted. Which boxes you see depends on how the office set up your company:
   - **One total** ("Count the drawer and enter the cash total."): type the figure into **Counted cash (TZS)**, digits only.
   - **By notes and coins** ("Count the notes and coins in the drawer. Enter how many of each."): type **how many** of each note and coin you have, not their value. The till adds them up and shows **Cash counted**.
   - **Mobile money total (TZS), optional** and **Card total (TZS), optional**: type the totals from the mobile money phone and the card machine. Leave a box empty if you did not check it. Do not type 0 unless the total really is zero.
5. Tap **Close session**.

The dialog now reads **Session closed** and shows the result:

| Line | What it means |
|---|---|
| **Expected** | What the server expected to be in the drawer. A note under it shows how it was worked out: float + float added + cash sales − payouts − safe drops. Card and mobile money are not in it. |
| **Counted** | The figure you entered. |
| **Variance** | Counted − expected. Shown in **green** when the drawer balances or is over, and in **red** when it is short. |

If you also counted mobile money or card, a **Counted and system** part shows each payment type: what was counted, what the system has, and the difference.

**Expected** and **Variance** are shown only to someone allowed to reconcile the till. In the same way, a cashier sees only what they counted in **Counted and system**. A cashier sees just the **Counted** figure and the note "Session closed. A supervisor will check the count and settle the drawer." — the supervisor sees the result when they reconcile.

Under the variance, a note reminds the supervisor: *"Reconcile (Z-read) posts this variance — supervisor."*

6. Tap **Done**.

**What next.** The session is now CLOSED and no more sales can be rung on it.

- If you may reconcile **and** your company lets people confirm their own shift, carry straight on with **Reconcile (Z-read)** below.
- In every other case, open the **Session menu** and **Sign out**. A supervisor reconciles your closed session in the ERP (the **POS Sessions** screen). When you or the next cashier sign in, the **Open shift** screen appears and the till is free.

| What you see | What to do |
|---|---|
| **Enter the counted cash.** | The **Counted cash** field was empty. Enter your count and tap **Close session** again. |
| A red (short) variance | The drawer is short of what was expected. Note the shortfall and follow your branch's cash-handling procedure. The figure is already recorded; it cannot be re-entered. |
| A message that the session is not OPEN, or **Close session** is faded with "The session is already closed" | The session was already closed. It cannot be closed twice. |

> Counting honestly matters more than counting "to balance". The variance is meant to surface real differences. If you are short or over, record the true count — do not adjust your figure to hide it. Count twice *before* you tap **Close session**.

---

## Reconcile / Z-read (supervisor only)

**What it is.** *Reconcile* is the final step that closes the books on a session. It posts the cash variance to the accounts and moves the session from CLOSED to RECONCILED. The **Z-read** is the formal end-of-shift report it produces.

**Why it exists.** Reconcile turns a counted drawer into an accounting fact. It is deliberately kept separate from the count so that finalising the money is a supervisor's decision, not the cashier's.

**When it happens.** Once, after the session has been **CLOSED**, by a supervisor (a user allowed to reconcile). Cashiers without that right do not see **Reconcile (Z-read)** in their menu at all.

**Not your own shift.** The person who worked the shift cannot confirm it. If you try, you see *You cannot confirm your own shift. Ask a supervisor to confirm it.* A small shop with only one person can ask the office to allow it.

**How it works.** The supervisor confirms, and the server posts a balanced entry for any non-zero variance (an **over** to cash-over, a **short** to cash-short), then returns the Z-read. If the variance is exactly zero, nothing is posted. **This cannot be undone.**

> In OrbixPOS, **Reconcile (Z-read)** works on the shift of the person signed in on this till, so it is useful only where people may confirm their own shift. To reconcile a cashier's session, a supervisor uses the **POS Sessions** screen in the ERP.

### Step by step (supervisor)

1. Make sure the session has already been **closed** (its status reads **CLOSED**). Until then the menu row is faded with "Close the session first".
2. Open the **Session menu** and tap **Reconcile (Z-read)** ("Post the variance — this is final").
3. Read the **Reconcile session** confirmation: *"This finalises the session and posts the cash variance to the general ledger. This cannot be undone — but the Z-read can be reprinted afterwards, so nothing is lost if the paper jams."*
4. If the cash did not match, the box shows **Cash difference: …** and asks why. When it says **Reason for the difference (required)**, the difference is larger than your company allows without one: type at least 3 letters. The reason is kept with the shift.
5. Tap **Reconcile** to proceed, or **Cancel** to back out.

The dialog now shows the **Z-read** report:

| Line | What it means |
|---|---|
| **Sales (all tenders)** | Everything taken on the session, with the **By tender** split underneath. |
| **Opening float** | The cash declared at open. |
| **Cash sales** | The cash part of the sales. |
| **Payouts** | Cash paid out, as a negative, with a line per payout type (**Paid out**, **Expense**, **Refund** for returned items). |
| **Float added** / **Safe drops** | Cash moved between the safe and the drawer. |
| Tips and deposits | Restaurants only: waiters' tips and booking deposits, which are not sales. |
| **Expected** | The expected drawer cash. |
| **Counted** | The cash counted at close. |
| **Variance** | Counted − expected (red if short). |

The footer shows the invoice count for the session.

### The printed Z-read

The paper Z-read carries the same drawer figures, with the session number, cashier, and when the shift was opened, closed, reconciled and printed. Under the variance it spells the result out — *Drawer balances exactly.*, *Drawer is OVER by …* or *Drawer is SHORT by …*. Then, when the server is up to date, it shows **what the shift sold**:

| Section | What it shows |
|---|---|
| **SUMMARY** | Gross sales, discounts, net sales, the VAT inside them (*of which VAT*), and the number of transactions. |
| **CATEGORIES** | Sales per item category. |
| **DEPARTMENTS** | Sales per kitchen or bar station the items were sent to. Items never sent to a station (for example counter sales) show as **Unassigned**. |
| **TEAM MEMBERS** | Sales per waiter — or the cashier, for counter sales — with how many sales each one made, for example *Asha (14)*. |

It also prints **COUNTED AND SYSTEM** (each payment type that was counted, beside the system's figure), and the number and value of voided sales and of returns.

Each sales section adds up to the shift's total sales. A section with nothing in it is left out, and every line fits 58 mm and 80 mm paper. The Z-read ends with signature lines for the **Cashier** and the **Manager**, and *\*\*\* NOT A FISCAL RECEIPT \*\*\**. These sales sections appear on the printed Z-read; the on-screen Z-read shows the drawer figures.

6. To print the Z-read, tap **Print** (on a Windows till or an Android device). Printing a Z-read is a manager's job, and since you are allowed to reconcile tills (a Branch Manager is, by default), you are that manager: it prints straight away, with no approval dialog. (A cashier who prints a Z-read *reprint* is asked for a manager's approval instead — see **Reprinting the Z-read** below.)
7. Tap **Finish shift**. The session is RECONCILED and OrbixPOS returns you to the **Open shift** screen, ready for the next shift.

| What you see | What to do |
|---|---|
| **Reconcile (Z-read)** is not in the menu | Your account cannot reconcile. Ask a supervisor. |
| **Session must be CLOSED before reconciliation.** | The session has not been counted yet. Close it first. |
| **You cannot confirm your own shift. Ask a supervisor to confirm it.** | Leave the shift closed and sign out. A supervisor confirms it in the ERP. |
| **Give the reason for the cash difference (at least 3 letters).** | Type why the drawer was short or over, then tap **Reconcile** again. |
| An error about missing accounts setup | The cash-over/short accounts are not set up on the server, so the reconcile is refused rather than posting an incomplete entry. Ask your administrator to complete the accounts setup, then try again. |

> Once a session is RECONCILED it is final and locked. To keep selling, open a fresh session (a new shift) on the till.

### Reprinting the Z-read

If the Z-read paper jams or you need another copy, use **Z-read (reprint)** in the Session menu ("The final figures for a reconciled session") **before** you tap **Finish shift** — once you finish, the till moves on to the next shift. Before reconciliation the row reads "Available once the session is reconciled". If you are not allowed to view sessions, a manager approves opening the reprint first.

When you tap **Print** on the reprint:

- If you are allowed to reconcile tills (a Branch Manager, by default), it prints straight away — no approval dialog.
- If a manager already approved opening this reprint, that approval covers the print too.
- Anyone else — for example a cashier who can view the session but not reconcile it — sees a **Manager approval — Z-read** dialog first ("Print the end-of-shift Z-read for this session."). The approver must be a different person, who is allowed to reconcile tills. After printing you see **Approved by …** with the manager's name.

The reprint shows the note "This is a reprint. The figures are identical to the original — the Z-read is read-only and posts nothing." and prints marked `*** REPRINT ***`. After **Finish shift**, the session's Z-read can still be reprinted from **Session reports** on the till, or viewed in the ERP (**Point of Sale › Session Reports**).

---

## Printing drawer reports

The X-read and Z-read print on the same receipt printer as your receipts, at the paper width set in **Setup & diagnostics**. Things to know:

- **Print** appears on a Windows till and on an Android device with a paired Bluetooth printer. The web version has no **Print** button.
- If no printer is set up you see **No receipt printer set — configure one in Setup.** Setup is on the sign-in screen (see Chapter 1).
- Printing a report **never opens the cash drawer**.
- Every report ends with *\*\*\* NOT A FISCAL RECEIPT \*\*\**; the X-read also says *X-read does not close the shift and resets nothing.*
- If the printer is off or out of paper, you see a message naming the printer — see the *Troubleshooting* chapter (Chapter 7).

---

## End-of-shift checklist

Work through this every time you finish a shift:

1. **Finish open work.** Complete or clear any sale in progress, recall and finish or clear any sale on hold, and answer any **Unfinished sale** prompt. In a restaurant, check which tables are still open — they carry over to the next shift, but make sure none is forgotten.
2. **Send offline sales.** If the till sold offline, make sure **Offline sales** shows nothing waiting — a shift with unsent offline sales cannot be closed.
3. **Record any last payouts and expenses.** If you put cash in the safe, record it with **Safe drop**. Record other cash taken out with **Cash payout** (money back to a customer goes through **Return items** or **Refund / reverse**, never a payout); if you paid a business cost from the till, record it via **Till expense** — so the expected figure is right.
4. **(Optional) Run an X-read.** **Session menu → X-read** to check the sales and payouts so far. A cashier's X-read does not show the expected cash: count the drawer *blind* and let the supervisor compare.
5. **Count the drawer.** Count all cash, including the opening float. Count twice.
6. **Close the session.** **Session menu → Close session**, enter what you counted (one total, or the notes and coins), tap **Close session**, then **Done**. A supervisor also sees the **Variance** here (green = balanced/over, red = short); a cashier sees only the counted figure.
7. **Reconcile (supervisor).** A supervisor, not the person who worked the shift, reconciles the session in the ERP and gives a reason for any large difference. Where people may confirm their own shift, use **Reconcile (Z-read) → Reconcile** on the till, print the Z-read and tap **Finish shift**.
8. **Hand over the cash** per your branch's procedure, then **Sign out** (from the **Session menu** or the **Open shift** screen).

> Reprinting a receipt — from **Today's sales** or **Recent receipts** — never creates a new sale, never changes your drawer figures, and never opens the cash drawer. The drawer opens only on the first print of a sale's own receipt — see Chapter 6.

---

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

---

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

- **With the payment:** on the **Payment** screen press **Add** beside **Tip**, type the tip under cash, mobile or card, and **Save**. The screen shows the change to give after the tip.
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

---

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

- **Mobile:** the **Mobile money reference** box opens. Type the transaction number from the message on the phone. It is **required**. Check that the message is new and the amount is right.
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

When the sale completes, OrbixPOS shows the **Sale complete** receipt straight away — on screen, laid out exactly as it will print. It is **not printed automatically**: press **Print** to print it on the receipt printer. If the till is set to open the cash drawer, the drawer opens as this first copy prints (it does not open again for a second copy or a reprint).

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

---

# Receipts and Refunds

This chapter explains what happens after you take payment: the receipt that OrbixPOS shows you and what each line on it means, how to print it, how to give a customer a price-free **gift receipt**, how to find and reprint an earlier receipt, how to refund a whole sale with a manager's approval, and how to take back or exchange single items. It also explains — clearly — what OrbixPOS does **not** let you do, and what to use instead.

If you have not yet read the chapters on ringing a sale and taking payment, read those first. This chapter picks up the moment the sale is finished and the receipt appears.

> **This is a sales receipt, not a TRA fiscal receipt.** The OrbixPOS receipt is laid out like a familiar Tanzanian supermarket receipt, but it is an **ordinary sales receipt**. It is not produced by an EFD or VFD and it carries none of the fiscal markings — no "legal receipt" banner, no EFD serial or UIN, no Z number, no verification code and no QR code. It cannot be verified on the TRA portal. Your shop's EFD/VFD arrangement is separate from OrbixPOS: if a customer needs a fiscal receipt, issue it the way your shop normally does.

---

## 1. The receipt screen

**What it is.** The receipt screen pops up the instant a sale completes. Its header reads **Sale complete** with a green tick. Below that is a white slip showing the receipt **exactly as it prints** — the same words, the same columns — followed by the action buttons.

**Why it exists.** The receipt is the customer's proof of purchase and your proof that the sale was recorded. It is built from the **finalised sale** that the ERP server sent back — not from the figures you saw while ringing the basket. The prices, VAT and totals on the till while you were scanning are a preview; once the sale finalises, the ERP returns the official figures and the receipt shows *those*. This finalised sale is the **receipt of record** — the single, true version of what was sold.

**When it happens.** Automatically after a successful payment. It also appears whenever you reprint an earlier sale (section 4).

**How it works.** Nothing on this screen changes the money. **Print**, **Gift receipt** and reprinting only read the sale. The only buttons that change anything are **Return items** (section 6) and **Refund / reverse** (section 5), and both need a manager.

### 1.1 Reading the receipt

The slip is laid out top to bottom like a paper till roll:

| Part of the slip | What it means |
|---|---|
| Company name (capitals, centred) | The trading company this sale belongs to. |
| Company details (centred) | The address, town and region, country, **Tel:**, **Email:**, **TIN:** and **VRN:** — taken from your company's record in the ERP. Only the details that have been filled in are printed; if your TIN or VRN is missing, ask your administrator to add it to the company record. |
| Branch name (centred) | The shop or outlet you are working in. |
| **CUSTOMER NAME:** | The customer on the sale, for example *Walk-in Customer*, or *n/a* if no name is available. |
| **RECEIPT NO:** | The number the ERP gave the sale, for example `INV-2026-004218`. This is the unique reference for the sale — quote it on any query or refund. |
| **RECEIPT DATE:** / **RECEIPT TIME:** | When the sale was finalised, as day-month-year and hours:minutes:seconds. |
| **CASHIER:** | The name of the person who rang the sale — also on a reprint (see the note in section 4). |
| **Description · Qty · Amount** | One row per product: the name, the quantity, the line amount including VAT, and a **tax letter** at the end of the row (see below). A long name wraps onto the next line. |
| `@ 1,000.00` under a row | The price for one unit, shown when the quantity is not 1. |
| `less disc 500.00` under a row | A discount taken off that line. |
| **TOTAL EXCL OF TAX:** | The total before VAT. |
| **TAX A-18%** | The VAT charged on standard-rated items, at the rate shown. |
| **TOTAL TAX:** | All VAT on the sale. |
| **TOTAL INCL OF TAX:** | The total the customer owed, with the currency (for example `TZS 25,000.00`). |
| Tender lines | One line per way the customer paid — **CASH**, **CARD**, **MOBILE MONEY**, **CHEQUE**, **VOUCHER** or **POINTS** — with the amount. A split payment shows several. |
| **ON ACCOUNT** | What the customer still owes for this sale, with a line for their signature. |
| **CHANGE** | Shown only when change was given. |
| **YOU SAVED:** | What the offers and quantity prices took off, when your shop uses them. |
| Points and voucher lines | What is left on a voucher, the points earned and the points balance, when your shop uses them. |
| *Thank you!* | The footer. |

**The tax letters.** Each item row ends with a letter that tells you how VAT was applied to it:

| Letter | Meaning |
|---|---|
| **A** | Standard rate — VAT charged (18%). These items make up the **TAX A-18%** line. |
| **C** | Zero-rated — VAT applies at 0%. |
| **E** | Exempt — no VAT. |
| (blank) | An older receipt reprinted from this till, saved before the letters were added, for an item with no VAT. |

> **Note.** Quantities print without decimals for whole numbers (for example `6`) and with decimals for weighed goods (for example `1.255`). They come straight from the finalised sale, so they always match what the customer was charged.

> **Tip.** If the item area shows `(line detail not loaded)` instead of the products, the totals are still correct and the sale is still recorded — only the itemised breakdown could not be fetched at that moment. Reprint it from **Today's sales** (section 4.1) to pull the full detail from the ERP.

An item sold by IMEI / serial number prints its number (**IMEI/SN**) under the line and, when it has a warranty, **Warranty until** with the last day covered. The customer should keep this receipt.

An item sold from a batch prints its **batch number** and **expiry date** under the line. A restaurant receipt also shows the service charge and the delivery fee when there are any. If items came back later, a reprint shows the goods returned.

> **Language.** The receipt prints in English or Swahili, whichever is chosen under **☰ → Language** on this till (Chapter 1).

### 1.2 A sample receipt

This is what a receipt looks like on 80 mm paper (48 characters wide). The company, address and numbers are examples; yours will show your own. On 58 mm paper the same information is squeezed into 32 characters, so long names and large amounts wrap onto extra lines.

```text
             SAMPLE SUPERMARKET LTD
             Plot 00, Market Street
                  Town, Region
                    Tanzania
             Tel: +255 27 275 0000
                TIN: 123-456-789
                VRN: 40-012345-A
               Town Centre Branch
================================================
CUSTOMER NAME:                  Walk-in Customer
================================================
RECEIPT NO:                      INV-2026-004218
RECEIPT DATE:                         02-10-2026
RECEIPT TIME:                           14:07:32
CASHIER:                            Neema Joseph
================================================
Description                      Qty    Amount
Coca-Cola 500ml                    6  6,000.00 A
  @ 1,000.00
Drinking Water 1.5L x 6 (carton)   1  4,000.00 A
  less disc 500.00
Maize Flour 5kg                    1 12,000.00 E
Fresh Milk 1L                      2  3,000.00 C
  @ 1,500.00
================================================
TOTAL EXCL OF TAX:                     23,474.58
TAX A-18%                               1,525.42
TOTAL TAX:                              1,525.42
TOTAL INCL OF TAX:                 TZS 25,000.00
================================================
MOBILE MONEY                           10,000.00
CASH                                   20,000.00
CHANGE                                  5,000.00

                   Thank you!
```

In this example the customer paid TZS 10,000 by mobile money and handed over TZS 20,000 in cash for the remaining TZS 15,000, so TZS 5,000 change was given.

### 1.3 Closing the receipt

When you are done with the receipt, press **Done** (or the **✕** in the top-right corner). This returns you to the register, ready for the next customer. Pressing **Done** does **not** cancel or change the sale — the sale is already recorded in the ERP. It simply puts the slip away.

---

## 2. Printing a receipt

**What it is.** **Print** sends the receipt to the receipt printer attached to your till.

**When it happens.** Press **Print** whenever the customer wants paper — usually straight away, but you can also reprint older receipts later (section 4).

1. With the receipt showing, press **Print** (the printer icon, top-left of the buttons).
2. The receipt prints and you see *Printed.*

| Message | What it means |
|---|---|
| *Printed.* | The receipt went to the printer. |
| *No receipt printer set — configure one in Setup.* | This till has no printer chosen. Sign out, open **Server setup** on the sign-in screen (tap the version text at the bottom seven times), choose the printer, the paper width (**58 mm · 32 cols** or **80 mm · 48 cols**) and the print mode, and press **Test print** to check it. Usually your administrator does this once when the till is installed. |
| *Could not print the receipt.* (or a message from the printer) | The printer did not accept the job. Check it is switched on, has paper and is connected, then press **Print** again. The sale is not affected. |

> **The cash drawer.** If your till is set up to **Open cash drawer after printing**, the drawer opens **once per sale**: on the first print of the sale's own receipt, straight after the sale, so you can put the money in and give change. It does **not** open when you print a second copy, a gift receipt, a reversed sale, or a reprint from **Today's sales** or **Recent receipts** — no money is going in, so the drawer stays shut. If the drawer is not set up to open, use its key or release lever as usual.

> **Paper width.** The screen always shows the 80 mm layout. The printed copy follows the paper width chosen in setup, so on 58 mm paper some lines wrap differently from the screen — the figures are the same.

---

## 3. Gift receipts (hiding prices)

**What it is.** A **gift receipt** is the same receipt with all the money removed. It lists what was bought and how many, but no amounts, unit prices, tax letters, totals, tenders or change.

**Why it exists.** When someone buys a present, they do not want the recipient to see the price. A gift receipt lets the recipient return or exchange the item (your store policy permitting) without learning what was paid.

**How it works.**

1. With the receipt showing, press **Gift receipt** (the gift-card icon).
2. The slip redraws with the prices hidden. Where the totals were, it shows `* gift receipt - prices hidden *`. The receipt number, date, customer and cashier are still shown, so the item can be traced for a return.
3. Press **Print** to print this price-free copy.
4. To bring the prices back, press the same button — it now reads **Show prices**.

> **Note.** Switching to gift view changes only what is shown and printed. It does **not** change the sale or anything in the ERP. You can flip between **Gift receipt** and **Show prices** as often as you like.

---

## 4. Reprinting an earlier receipt

Sometimes a customer comes back later — they lost the slip, the printer jammed, or they need a copy. OrbixPOS gives you three ways to find an earlier receipt. They are in the **Session** menu (press the **☰** button in the top bar).

**The golden rule:** reprinting **never creates a new sale**. It shows the same finalised sale again. The customer is not charged a second time, stock is not touched, and no new receipt number is created. You can reprint a receipt as many times as you need.

| Source | Where it looks | Use it when |
|---|---|---|
| **Today's sales** | The ERP server | You want a sale rung **today at this branch**, even one rung on a different till or by a different cashier. Needs a network connection. |
| **Today's sales** › **Earlier sales** | The ERP server | You want a sale rung at this branch on **any earlier day**, by receipt number or customer name. Needs a network connection. |
| **Recent receipts** | This till only | You want a sale that was rung **on this till**, and you may be offline. Works without the network. |

> **A second print is marked COPY.** Only the first print straight after the sale is the original. Every later print shows `*** COPY ***`: a second press of **Print**, and anything printed from **Today's sales** or **Recent receipts**. This stops one sale from being used for two returns or two claims. Ask for the original, or check the sale on the till, before you take goods back.

> **The CASHIER line on a reprint.** A reprint prints the name of the cashier who **rang** the sale, not the person reprinting it. If you reprint a colleague's receipt, their name appears on the **CASHIER:** line, not yours. On a reprint of an older receipt — one saved on the till before OrbixPOS 1.5.4 — the till may not know who rang it; it then leaves the **CASHIER:** line off rather than print the wrong name. The ERP still records who really made the sale.

### 4.1 Today's sales (look up on the ERP)

1. Press **☰** to open the **Session** panel.
2. Press **Today's sales** (*Look up & reprint a receipt*).
3. OrbixPOS fetches **today's** till sales at **this branch** from the ERP — every sale since midnight on the till's clock, from any till and any cashier at the branch, newest first. It shows the latest 100; press **Load earlier sales** at the bottom for the ones before. Each row shows the receipt number, the time and the name of the cashier who rang it, and the total.
4. Tap the sale you want. The full receipt loads and the receipt screen opens.
5. Press **Print** (or **Gift receipt** then **Print**) as normal.

> **Note.** **Today's sales** needs the network. If the connection is down, use **Recent receipts** instead. If the list shows *No sales at this branch today.*, nothing has been sold at this branch since midnight. A sale from an earlier day is not listed — press **Earlier sales** at the bottom of the box. A sale that has been **reversed** stays in the list, marked **· Reversed** after its receipt number, so a refund never makes a sale disappear from the day; it reprints with the header **Sale reversed** and the `*** REVERSED ***` stamp. If you do not see **Today's sales** in the menu at all, your account is not allowed to look up sales; ask your supervisor.

**A sale from an earlier day.** Type the receipt number (or scan it) in the search box and press **Enter**. If it was not sold today, OrbixPOS looks through earlier days and opens it. You can also press **Earlier sales**, type a receipt number or a customer's name and press **Enter**; each result shows its date. If nothing is found you see *No sale at this branch matches …*: check the number, and ask whether it was bought at another branch. Only till sales of **this branch** are listed.

### 4.2 Recent receipts (this till, works offline)

**What it is.** The last 50 receipts completed **on this till**, kept on the till itself.

1. Press **☰** to open the **Session** panel.
2. Press **Recent receipts** (*Reprint from this device (offline)*).
3. A list headed **Recent receipts (this device)** appears — each row shows the receipt number, the date and time, and the total.
4. Tap the receipt you want. The receipt screen opens.
5. Press **Print** (or **Gift receipt** then **Print**) as normal.

> **Note.** **Recent receipts** only holds sales rung **on this particular till**. If the list shows *No receipts on this device yet.*, this till has not completed any sales since its local history was last cleared. A sale that was reversed on this till opens with the header **Sale reversed** and the `*** REVERSED ***` stamp.

> **Tip.** Reprints from either source open the *same* receipt screen with the *same* buttons, so you can print, switch to a gift receipt, or — if allowed — refund the sale.

---

## 5. Refunding (reversing) a whole sale

**What it is.** A **refund / reverse** cancels an entire sale that has already been recorded. It gives the money back, puts the stock back, and undoes the VAT and revenue in the ERP.

**Why it exists.** Mistakes happen — the wrong item was scanned, a customer changes their mind right after paying, a basket was rung twice. Reversing the sale is the clean, fully-accounted way to put everything back, with a record of who did it, who approved it, and why.

**Who can do it.** A refund always involves a **manager**:

- **A cashier** can start a refund only on a sale rung on **their own** open till session, and a manager must approve it on the spot by typing their username and password at the till. On a colleague's sale the **Refund / reverse** button does not appear at all — fetch a supervisor instead.
- **A supervisor or manager** whose account holds the invoice-void right (by default the **Sales Manager** and **Branch Manager** roles) is the approver. Normally they walk over and approve at the cashier's till. If a supervisor with this right is running a till shift themselves, they see **Refund / reverse** on any sale while their own shift is open, and they are not asked for a second approval. The ERP still accepts the reversal only while the shift that rang the sale is open.

The approving manager must be a **different person** from the one signed in. Nobody can approve their own refund.

### 5.1 How to reverse a sale

1. Open the sale's receipt. This can be the receipt that just appeared after the sale, or one you reprinted from **Today's sales** or **Recent receipts** (section 4).
2. Press **Refund / reverse** (the red button with the undo arrow). It appears only when a refund is allowed — see section 5.2.
3. A box headed **Reverse this sale?** appears: *This voids the whole sale and reverses revenue, VAT, cash and stock. Allowed while the session is open, and it needs a manager.*
4. Type a short **Reason** — what happened, for example "wrong size, customer swap" or "rang twice in error". It goes into the record. (If you leave it blank, the reason is saved as "POS reversal".)
5. Press **Continue**, or **Cancel** to back out.
6. **If you are a cashier**, a **Manager approval — refund** box opens. It says *Reverse this sale and return the money to the customer.* and names the receipt and amount, for example *Receipt INV-2026-004218 — TZS 25,000.00*. The manager types their **Manager username** and **Manager password** and presses **Approve**. You stay signed in — this only checks the manager's authority for this one refund.
7. On success you see *Sale reversed — approved by [manager's name].* (or just *Sale reversed.* when a supervisor did it on their own authority). The receipt header changes to **Sale reversed** and the slip is stamped `*** REVERSED ***`, followed by `Approved by [manager's name]` when a manager approved it.
8. Give the customer their money. The sale's cash automatically drops out of your drawer's expected total, so you do **not** record a separate cash payout for it.

If the manager presses **Cancel** in the approval box, you see *Not approved — the sale stands.* and nothing changes.

> **If the manager's details are refused.** The approval box stays open and shows why — for example *Those details were not accepted. Check the username and password and try again.* or *That user is not allowed to approve this action.* (the user does not hold the refund-approval right, or is the same person who is signed in). The manager can retype, or you can press **Cancel**.

### 5.2 When the Refund / reverse button is available

The **Refund / reverse** button only shows when **all** of these are true:

| Condition | Why |
|---|---|
| Your account may start refunds (the till refund right, held by cashiers by default) **or** approve them (the invoice-void right, held by sales and branch managers) | Without either, the button is hidden. |
| The shift on **this till** is still **open** | The refund comes out of the open drawer. Once the shift is closed, the cash is settled. |
| **For a cashier:** the sale was rung on **your own** open shift. (A supervisor with the invoice-void right skips this check.) | A cashier may only reverse their own sales. On a colleague's sale the button is simply not shown, so nobody calls a manager over for a refund that would be refused. |
| The sale has **not already** been reversed | A sale can only be reversed once. |
| **No item** of the sale has been returned yet (section 6) | After an item return the ERP refuses a whole-sale reverse, so the button is hidden. Use **Return items** for the rest. |

Even when the button shows, the ERP checks again when you confirm:

| The ERP refuses with … | Meaning |
|---|---|
| *You can only reverse sales rung on your own till session. Ask a supervisor to reverse this one.* | A cashier tried to refund a colleague's sale. A supervisor must do it. Normally the till hides the button on a colleague's sale, so you should rarely see this — it can still appear, for example when the till is connected to an older ERP server that does not tell it which shift rang the sale. |
| *This refund needs a supervisor's approval. Ask a supervisor to approve it at the till, then try again.* | The approval did not reach the ERP or was not accepted. Start again from **Refund / reverse**. |
| A message saying the session is not open | The shift that rang this sale has already been closed. It must be cancelled in the back office instead (see below). |
| A message saying the invoice is not a POS sale | The sale was not made at a till; it must be cancelled in the back office. |

In every refused case the sale is left untouched.

> **A sale from a shift that has already been closed.** OrbixPOS cannot reverse it, because the drawer it belonged to is settled. The sale has to be cancelled in the back-office ERP, where the cash difference is handled as a reconciliation matter. Ask your supervisor or store manager.

---

## 6. Returning some items (refund by item)

**What it is.** **Return items** takes back **chosen items** from a sale — one bottle out of a crate, two of five shirts, half a kilo of a weighed item — and gives the customer **their value back in cash** from your drawer. The rest of the sale stands. The stock goes back on the shelf and the ERP corrects the sales, VAT and ledger for just the returned items.

**Why it exists.** Most returns are not a whole basket. Reversing everything and ringing the kept items again worked, but it was slow and confusing at a busy till. **Return items** does it in one step, with the same manager approval as a reversal.

**The rules.**

- The refund is **cash from the drawer**, whether the customer paid by cash, card or mobile money. Your drawer's expected cash drops by the refund automatically — do **not** record a cash payout for it.
- **Money paid by voucher or points never comes back as cash.** It goes back to a voucher or to the customer's points first; only the rest is cash. Points earned on the returned goods are taken back.
- Your company may also let you give the whole refund as a voucher: turn on **Give the refund as a voucher** in the box.
- **Who can do it** is exactly as for **Refund / reverse** (section 5): a cashier on a sale from **their own** open shift, with a manager's approval at the till; a supervisor with the invoice-void right on any sale while their own shift is open, with no second approval.
- **A sale from an earlier shift** can be returned too, if your company allows it (section 6.3).
- It needs the **network** — there is no item return while the till is selling offline.
- **Once any item has been returned, Refund / reverse disappears** from that sale. Return the remaining items with **Return items** instead.
- The refund slip is **not a fiscal receipt**.

### 6.1 How to return items

1. Open the sale's receipt — straight after the sale, or from **Today's sales** or **Recent receipts** (section 4). For a restaurant, open the paid bill under **Orders → Completed today**.
2. Press **Return items** (beside **Refund / reverse**). It shows under the same conditions (section 5.2), plus the till must be online.
3. The **Return items** box lists every item on the sale with how many were **sold**, **returned** and **left**. An item that has already gone back completely shows **Fully returned** and cannot be ticked.
4. **Tick** each item coming back. The quantity starts at everything that is left; use **−** / **+** or type the number. You cannot enter more than is left. Items sold by weight or measure (sold in a fraction, e.g. 1.5 kg) take a fraction; items sold in whole units are returned in whole units.
   For an item sold with an IMEI / serial number, **tick each unit that came back**. Check it against the number on the phone.
5. Type the **Reason** (for example "damaged bottle"). It is required.
6. Check the **Estimated cash refund** (or **Estimated refund**, when part of it goes back to a voucher or points). It is an estimate — the ERP works out the exact amount (to the cent, including any discount and VAT on the line).
7. Press **Return & refund**.
   - **A cashier:** a **Manager approval — item return** box opens. The manager types their username and password and presses **Approve**. If they cancel, you see *Not approved — nothing was returned.*
   - **A supervisor:** confirm with **Return & refund**.
8. On success the box shows, in large type, **Give the customer TZS … in cash from the drawer**, with the refund number (for example **PRT-0001**) and who approved it. **Give the customer exactly that amount** — it is the ERP's figure, not the estimate. If it says **No cash to give back**, everything went back to a voucher or points: give no money. If a **New voucher** is shown, give the customer its code. It is shown only once.
9. A **refund slip** prints automatically (titled `*** REFUND ***`: refund number, original receipt number, items and quantities, amounts, total refunded, reason, cashier, approver, date and time, and a line for the customer's signature). Press **Print slip** for another copy (marked `REFUND - COPY`), then **Done**.

Back on the receipt, a yellow strip shows **Returned: TZS …** with each refund (number, time, amount) and a printer button to **reprint its slip**. **Today's sales** marks the sale **Items returned**.

> **If the till loses the connection while you press Return & refund.** The box says the ERP did not answer and asks you **not to hand over any cash yet**. Press **Retry**: the same request is sent again, and the ERP never refunds it twice. If you close the box instead, reopen the sale from **Today's sales** — a refund that did go through is listed on the receipt.

### 6.2 When items cannot be returned

The box shows the reason instead of the item list, for example when the sale was already reversed, every item has already been returned, the shift that rang the sale is closed, the sale was complimentary, or it was not paid in full at the till (a credit sale). The ERP also re-checks when you press **Return & refund** and may refuse with a message such as *Only 2 of Widget can still be returned.* or *This refund needs a supervisor's approval…* — nothing is refunded in that case.

### 6.3 A sale from an earlier shift or day

Your company decides whether tills may take items back after the shift that sold them has closed, and for how many days. If it does:

1. Find the receipt (**☰** › **Today's sales**, type the number, press **Enter**).
2. If **Return items** shows on it, carry on as in section 6.1. A manager still approves.
3. Give the cash from **your** drawer. The refund counts on **your** shift today. The old shift does not change.

You need an open shift of your own, at the branch that made the sale. **Refund / reverse** is not offered to a cashier here: to give everything back, tick every item.

If **Return items** does not show, or the box says *This sale is too old to return at the till…*, the till cannot take the goods back. Send the customer to the back office.

### 6.4 Goods that come back damaged

Tick the item, then press **Damaged** under it. The customer gets the same money, but the item goes to the branch's quarantine location and cannot be sold again.

If you see *This branch has no quarantine location for damaged goods…*, ask your administrator to add one. Do not return broken goods as normal ones: the till would sell them to the next customer.

### 6.5 Exchanging items

Use this when the customer wants other goods instead of money.

1. **Ring the new items first**, as for any sale, but do not press **Pay**.
2. Open the old receipt (**☰** › **Today's sales**) and press **Return items**.
3. Tick the items coming back and type the reason.
4. Press **Exchange for the basket**. A box shows what the old items are worth, what the new ones cost, and the difference:
   - **Customer pays** — choose **Cash**, **Mobile** or **Card**. For cash, type what you received and the box shows the change.
   - **Customer receives** — the new items cost less. You will give the difference in cash.
   - *Even exchange. No money changes hands.*
5. Press **Confirm exchange**. If you are a cashier, a manager approves.
6. Give the customer the cash shown, if any. The refund slip prints. Press **New receipt** to print the receipt of the new sale.

Everything is saved in one step. If the new sale is refused, for example because an item is out of stock, nothing is returned either and the basket stays on the till. If ERP does not answer, press **Retry**. Do not give any cash and do not sell the basket again until you know the result.

An exchange cannot be put on a customer's account or given as complimentary. A sale that was paid with a voucher or points cannot be exchanged: use **Return items**, then ring the new goods as a new sale. If a medicine or an expired batch in the new basket needs approval, the box asks for it, as at payment.

---

## 7. There is no cash-drawer refund payout

Earlier versions of OrbixPOS let a cashier hand cash back as a **Refund** *cash payout*. That is gone. A refund payout took money out of the drawer on a typed reason alone: the goods stayed "sold", stock was not returned, VAT and revenue were not reversed, and the drawer still balanced — so nobody could see it.

**What to do instead.** Refund the whole sale with **Refund / reverse** (section 5), or only the items coming back with **Return items** (section 6). Both need a manager's approval, and both put the stock back and correct the sales, VAT and ledger. If the sale was rung on a shift that is already closed, send the customer to the back office for a sales return.

> A till that has not been updated yet may still show **Refund** in the **Cash payout** dialog. The server now refuses it with *"A cash refund needs a supervisor. To give a customer their money back, reverse the sale from Today's sales instead."* A supervisor who is allowed to reverse sales can still record one from their own login, and it is recorded with their name.

---

## 8. Quick reference and troubleshooting

| What you see | What to do |
|---|---|
| The **Sale complete** receipt appeared after payment | The sale is recorded. Press **Print** for paper, **Gift receipt** to hide prices, then **Done** to move on. |
| A customer asks for a TRA / EFD receipt | The OrbixPOS receipt is not a fiscal receipt. Issue the fiscal receipt through your shop's EFD/VFD arrangement. |
| A customer wants a present receipt with no prices | Press **Gift receipt**, then **Print**. Press **Show prices** to switch back. |
| A customer lost a receipt from earlier today (any till at this branch) | **☰** › **Today's sales** › tap the sale › **Print**. Needs the network. |
| A customer lost a receipt and you are offline | **☰** › **Recent receipts** › tap the sale › **Print**. Works without the network (this till's sales only). |
| You reprinted a receipt — was the customer charged again? | No. Reprinting never creates a new sale and never charges anyone. |
| *No receipt printer set — configure one in Setup.* | A printer has not been chosen for this till. Set it in **Server setup** on the sign-in screen — tap the version text at the bottom seven times (usually an administrator's job). |
| The company address, TIN or VRN is missing from the receipt | It has not been filled in on the company record in the ERP. Ask your administrator. |
| You need to undo a whole sale and the shift is still open | On the receipt, press **Refund / reverse**, enter a reason, press **Continue**, and have a manager approve it. |
| **Refund / reverse** is missing | Items of the sale were already returned (use **Return items**), the shift that made the sale is already closed (try **Return items**, section 6.3, or the back office), the sale was already reversed, the sale was rung on a colleague's shift (a cashier can only reverse their own — ask a supervisor), or your account has no refund rights (ask a supervisor). |
| *You can only reverse sales rung on your own till session.* | It is a colleague's sale. Ask a supervisor to reverse it. (Rare — normally the button is not shown on a colleague's sale.) |
| *Not approved — the sale stands.* | The approval was cancelled. Nothing changed. |
| Customer wants to return just one item from a bigger sale | On the receipt press **Return items**, tick the item and quantity, enter a reason, have a manager approve, and give the cash shown (section 6). |
| *The ERP did not answer…* after **Return & refund** | Do not hand over cash yet. Press **Retry** — it never refunds twice (section 6.1). |
| A customer brings back something bought on an earlier day | **☰** › **Today's sales**, type the receipt number, press **Enter**. If **Return items** shows, use it (section 6.3). |
| A customer wants another item instead of money | Ring the new item, open the old receipt, **Return items** › **Exchange for the basket** (section 6.5). |
| The goods came back broken | Tick the item and press **Damaged** (section 6.4). |
| The receipt says `*** COPY ***` | It is not the first print. The sale is real, but it may already have been returned: check it on the till. |
| **No cash to give back** after a return | The sale was paid with a voucher or points. The value went back there. |
| A customer wants cash for a gift voucher | The till cannot do this. Send them to the office. |
| You need another copy of a refund slip | Open the sale's receipt; in the **Returned** strip press the printer button beside the refund. |
| You must hand cash back but there is no reversible sale | Ask the back office for a sales return — there is no till refund payout (section 7). |
| The item area shows `(line detail not loaded)` | Totals are still correct. Reprint from **Today's sales** to pull the full breakdown. |

> **Remember the four rules of this chapter:**
> 1. The receipt is built from the **finalised sale** — the ERP's official record. It is an ordinary sales receipt, **not** a TRA fiscal receipt.
> 2. **Reprinting never creates a new sale** and never charges the customer.
> 3. Refunds at the till are always **approved by a manager** (or done by one). A whole sale can be reversed only while its shift is open; items can be returned later only if your company allows it.
> 4. For anything else, reverse-and-re-ring, or ask the back office for a sales return.

---

# Troubleshooting and Good Practice

Even on a good day, a till sometimes hesitates: the network blips, a barcode finds nothing, the printer is out of paper, a screen says you cannot do something. This chapter is your first-aid kit. It is written so that, when a message appears, you can find the exact wording, understand what it means, and know the next thing to press — without calling for help every time. Supervisors and whoever looks after the till PC will find the setup, certificate and printer fixes here too.

It also covers a few **good habits** that keep your drawer clean and your sales safe: ringing one sale at a time, checking the printed total against the screen, and — most important — never re-ringing a sale when you are not sure whether it went through.

> **The golden rule of this chapter.** OrbixPOS is a *till*, not the books. The ERP server is the single source of truth for price, VAT, totals, and your cash variance. Anything you see in money before you take payment is a **preview**. The **receipt of record** is built from the finalised invoice the server sends back. When something looks wrong, the question is almost always "did the server hear me?" — and this chapter shows you how to find out safely.

At the end of the chapter, **Quick reference — symptom to fix** lists every problem in one table.

---

## How OrbixPOS tells you something went wrong

**What it is.** Whenever the till asks the server to do something — sign you in, load tills, ring a sale, close a session — the server answers. If the answer is anything other than "done", OrbixPOS shows you a short message:

- on the **Sign in** screen, as a red banner above the **Sign in** button;
- on the **Payment** screen, as a yellow banner (outcome unknown) or a red banner (refused);
- on the **Open shift** screen, as an amber strip for a warning that does not stop you;
- everywhere else, as a small notice (a **toast**) near the bottom of the screen for a few seconds — dark for a problem, green for success.

**Why it exists.** You should never have to read a technical error code. When the server explains *why* it refused something — "this product has no price", "this till already has an open session" — OrbixPOS shows you the server's own words. When it has no explanation, the till shows a plain sentence based on what kind of failure it was.

**How to use it.** Read the message, find it in the tables below, take the matching action, and try again. If you ever see raw code or a long block of technical text, note it and report it — that is a fault, not a normal message.

> Most failures are *transient* — a brief hiccup that fixes itself on the next try. The tables below tell you which ones to simply retry, which need you to change something, and the one case (an **unknown outcome**) where you must **not** start over but press **Retry this sale**.

---

## Cannot reach the server

**What it is.** OrbixPOS holds no data of its own. Every action travels over your network to the ERP server. If the till cannot reach that server — the network is down, the cable is out, the address is wrong, the server's certificate is not trusted, or the server itself is off — nothing can be rung.

**When you see it.** On the **Sign in** screen, or as the toast **Cannot reach the ERP. Check the connection and host.** during the day. In **Setup & diagnostics**, **Test connection** shows **Could not reach the ERP at this host.**

**How it works.** OrbixPOS reaches the server at a single address called the **ERP host** — the scheme and server only, for example `http://192.168.1.10:8081` or `https://erp.yourshop.co.tz`. The till adds `/api/v1` itself. **Setup & diagnostics** lets you check that address with **Test connection**.

### Check the server, step by step

1. If you are signed in, sign out (your shift stays open). **Setup & diagnostics** is only on the sign-in screen.
2. On the **Sign in** screen, open **Server setup**: after a *Cannot reach the ERP* message a **Server setup** link appears below **Sign in**; otherwise tap the version text at the bottom of the sign-in screen (for example *OrbixPOS 1.7.2+17*) **seven times** in quick succession.
3. Look at the **ERP host** field. It should hold exactly the address your administrator gave you.
4. Click **Test connection** and read the coloured result:

| What you see | What it means | What to do |
|---|---|---|
| **Reachable — ERP is UP.** (green) | The till reached the server and the server is healthy. | Click **Save**, then sign in as normal. |
| **Reached host, status unclear.** (red) | *Something* answered at that address, but not a healthy ERP. | The server may be starting up. Wait a minute and test again. If it persists, the address or port may point at the wrong program — check with your administrator. |
| **Could not reach the ERP at this host.** (red) | No ERP answered at that address. | Work through the checklist below. |

5. When the result is green, click **Save**. To leave without changing anything, click **Cancel**.

> **Just after an update?** An updated till keeps its **old** server address. If the server has moved, change the **ERP host** here on every till, one by one.

### If "Test connection" stays red

| Check | What to do |
|---|---|
| **The address ends in `/api/v1`** (or any other path). | Remove it. Type only the scheme and server, for example `http://192.168.1.10:8081`. The till adds `/api/v1` itself, so typing it gives `/api/v1/api/v1` and the test fails. |
| **The address has a typo**, or a wrong port. | Compare it character by character with the one your administrator gave you. A single wrong digit fails. |
| **`http` vs `https`.** | Use exactly the scheme your administrator gave you. A server that expects `https://` will not answer `http://`, and the other way round. |
| **The address is `https://` and the server uses its own private certificate.** | The till must be told to trust the server's certificate authority. Put the root certificate file in the `certs` folder beside `pos_app.exe` (or name it `erp-ca.pem` beside it) and **restart OrbixPOS** — see *Getting Started* (Chapter 1), **Trusting Your Server's Certificate**. |
| **The certificate file is in place, but it still fails.** | Make sure you restarted OrbixPOS after adding it. Make sure the ERP host uses the server **name** the certificate was issued for, not its IP address. If the server was rebuilt recently, its certificate authority may have changed — ask for the new root certificate. |
| **The device is off the network**, or on the wrong Wi-Fi. | Check the network cable or Wi-Fi. Can other things on this device reach the network? |
| **The ERP runs on another PC, but the host says `localhost`.** | `localhost` means "this PC". Replace it with the server's address. |
| **Everything looks right but it still fails.** | The server itself may be down. Note the time and tell your supervisor or administrator — this is not something you can fix at the till. |

> **Certificate problems look like network problems.** When the till does not trust an `https://` server, it usually reports **Could not reach the ERP at this host.** or **Cannot reach the ERP. Check the connection and host.**, and sometimes **The server certificate was rejected.** If a till that worked over `https://` suddenly stops while other devices still reach the server, suspect the certificate first.

---

## Sign-in problems

| What you see | What it means | What to do |
|---|---|---|
| A red banner saying your details were not accepted, or your account is locked | Wrong username or password, or the account is locked or disabled. | Re-type carefully (mind Caps Lock). If it persists, ask your administrator. |
| **Cannot reach the ERP. Check the connection and host.** | The till cannot reach the server. | See **Cannot reach the server** above. |
| **The server did not respond in time. The request may or may not have completed.** | The network or server is slow. | Wait a moment and try again. |
| **This user is not assigned to any company.** | Your account is not attached to a company yet. | Ask your administrator. |
| **No branches found for …** | Your company has no branch the till can use. | Ask your administrator. |
| **You do not have permission for this action.** straight after **Sign in** | Your account lacks one of the basic rights the till needs to start (for example, to see your branch). | Ask your administrator to check your role. |
| Amber strip: "Using branch … — we couldn't confirm your usual branch. Check this is correct before selling." | The till could not confirm your usual branch and picked another. | Check the branch named is the shop you are in. If not, sign out and ask your administrator before selling. |

### Your session has expired / you were signed out

**What it is.** When you sign in, the server gives the till a time-limited pass, which the till renews quietly in the background while you work. If the server refuses to renew it — for example the server ended it, or your account was changed — you are returned to the **Sign in** screen with **Your session ended. Please sign in again.** (or **Your session has expired. Please sign in again.**). If the server simply does not answer — a network drop, or the server restarting or busy — you are **not** signed out: you see **Cannot reach the ERP. Check the connection and host.**, and the till carries on as soon as the server answers again.

**What to do.** Sign in again. Nothing you finalised is lost, and **your shift is still open** — OrbixPOS takes you straight back to your register in it. A basket you had not yet paid for is cleared, so re-ring those items.

**If it keeps happening.** The usual cause is the **same username signed in somewhere else** at the same time — on another till, or in the ERP in a web browser. The server allows each sign-in pass to be renewed only once; when two places renew the same one, it treats that as a stolen sign-in and ends the session everywhere. Give each person their own username, and sign out of the ERP in the browser before using that username on a till. If it still happens, ask your administrator to check the ERP server's log.

> **Only one OrbixPOS at a time.** Opening OrbixPOS while it is already running brings the open till to the front instead of starting a second copy. Two copies on one computer would share one sign-in and end each other's sessions.

> A sign-in ending is not the same as your *cash session* (your shift) closing. Your shift stays **open** on the server until you count the drawer and close it.

---

## Shift and till problems

### The shift will not open

| What you see | What it means | What to do |
|---|---|---|
| **Pick a till first.** | No till tile was selected. | Click a free till (green dot), then **Open session**. |
| **This till already has an OPEN session.** | Someone opened a shift on that till moments ago. | Click **Refresh**, then pick a free till. |
| **No active tills on this branch yet.** | No till is set up or active for your branch. | Ask your store manager to create or activate one (managers see **New till**). |
| An error in the till list, with **Retry** | The till list could not be loaded. | Click **Retry**. If it keeps failing, see **Cannot reach the server**. |
| **You do not have permission for this action.** | Your account may not open shifts. | Ask your administrator. |

### The till is stuck "in use"

| What you see | What it means | What to do |
|---|---|---|
| Your till shows **· Your shift** with an amber dot | You still have a shift open there — usually because the app was closed, the PC restarted or the power failed mid-shift. | Click it, then **Resume shift** to carry on, or **Close shift** to count the drawer and close it. |
| A dialog **Couldn't reopen your shift** | The till could not reopen your shift. Nothing is lost. | Ask a supervisor for session access, or choose **Close shift** to count up. |
| A dialog **Your shift** saying it "could not load it just now" | The till knows the shift is yours but could not load it. | Click **Refresh** on the Open shift screen and try again. |
| A faded tile with a colleague's name and a red dot; **Till in use** | Another cashier has a shift open on this till. | Use another till, or ask that cashier to close their shift. If they are not available, a **branch manager** or administrator closes it in the ERP (**POS Sessions**) after counting that drawer. Then click **Refresh**. |
| Amber strip: "We couldn't check whether you already have a shift open…" | The till could not look up your open shift when you signed in. | If a tile shows **· Your shift**, click it and **Resume shift**. |

> **Shifts never close themselves.** Only a counted close ends a shift, so a till stays "in use" until someone counts its drawer. This is deliberate — it stops the system ever inventing a cash count.

### Other shift problems

| What you see | What it means | What to do |
|---|---|---|
| The **Session** chip shows **—**, and the menu says "Shift figures unavailable — reconnect to refresh." | Your shift was reopened without its details (no permission to view sessions, or the network was down at that moment). | You can keep selling. The figures come back once the till can read the session; ask a supervisor if your account should be allowed to view sessions. |
| After **Close session**, you are still on the register and sales are refused | The session is CLOSED — no more sales can go on it. | If you are a supervisor, carry on with **Reconcile (Z-read)**. Otherwise **Sign out**; when you sign in again, the **Open shift** screen lets you start a new shift. |
| **Session must be CLOSED before reconciliation.** | You tried to reconcile an open session. | Close it (count the drawer) first. |
| **You already have a shift open on ….** when you open a shift | One person can have only one open shift. | Close the shift on the till named in the message first. |
| **You cannot confirm your own shift. Ask a supervisor to confirm it.** | The person who worked a shift may not confirm its cash. | A supervisor confirms it in the ERP. A one-person shop can ask the office to allow it. |
| **Give the reason for the cash difference (at least 3 letters).** | The drawer was short or over by more than your company allows without a reason. | Type what happened, then **Reconcile**. |
| **Safe drop** and **Add float** are missing from the menu | No safe is set up for this till. | Ask your manager to set the safe on the till in the ERP. |
| **Finish this first** | An earlier entry (a safe drop, deposit, tip, voucher or debt payment) got no answer. | Press **Send again**. It is never recorded twice. |
| A message that the session "has been reconciled — open its Z-read for the final figures" | X-read is not available after reconciling. | Use **Z-read (reprint)** instead. |
| **Enter the counted cash.** / **Count the drawer and enter the cash total.** | The count field was empty. | Type the counted amount. |
| **Enter an amount.** / **Say what the cash is for (at least a few words).** | A cash payout or till expense is missing its amount or reason. | Fill in both. |
| A **Manager approval — cash payout** or **Manager approval — till expense** box opens | Cash leaving the drawer needs a manager. | Ask a supervisor or branch manager to type their own username and password and press **Approve**. |
| The X-read has no **Expected cash** line, or the closed session shows only **Counted** | Blind cash-up: a cashier does not see the expected figure or the variance. | Nothing is wrong. Count honestly; the supervisor sees the result when they reconcile. |
| **Choose or type a category (2 to 40 letters).** | A till expense has no category, or a very long one. | Tap a quick choice (**Transport**, **Cleaning**, …) or type a short category. |
| **Till expense** is missing from the Session menu | Your account is not allowed to record till expenses. | Ask your supervisor how the expense should be recorded, or ask your administrator to review your role. |

---

## You do not have permission

**What it is.** OrbixPOS shows actions based on what your account is allowed to do. A cashier can sell and open and close their own shift. Reconciling (the Z-read), approving refunds and large discounts, and creating tills need higher rights, usually a supervisor or store manager.

**Why it exists.** This separation protects the business: the person who counts the drawer should not necessarily be the person who posts the variance to the books, and not everyone should be able to reverse a completed sale.

**How it shows.**

- **Hidden actions.** An action your account may not use is simply **not shown** — for example **Reconcile (Z-read)** is missing from a cashier's Session menu, and **New till** is missing from the Open shift screen. That is by design, not a fault.
- **Manager approval.** Some actions stay visible but ask a manager to approve at the till: a **Manager approval — …** dialog asks for the manager's username and password (X-read for a cashier who may not view sessions, printing the Z-read for someone who may not reconcile, a cashier's refund, large discounts, cash in or out of the drawer, credit over the limit, expired stock, leaving an unfinished sale unresolved). A supervisor who holds the right for the action is not asked — they are the manager the dialog looks for.
- **A refusal.** You click something and see **You do not have permission for this action.**

| What you see | What to do |
|---|---|
| An action is missing from the menu | Your account does not have that right. Ask a supervisor to do it, or ask your administrator to review your role. |
| **You do not have permission for this action.** | The server refused this action for your account. Do not keep retrying — ask your administrator to review your role. |
| **That user is not allowed to approve this action.** (in an approval dialog) | The manager's password was right, but they do not hold the right for this action — or the person signed in tried to approve their own action. A **different** person with the right must approve. |
| **Those details were not accepted. Check the username and password and try again.** | The manager mistyped. Only the password is cleared; retype it. |
| **Too many failed approval attempts. Please wait a moment and try again.** | Several wrong attempts in a row. Wait, then try again. |
| **That approval was not accepted. Ask a supervisor who can reconcile the till.** | A drawer report was approved by someone who may not approve drawer reports. Ask a supervisor who can reconcile. |
| **Not approved — the sale stands.** | A refund was cancelled or not approved. The sale is unchanged. |

> **Who can print the Z-read.** A user who is allowed to reconcile tills (a Branch Manager, by default) prints the Z-read straight away — no approval dialog, because they are the manager it would ask for. Anyone else, for example a cashier printing a **Z-read (reprint)**, sees the **Manager approval — Z-read** dialog and needs a manager — a different person who may reconcile tills — to approve the print. If no such manager is at the till, read the Z-read on screen; while the reconciled shift is still on the till (before **Finish shift**), **Z-read (reprint)** lets you print it once a manager arrives, and after that the Z-read can be viewed in the ERP.

---

## A sale is refused or its outcome is unclear

### Slow network or a "blip" mid-sale — the unknown outcome

**What it is.** Sometimes a sale leaves the till and the answer never comes back — the network stalls, the server is slow, or it reports an error after it may already have saved the sale. The sale **may** have been recorded, or **may** not have. The till genuinely does not know which.

**Why this is special.** This is the one situation where the obvious move — "it failed, let me ring it again" — is dangerous, because if the first attempt *did* go through, ringing it again would charge the customer twice. OrbixPOS is built so that, as long as you retry the *same* sale, this cannot happen.

**When you see it.** You press **Complete sale**, and instead of a receipt a yellow banner appears in the **Payment** window:

> **No answer from the ERP, so we cannot tell whether this sale went through. Press Retry — it is safe. If the sale was already recorded you will get that same receipt back, never a second charge.**

The big green button changes to **Retry this sale**. If the server did give a reason, it is shown in smaller text underneath, starting **The ERP said:**.

**What to do.**

1. Do **not** close the window and do **not** start a new sale.
2. Press **Retry this sale**.
3. The receipt appears — either the original or the newly recorded one. You are done.
4. If it is still unclear, wait a few seconds for the network to settle and press **Retry this sale** again. It is always safe.
5. If it keeps failing with the same **The ERP said:** reason, retrying will not fix it — that reason must be fixed first (for example a product with no price must be priced in the ERP). Show the message to your supervisor.

> **Warning.** Never react to an unknown outcome by clearing the basket and ringing the items again as a brand-new sale. That is the *only* way to double-charge — and **Retry this sale** exists precisely so you never have to.

### The "Unfinished sale" prompt

**When you see it.** When the register opens, or when you press **PAY**, a dialog titled **Unfinished sale** says a sale "was interrupted before we knew whether it went through". This happens after the app was closed, the PC restarted or the power failed mid-sale, or after you closed the Payment screen while the outcome was unknown.

**What to do.** Press **Check sale**. It only asks the ERP what happened — it charges nothing.

| What the till says next | What to do |
|---|---|
| **That sale went through as …** and the receipt | It was recorded. Give the customer the receipt if they are there. Do **not** ring it again. |
| **Nothing was recorded** | The customer was not charged. If they are still there, press **Complete the sale** (safe — it can never charge twice). If they left, press **Discard**. |
| **That sale is still going through. Give it a moment, then check again.** | Wait a few seconds, then **Check sale** again. |
| **Cannot reach the ERP to check. Try again when the connection is back.** | Fix the connection (see **Cannot reach the server**), then check again. |
| **Still no answer from the ERP. Check the connection and try again.** | The completion attempt got no answer. Check the connection and try again. |
| **That basket is too old to complete. Nothing was charged — ring it again.** | The sale waited too long. Nothing was charged; ring it again as a new sale. |

**Not now** leaves the question open, and the till will not take another payment until it is settled. **Leave unresolved…** gives up without an answer; it needs a manager's approval, is recorded on the ERP, and the till then tells you to check **Today's sales** before ringing those goods again.

### The sale was refused

**When you see it.** A red banner in the **Payment** window shows the server's reason, followed by **Nothing was charged. Fix it and try again.** The basket is still there.

| Typical reason | What to do |
|---|---|
| The session is not OPEN | Your shift was closed. You cannot sell on it — sign out and open a new shift. |
| An item is out of stock, or below the allowed price | Follow your shop's procedure; a supervisor may need to adjust stock or price in the ERP. |
| A discount is larger than you may give | Press **Get manager approval for the discount** on the banner; a manager approves in the dialog and the sale retries. |
| **No sales agent could be determined for this sale…** | See **"No sales agent could be determined"** below. |
| The payments do not cover the total | The server's total is higher than the payments you added. Add a tender for the difference. |
| The customer's credit limit has been reached | Take more money now, or press **Get manager approval to go over the limit**. |
| *Batch … has expired … A manager must approve the sale.* | Look at the pack. Take one with a good date, or press **Get manager approval to sell expired stock**. |
| *Batch … has expired … It cannot be sold.* | Take it out of the sale and tell your supervisor. |
| *Batch … has only … in stock here.* | Choose **Automatic** or another batch, or lower the quantity. |
| *… is sold out.* / *Only … left of ….* | The kitchen has finished it. Offer something else, or lower the quantity. |
| A medicine needs a prescription, a reason or a second person | Press **Check the medicines** and complete the window (Chapter 4). |

### Messages about payments, points, vouchers and customer accounts

| What you see | What to do |
|---|---|
| *Sale not completed — no payment reference. Press Complete sale when you have it.* | Get the transaction number from the mobile money message, press **Complete sale** and type it. |
| *The price changed. The new total is …. Take the payment again.* | An offer or a price changed. Tell the customer the new total and take the payment again. |
| *The price could not be checked. Try again.* | The connection dropped for a moment. Wait and try again. |
| *Remove the bill discount: it needs internet.* | The till is offline. Remove the discount, or wait for the connection. |
| *Points and vouchers need internet.* | Take another payment, or wait. |
| *Choose the customer to use points.* | Close the payment screen, choose the named customer and press **PAY** again. |
| *Use at least … points.* / *No more than … points can be used here.* | Type a number inside the limit. |
| *No voucher has that code. Check it and try again.* | Read the code again. If it still fails, send the customer to the office. |
| *This voucher ended on ….* / *… was cancelled.* / *Nothing is left on this voucher.* | It cannot be used. Take another payment. |
| *This customer has no credit account, so they pay in full.* | Take full payment. The office opens credit accounts. |
| *This customer's account is on hold. Take full payment.* | The office stopped credit. No approval at the till can change it. |
| *Choose a named customer to see their account.* | The sale is on the walk-in customer. Choose the person first. |
| *Credit and debt payments need the till to be online.* | Wait for the connection. |

### Messages in the restaurant and the pharmacy

| What you see | What to do |
|---|---|
| *No internet. Use the main till.* | Only the main till works with orders now. Take the order there. |
| *This needs the internet.* / *Not possible without internet.* | Wait for the connection. |
| **Orders the server did not take** | An order made offline was refused. Open **Details**, read the reason and call a manager. |
| *Give the deposit back first, then cancel.* | A booking with a deposit cannot be cancelled. Use **Give the deposit back**, then cancel it. |
| *Only … is waiting for this waiter.* / *No tips are waiting to be paid.* | You typed more than the waiter's tips, or they have been paid already. |
| *No rider has money to bring.* | All deliveries are paid, or they were not marked as sent out. |
| *You cannot open prescriptions. Ask a pharmacist.* | Your login has no right to prescriptions. |
| *The next supply is not due yet…* | It is too early for this repeat. |
| *… is a controlled medicine. It cannot be sold without internet.* | Take it out of the sale. |

**"… is not sold at this branch."** when completing a sale or adding to a restaurant order: the item is not on this branch's menu (usually a till that had not refreshed yet). Remove it from the sale. If it should be sold here, ask a manager to turn it on for your branch. Prices also follow your branch: an item can cost more or less here than at another branch.

### "Select a customer before completing the sale."

**What it is.** Every sale needs a customer. Normally the till uses your company's walk-in (cash) customer automatically. If it could not find one, it asks you to choose.

**What to do.** In the **Customer** list that opens, pick the walk-in / cash customer (shown with **· Walk-in**) or the named customer, then carry on. If the list is empty or this happens on every sale, tell your supervisor — the walk-in customer may be missing in the ERP, or your account may not be allowed to see customers.

### "No sales agent could be determined"

**What it is.** Every sale is credited to the person signed in, through their own sales-agent record. Nobody has to set this up: if you have no record yet, the system creates one for you on your first sale. So this message is rare — a sale is refused only when that cannot happen, for example because you are signed in on the super-admin account, your account is not an active member of this company, or your sales-agent record was archived.

**When you see it.** The red banner reads **No sales agent could be determined for this sale. Select a sales agent, or ask an administrator to link an internal sales agent to your user account before ringing sales.** — or **Your sales agent record is no longer active, so sales cannot be recorded under it. Ask an administrator to reactivate your sales agent.**

**What to do.**

1. Note the message exactly as shown, and stop trying to ring on this account — pressing **Complete sale** again will fail the same way.
2. If you are signed in with a shared or admin account, sign out and sign back in with your own cashier account. The **super-admin** account is not a salesperson and cannot ring sales.
3. Otherwise show the message to your administrator. If it says your sales agent is **no longer active**, they reactivate it; if it says no sales agent could be determined, they check that your user account is active in this company. Once that is done, sign in and ring as normal.

### "Tendered … is less than the total …"

**When you see it.** A toast such as **Tendered 8,000.00 is less than the total 12,500.00.** when you press **Complete sale** without covering the full amount. (If you entered a single amount without using **Add tender**, it adds "Use Add tender to split, or key the full amount.")

**What to do.** Look at **Total** and **Paid**, then add more tender — choose the tender type, enter the amount (or leave it empty to add the remaining balance) and press **Add tender**, or use a quick-cash button such as **Exact**. When **Paid** covers **Total**, press **Complete sale**.

### Age not verified stops a sale

**What it is.** Age-restricted products (for example alcohol or tobacco) carry a small amber **18+** or **21+** marker. Pressing **Complete sale** on a basket with one opens the **Age-restricted items** dialog.

**What to do.** Check the customer's age (ask for ID if in any doubt). If they qualify, press **Age verified**. If not, press **Cancel** — the till shows **Sale stopped: age not verified.** — then remove the restricted line and complete the rest of the sale.

> **Warning.** Pressing **Age verified** is a statement that you checked. Never press it just to clear the dialog. **Cancel** always stops the sale, whoever is signed in. (An account with the age-override right also sees **Override without check**, which completes the sale without the age confirmation — use it only when your shop's policy allows.)

---

## Scanning and search problems

### A scan or search finds nothing

**What it is.** In the Supermarket register, the field at the top — **Scan a barcode or search by code / name…** — is how you add items. For something that looks like a barcode, the till first looks up the barcode (including weight barcodes); then it searches the catalogue, where an exact product code wins, a single match is added at once, and several matches open a list to pick from.

| What you see | What to do |
|---|---|
| **No match for "…".** after a scan | Scan again — the first read may have been partial. Hold the scanner steady and aim at the whole barcode. |
| **No match for "…".** after typing | Check for a typo. Try part of the **product name** instead. |
| **Can't reach the ERP — check the connection.** after a scan or search | The till could not reach the ERP at that moment; the product may well exist. Check the network cable or Wi-Fi and try again. If it keeps happening, see **Cannot reach the server**. |
| A drop-down list of items appears | Several products matched. Click the right one (or use the arrow keys and **Enter**). |
| The item is found by name, but its barcode always says no match | The barcode is not registered against the product in the ERP — sometimes it was typed into the product's code instead of its barcodes. Tell your supervisor; master-data staff need to add the barcode to the product. Meanwhile, add the item by name. |
| **… is sold in whole …, so its price label cannot be used.** | The label carries a price, but the item is set up to sell in pieces. Search for the item by name and key the quantity. If it should sell by weight, ask your administrator to set its unit to kilograms. |
| Still nothing for an item on the shelf | The product may not be in the catalogue. Tell your supervisor. |
| **This item is not sold at this branch.** | The item exists, but your branch does not sell it — each branch can have its own menu. The till only shows this branch's items. If it should be sold here, a manager ticks **Sold here** for your branch in Product Master (or OrbixHQ, Edit item). |

### The scan adds the wrong item

**Symptom.** After a scan the search list stays open over an empty box, and the *next* scan adds the **previous** item again instead of the one you just scanned.

**Cause and fix.** This was a fault in OrbixPOS versions before **1.5.2**, fixed in 1.5.2. To see which version your till runs, look at the bottom of the sign-in screen or at the bottom of the **Session** menu (for example **OrbixPOS 1.6.0+13**). Ask whoever looks after the till to upgrade (see *Getting Started*, Chapter 1, **Installing OrbixPOS**). Until then, check each line after scanning and remove any wrong line with the **×** on its row.

### The scanner is a "keyboard wedge" — keep the field focused

**What it is.** The barcode scanner behaves like a fast keyboard: when you scan, it *types* the barcode into whatever field has the cursor, then presses Enter.

**Why it matters.** The **search field must hold the cursor** for scanning to work. If the cursor is somewhere else — say you just used the number pad, or a dialog is open — a scan lands in the wrong place or does nothing. The Supermarket register puts the cursor back in the search field after each item, after a quantity change and after payment, but if you click elsewhere you may need to click back.

| What you see | What to do |
|---|---|
| You scan and nothing happens | Click once inside the search field, then scan again. |
| The barcode digits appear in the number pad or another box | Clear that box, click the search field, and re-scan. |
| A scan lands in an open dialog | Finish or close the dialog first, then scan. |

---

## Printer and cash drawer problems

A **Windows** till prints to the printer chosen in Setup. An **Android** device prints to a printer that is paired by Bluetooth. The web version cannot print. The printer, paper width, print mode and drawer option are set in **Setup & diagnostics** on the sign-in screen (see Chapter 1). To change them mid-shift, sign out (your shift stays open), change them, **Save**, and sign in again.

| What you see | Cause | What to do |
|---|---|---|
| **No receipt printer set — configure one in Setup.** | No printer is chosen in Setup. | Sign out → **Server setup** (tap the version text seven times) → choose the **Printer** → **Test print** → **Save** → sign in. The sale itself is complete; reprint it afterwards. |
| **Choose a printer first.** (on **Test print**) | The **Printer** box is **— none —**. | Pick the receipt printer from the list. |
| **No printers detected (Windows desktop only).** | No printer is installed in Windows, or you are on the web version. | Install the printer in Windows (with its driver), then close and reopen **Server setup** so the list refreshes. On an Android device, pair the printer in Android's **Bluetooth** settings and allow **Nearby devices** (Chapter 1). |
| **Cannot open printer "…". Is it installed and online?** | The printer was removed or renamed in Windows, or is switched off. | Switch it on and check its cable. If it was reinstalled under a new name, choose it again in Setup. |
| **Printer "…" did not accept the job (offline or out of paper?).** | The printer is offline, out of paper, or its cover is open. | Load paper, close the cover, switch it on, then press **Print** again. |
| **Printer "…" did not start the page.** / **Failed to send the receipt to "…".** | The printer stopped part-way. | Check the printer, clear any stuck jobs in Windows, and print again. |
| **Could not print the receipt.** / **Could not print the report.** / **Could not print the test receipt.** | An unexpected printing problem. | Try **Test print** in Setup. If it fails too, restart the printer and the till PC. |
| **Receipt printing is only available on the Windows desktop app.** | You are on the web version. | Print from a Windows till or an Android device, or reprint later from **Recent receipts** / **Today's sales** there. |
| The receipt prints strange symbols, stray letters at the start, or a page of rubbish | **Thermal (ESC/POS + cut)** mode is sending printer commands to a printer that does not understand them (an office laser or inkjet printer, for example). | Set **Print mode** to **Plain text**. If the printer still prints nothing useful, it cannot take raw text through its driver — ask your supplier for a receipt printer, or install it with the Windows "Generic / Text Only" driver. |
| Lines wrap, totals break onto two lines, or the receipt looks squashed into the left half | The **Paper width** setting does not match the paper. | Choose **80 mm · 48 cols** or **58 mm · 32 cols** to match the roll, then **Test print**. |
| Accented letters or symbols print as **?** | Receipts print plain letters, digits and punctuation only. | Expected. Names with special characters print with **?** in their place. |
| The receipt prints in the wrong language | The till's **Receipt language** is set to the other one. | **☰ → Language**, choose it and **Save**. It is set on each till. |
| The receipt says `*** COPY ***` | It is not the first print of that sale. | Nothing is wrong. Only the first print, straight after the sale, has no mark. |
| The paper is not cut | **Plain text** mode does not cut, or the printer has no cutter. | Use **Thermal (ESC/POS + cut)** with a thermal printer that has a cutter. |
| The cash drawer does not open after a sale | The drawer option is off, the mode is **Plain text**, the drawer cable is not in the printer's drawer port, or you did not press **Print**. | Tick **Open cash drawer after printing** with **Thermal (ESC/POS + cut)** mode, check the cable, and **Test print**. The drawer opens only when a sale's receipt prints — use the drawer key if you are not printing. |
| The drawer does not open on a reprint, a gift receipt, a second copy or a reversed sale | By design. The drawer opens only once per sale: on the first print of the sale's own receipt, straight after the sale. A reprint from **Today's sales** or **Recent receipts**, a gift receipt, a second copy and a reversed sale put no money in, so the drawer stays shut. Drawer reports (X-read, Z-read) never open it either. | Nothing to fix. If you genuinely need the drawer open, use the drawer key and follow your branch's cash-handling rules. |
| There is no **Print** button on the X-read or Z-read | You are on the web version. | Use a Windows till or an Android device to print reports. |

> A printing problem never affects the sale. The sale is already complete on the server, and the receipt is saved on this device — reprint it from **Recent receipts** or **Today's sales** once the printer is fixed.

---

## Customer display problems

A customer display works on the **Windows** till only and is set in **Setup & diagnostics** (see Chapter 1). To change it mid-shift, sign out (your shift stays open), change it, **Save**, and sign in again.

| What you see | Cause | What to do |
|---|---|---|
| The display is blank, or stops during the day | It has no power, its cable is loose, or it was switched on after the till. | Check the power and cable, then add an item. OrbixPOS tries again by itself every few seconds; there is no need to restart it. |
| **Could not reach the display on COM….** (on **Test display**) | The port is wrong, unplugged, or used by another program. | Check the cable and the port in Windows **Device Manager**. Close the display maker's own test program and any old till program. |
| The test is sent but the display stays blank | Wrong port, speed or command set. | Try **2400** and **9600** first, then the other speeds, then the other ports. On a text display also try the other **Command set** choices. |
| The display shows rubbish or odd digits | Wrong speed or type. | Change **Speed (baud)**. On a numbers display, untick **Use the TOTAL and CHANGE lights** and test again. |
| **No COM ports found…** | Windows does not see the display. | Plug it in, install its USB driver, then open Setup again. |
| The port changed after moving the USB cable | Windows gives each USB socket its own COM number. | Choose the new port in Setup, or put the cable back in the old socket. |
| A numbers display goes blank during a sale | An item has no price yet, or the amount is too long for 8 digits. | Read the total from the till's screen. The display never shows part of an amount. |

> A display problem never affects the sale. The till does not wait for the display, so keep selling and fix it when the queue is gone. The amounts on the till's screen are the ones to go by.

---

## Reprinting a receipt (and why it never makes a new sale)

**What it is.** You can reprint any receipt without creating a new sale. There are two sources, both in the **Session** menu (the **☰** icon in the top bar):

- **Recent receipts** — the last 50 receipts saved on **this device**. Works even when the network is down. Click one to open it, then **Print**.
- **Today's sales** — today's till sales at **this branch**, looked up from the **server** (needs the network, and the right to view sales invoices). It lists every sale since midnight, from any till at the branch, newest first, each with its time and the cashier who rang it; a reversed sale stays in the list marked **· Reversed** and reprints as REVERSED. Click one to open it, then **Print**. Use this to confirm that a doubtful sale really went through before you consider ringing it again. If it reads **No sales at this branch today.**, nothing has been sold at the branch since midnight.

A reprint prints the name of the cashier who **rang** the sale on its **CASHIER:** line, not yours. (A reprint of an old receipt saved before OrbixPOS 1.5.4 may leave the **CASHIER:** line off.) A reprint never opens the cash drawer.

**Why it matters.** Customers ask for a second copy; a receipt jams; you need to confirm a sale posted. Reprinting only re-shows or re-prints an existing receipt. It can **never** post a new sale or charge anyone again.

> **Refunds.** OrbixPOS reverses a **whole** sale (the **Refund / reverse** button on a receipt, while the session is open; a cashier needs a manager's approval). A cashier sees the button only on sales rung on their own open shift — on a colleague's sale it is not shown, so ask a supervisor. To give back only some items, use **Return items** on the receipt (chosen items and quantities, same manager approval; the money is cash, except what was paid by voucher or points, which goes back there); after an item return, **Refund / reverse** is no longer offered for that sale. There is no cash refund payout at the till; anything the till cannot reverse goes to the back office as a sales return. See Chapter 6.

---

## Good habits that prevent problems

### One sale at a time

Finish the sale in front of you — ring, take payment, hand over the receipt — before starting the next. OrbixPOS stops you from switching register **mode** while a sale is in progress (**Finish or clear the current sale before switching mode.**). Treat that as a reminder of the habit.

### Verify the printed total matches the screen

The money you see while building a basket is a **preview**. It is worked out the same way as the receipt — for the chosen customer's prices and with discounts taken off the same way — so the two should agree. After you complete the sale, glance at the receipt's total and confirm it matches what you expected and what the customer is paying. If they differ, do **not** improvise — the receipt (from the finalised invoice) is the truth; investigate before handing over change.

### Never re-ring a sale when you are unsure — retry the *same* one

This is the single most important habit on the till. If a sale's outcome is ever in doubt, **do not start a new sale**. Press **Retry this sale** on the same payment, answer **Unfinished sale → Check sale**, or look the sale up in **Today's sales** first.

### Keep the search field focused

The scanner types into the focused field. Before each scan, make sure the cursor sits in the **Scan a barcode or search by code / name…** field.

### Close the shift, don't just close the app

Closing the app, signing out or switching the PC off leaves your shift open. At the end of the day always **Close session** with a real count, so the till is free for the next person.

### Check, don't guess

If a message stops you, read it and match it to a table in this chapter. If it is a permission or setup issue (no sales agent, a missing action, a host that will not connect, a certificate), it needs your administrator, supervisor or store manager — not repeated retries. Note the exact wording, the time and the OrbixPOS version (shown in small grey text at the bottom of the sign-in screen and of the **Session** menu, for example **OrbixPOS 1.5.4+12**), and hand it on.

---

## Quick reference — symptom to fix

| Symptom or message | Likely cause | Fix |
|---|---|---|
| **Could not reach the ERP at this host.** (in Setup) | Wrong address, `/api/v1` added, wrong `http`/`https`, untrusted certificate, network down, server off. | Correct the host (scheme and server only), check the network, add the certificate and restart; else tell your administrator. |
| **Reached host, status unclear.** | Server starting up, or wrong port/program. | Wait and test again; check the address. |
| **Cannot reach the ERP. Check the connection and host.** | Network down or wrong host. | Sign out → **Server setup → Test connection**. |
| **The server certificate was rejected.** | The till does not trust the server's certificate. | Put the root certificate in `certs` beside `pos_app.exe`, restart OrbixPOS. |
| A till that worked over `https://` stops connecting | The server's certificate authority changed. | Get the new root certificate, drop it in `certs`, restart. |
| **The server did not respond in time…** | Slow network or server. | Wait and retry. During a sale, use **Retry this sale**. |
| **Your session ended / has expired. Please sign in again.** | The server ended your sign-in. | Sign in again; your shift is still open. |
| **This user is not assigned to any company.** / **No branches found for …** | Account not set up. | Ask your administrator. |
| **You do not have permission for this action.** | Your account lacks the right. | Ask a supervisor or your administrator; don't retry. |
| An action is missing from the menu | Your account does not have that right. | Ask a supervisor. |
| **That user is not allowed to approve this action.** | Approver lacks the right, or tried to approve their own action. | A different person with the right approves. |
| **Pick a till first.** | No till selected. | Click a free till. |
| **This till already has an OPEN session.** | Till taken a moment ago. | **Refresh**, pick another till. |
| Till shows **· Your shift** | Your shift is still open (app closed, power cut). | Click it → **Resume shift** or **Close shift**. |
| **Till in use** with a colleague's name | Someone else's shift is open there. | Use another till, or have it closed (by them, or a branch manager in the ERP **POS Sessions**). |
| **Couldn't reopen your shift** | Shift could not be reopened. | Ask a supervisor for session access, or **Close shift** with a count. |
| Session chip shows **—** / "Shift figures unavailable…" | Shift reopened without its details. | Keep selling; figures return when the session can be read. |
| Sales refused after **Close session** | The session is closed. | Supervisor: reconcile. Cashier: sign out, sign in, open a new shift. |
| Yellow **No answer from the ERP…** banner / **Retry this sale** | Network blip mid-sale. | Press **Retry this sale** — never re-ring as a new sale. |
| **The ERP said: …** under the yellow banner | The server gave a reason it could not be sure about. | Retry once; if the same reason returns, fix it (supervisor). |
| Red banner **Nothing was charged. Fix it and try again.** | Server definitely refused the sale. | Fix the reason shown, press **Complete sale** again. |
| **Finish this first** | A money entry got no answer. | **Send again** — it is never recorded twice. |
| **You cannot confirm your own shift…** | The cashier may not confirm their own cash. | A supervisor confirms it in the ERP. |
| A till cannot connect just after an update | It kept its old server address. | **Server setup** → correct **ERP host** → **Test connection** → **Save**. |
| **Unfinished sale** dialog | An earlier sale was interrupted. | **Check sale**, then follow what it says. |
| **This basket is too old to complete. Nothing was charged — ring it again.** | The sale waited too long. | Ring it again. |
| **Select a customer before completing the sale.** | No walk-in customer found. | Pick the walk-in customer; tell your supervisor if it repeats. |
| **No sales agent could be determined for this sale…** | You are on the super-admin account, or your account is not active in this company. (A missing sales agent is created automatically on your first sale.) | Use your own cashier account; otherwise ask your administrator to check your account. |
| **Tendered … is less than the total …** | Underpaid. | Add tender until **Paid** covers **Total**. |
| **Age-restricted items** / **Sale stopped: age not verified.** | Restricted item in basket; **Cancel** was pressed. | Check ID → **Age verified**, or remove the line. |
| **No match for "…".** | Barcode, code or name not found. | Re-scan, search by name, pick from the list; report missing barcodes. |
| **Can't reach the ERP — check the connection.** (when scanning or searching) | Network dropped for a moment. | Check the network, scan again. Not a missing product. |
| **A cash refund needs a supervisor…** | An older till offered a **Refund** payout. | Refund with **Refund / reverse** on the sale instead; update the till to 1.6.0. |
| **Expected cash** missing from the X-read, or **Expected cash 0.00** | Blind cash-up: only a supervisor sees the expected figure. | Count the drawer as normal; the supervisor compares. |
| Next scan adds the previous item; list stays open | Fault in versions before 1.5.2. | Upgrade to 1.5.2 or later; check lines meanwhile. |
| Scan does nothing / lands in the wrong box | Cursor not in the search field. | Click the search field, then scan. |
| **No receipt printer set — configure one in Setup.** | No printer chosen. | Sign out → **Server setup** → pick printer → **Save**. |
| **Cannot open printer "…"** / **did not accept the job** | Printer off, offline, out of paper, renamed. | Check power, paper, cable; reselect it in Setup. |
| Receipt prints rubbish or symbols | Thermal mode on a non-thermal printer. | **Print mode → Plain text**, or use a proper receipt printer. |
| Lines wrap or look squashed | Wrong paper width. | Match **Paper width** to the roll. |
| Customer display blank or showing rubbish | Cable, port, speed or type. | Keep selling; later **Server setup → Customer display → Test display**. |
| Cash drawer does not open after a sale | Option off, plain mode, cable, or no print. | Tick the drawer option in thermal mode; check the cable; press **Print**. |
| Cash drawer does not open on a reprint or gift receipt | By design — it opens only on the first print of a sale's own receipt. | Nothing to fix; use the drawer key if needed. |
| **Refund / reverse** missing on a colleague's sale | A cashier can reverse only sales from their own open shift. | Ask a supervisor to reverse it. |
| **Finish or clear the current sale before switching mode.** | Sale in progress. | Finish or clear the sale, then switch. |

When in doubt, remember the two anchors of safe till work: **the server is the truth**, and **retry the same sale, never a new one.**

---

# For Supervisors and Store Managers

This chapter is for the people who run the floor rather than only ring sales: **shift supervisors** and **store managers**. It explains the jobs a plain cashier cannot do — approving refunds, discounts and drawer reports at a cashier's till, reconciling a session and reading its variance, freeing a till a cashier left open, keeping the person who counts the drawer separate from the person who signs off the count, running several tills, creating and retiring tills, and getting every cashier set up so they can actually sell. It ends with a step-by-step end-of-day close-out you can follow across all the tills in your store.

Read the earlier chapters first — you need to know how to sign in, open a shift, ring a sale, take payment and print a receipt before the supervisor jobs below make sense. Everything here uses the same screens; the difference is that your account carries extra rights, so OrbixPOS shows you actions a cashier never sees — or asks you to approve them on a cashier's till.

> OrbixPOS owns no money of its own. The **ERP server** is the single source of truth for price, VAT, totals and — the number you care about most here — the **cash variance** at the end of a shift. The figures OrbixPOS shows while a shift is open are previews; the variance posted to the books is the one the ERP works out when the session is closed and reconciled.

---

## What each role can and cannot do

**What roles are.** OrbixPOS has no hard-wired "cashier" and "manager" buttons. Every action is controlled by a named **permission** (a right) that your administrator grants to user accounts in the ERP. A **role** is a bundle of permissions. The ERP comes with standard roles — **Cashier**, **Sales Manager** and **Branch Manager** are the ones that matter at the till — and your administrator can adjust them.

**Why it exists.** Tills handle cash, and cash needs controls. Tying each sensitive action to its own permission lets the business have a cashier ring sales and close their own drawer, while reserving refunds, large discounts and signing off the count for someone more senior.

**How it shows on screen.** When you sign in, OrbixPOS asks the ERP what your account is allowed to do and shapes the screens to match:

- An action you are **not allowed** to do is simply **not shown** — there is no greyed-out button or padlock for it.
- An action you are allowed to do but that does not apply **right now** stays visible, dimmed, with the reason underneath (for example *Close the session first*).
- **One exception:** the **X-read** and **Z-read (reprint)** rows stay visible to anyone working the till, even a cashier whose role does not include drawer reports. For that cashier, opening a report asks a manager to approve it at the till (see *Manager approval at the till* below).

The table shows what the **standard** roles can do. If your administrator has changed the roles, your shop may differ.

| Capability | Cashier | Sales Manager | Branch Manager |
|---|---|---|---|
| Open a shift and ring sales | Yes | No | No |
| Record a **cash payout** (paid-out only) | Yes, with a manager's approval | No | No |
| Record a **till expense** (by category) | Yes, with a manager's approval | No | No |
| **Approve** a cash payout, safe drop, added float, till expense or payment of tips | No | No | Yes |
| **Approve** a sale over the credit limit, expired stock or a complimentary | No | Yes | Yes |
| **Approve** removing a service charge, voiding sent items, or giving back or keeping a booking deposit | No | Yes | Yes |
| **Sell a gift voucher** (when switched on) | Yes | Yes | Yes |
| See the **expected cash** on the X-read and the variance at close | No | No | Yes |
| **Close** a session (count the drawer) | Own shift | No | Yes — any session, in the ERP web app |
| Open the **X-read** and **Z-read (reprint)** without an approval | Yes | Yes | Yes |
| Look up and reprint from **Today's sales** | Yes | Yes | Yes |
| Start a **Refund / reverse** | Only sales from their own open shift, with a manager's approval | Yes, on any sale while their shift is open; no second approval needed | Yes, on any sale while their shift is open; no second approval needed |
| **Approve** a refund at a cashier's till | No | Yes | Yes |
| **Approve** a discount above the company limit | No | Yes | Yes |
| **Print** a Z-read without an approval | No | No | Yes |
| **Approve** printing a Z-read, or an X-read for a cashier without report rights | No | No | Yes |
| **Approve** leaving an unfinished sale unresolved | No | Yes | Yes |
| **Reconcile (Z-read)** — post the variance to the books | No | No | Yes, but not for their own shift unless the office allows it |
| **Create** tills (**New till**) | No | No | Yes |
| Sell age-restricted items without the age confirmation (**Override without check**) | No | No | Yes |

> **A manager usually approves at the cashier's till rather than running one.** The standard Sales Manager and Branch Manager roles do not include opening a shift or ringing sales. A manager who also works a till needs the Cashier role as well — ask your administrator.

For a pharmacy there are two more standard roles. A **Dispenser** sells, records prescriptions and can be the second person for a controlled medicine. A **Pharmacist** can do that too, and can also accept a reason to sell **without** a prescription. The Sales Manager and Branch Manager roles do not include these rights.

If you expect an action and it is not there, your account does not hold the permission for it. That is a deliberate control, not a fault. Ask your administrator to grant it if your job genuinely needs it.

---

## Manager approval at the till

**What it is.** Some actions a cashier can start but not finish alone. When the cashier gets to that point, OrbixPOS opens a **Manager approval** box on the cashier's own screen. A manager walks over, types **their own** username and password, and presses **Approve**. The cashier stays signed in the whole time.

**Why it exists.** It puts a manager on every action that moves money or closes a shift's figures — a refund, a big discount, cash paid out of the drawer, the Z-read — without the cashier having to sign out and the manager sign in.

**How it works.**

1. The cashier's screen shows a box titled, for example, **Manager approval — refund**. Under the title is one line saying what is being approved (for example *Reverse this sale and return the money to the customer.*) and, usually, the specific receipt, item or amount.
2. The manager types their **Manager username** and **Manager password**.
3. The manager presses **Approve** (or **Cancel** to refuse).
4. If the details are accepted, the box closes and the action goes ahead. Where it applies, the manager's name is shown — for example *Approved by Peter Mollel* on a reversed receipt, or *Discount approved by …* under the discount.

The rules the ERP enforces every time:

- **A different person.** Nobody can approve their own action. If a manager is the one signed in, they cannot approve by typing their own password — they get *That user is not allowed to approve this action.* In practice a manager who is signed in and already holds the right for a refund or a Z-read print is not shown the box at all: they are the manager it looks for.
- **The right permission.** The approver must genuinely hold the permission for that action (see the table below), in this company, and their account must be active.
- **One action only.** An approval covers that single action. Nothing is remembered — the next refund or report asks again. The manager is never signed in on the cashier's till.
- **Mistyped details** show *Those details were not accepted. Check the username and password and try again.* The box stays open so the manager can retype. After several failures in a row you see *Too many failed approval attempts. Please wait a moment and try again.*

### Which actions need a manager

| Action at the till | Box title | The approver needs | Standard roles that can approve |
|---|---|---|---|
| **Refund / reverse** a sale (when a cashier starts it) | **Manager approval — refund** | the invoice-void permission | Sales Manager, Branch Manager |
| **Return items** from a sale (when a cashier starts it) | **Manager approval — item return** | the invoice-void permission | Sales Manager, Branch Manager |
| **Exchange** items for a new sale (when a cashier starts it) | **Manager approval — item return** | the invoice-void permission | Sales Manager, Branch Manager |
| A line discount or bill discount above the company's limit | **Manager approval — discount** | the discount-override permission | Sales Manager, Branch Manager |
| Opening the **X-read** for a cashier whose role has no report rights | **Manager approval — X-read** | the session-reconcile permission | Branch Manager |
| Opening the **Z-read (reprint)** for a cashier whose role has no report rights | **Manager approval — Z-read** | the session-reconcile permission | Branch Manager |
| **Printing** a Z-read (any copy) when the person signed in does not hold the session-reconcile permission — for example a cashier printing a reprint | **Manager approval — Z-read** | the session-reconcile permission | Branch Manager |
| **Leave unresolved…** on an unfinished sale whose outcome is unknown | **Manager approval — leave a sale unresolved** | the invoice-void permission | Sales Manager, Branch Manager |
| Recording a **Cash payout** | **Manager approval — cash payout** | the session-reconcile permission | Branch Manager |
| Recording a **Till expense** | **Manager approval — till expense** | the session-reconcile permission | Branch Manager |
| Recording a **Safe drop** | **Manager approval — safe drop** | the session-reconcile permission | Branch Manager |
| Recording **Add float** | **Manager approval — add float** | the session-reconcile permission | Branch Manager |
| Paying a waiter's tips | **Manager approval — waiter's tips** | the session-reconcile permission | Branch Manager |
| Removing a money entry whose result is unknown | **Manager approval — remove an unknown entry** | the session-reconcile permission | Branch Manager |
| Giving goods away as **Complimentary** | **Manager approval — complimentary** | the discount-override permission | Sales Manager, Branch Manager |
| A sale on account over the customer's limit | **Manager approval — over credit limit** | the credit-override permission | Sales Manager, Branch Manager |
| Selling a batch past its expiry date | **Manager approval — expired stock** | the expired-stock permission | Sales Manager, Branch Manager |
| Voiding a sent item or cancelling a sent order | **Manager approval — void** | the order-void permission | Sales Manager, Branch Manager |
| Moving a table to another waiter | **Manager approval — move table** | the order-void permission | Sales Manager, Branch Manager |
| Removing the service charge | **Manager approval — service charge** | the order-void permission | Sales Manager, Branch Manager |
| Giving a booking deposit back, or keeping it | **Manager approval — give deposit back** / **keep deposit** | the order-void permission | Sales Manager, Branch Manager |
| Switching to offline while the server still answers | **Manager approval — sell offline** | the offline-switch permission | Sales Manager, Branch Manager |
| Selling a medicine without a prescription | **Pharmacist approval** | the prescription-override permission | Pharmacist |
| Controlled medicine | **Second person** | the second-person permission | Pharmacist, Dispenser |

Notes on the table:

- **Returns of an earlier day.** If your company allows them, the cash comes from the drawer of the till that takes the goods, on today's shift, even when a supervisor does it. Check the receipt date and the goods before you approve, and make sure broken goods are marked **Damaged**.
- **Refunds.** A supervisor who holds the invoice-void permission and is running a till shift themselves is not asked for a second approval when they reverse a sale. A cashier may only refund sales from **their own** open shift, even with an approval — on a colleague's sale the **Refund / reverse** button does not appear at all, so you will not be called over to approve a refund the ERP would then refuse. To reverse such a sale, either the cashier who rang it does so from their own shift (with your approval), or you do it yourself from a till where **your own** shift is open. See the *Receipts and Refunds* chapter (Chapter 6).
- **Credit.** Look at what the customer owes and what is overdue before you approve. An account **on hold** cannot be approved at the till at all.
- **Expired stock.** Your company chooses in the ERP: a manager may approve, or it is always refused. For food and medicine, refuse.
- **Voucher and points refunds.** Money paid by voucher or points never comes back as cash. Do not agree to a cash payout instead.
- **Discounts.** The discount limit is set per company in the ERP and is **off** unless your administrator switches it on. The till does not know the limit; the ERP checks it when the sale is completed. See the *Selling — Supermarket* chapter (Chapter 3).
- **Drawer reports.** By default the Cashier role *can* read its own X-read and Z-read, so the report approvals only appear if your shop has removed that right from cashiers. **Printing** a Z-read is a manager's job. A user who holds the session-reconcile permission (a Branch Manager, by default) prints it straight away with no approval box — they *are* the manager the box would ask for, so a shop with only one manager on duty can still print its Z-read. Anyone else, such as a cashier printing a **Z-read (reprint)**, sees the **Manager approval — Z-read** box and needs a Branch Manager to approve.
- **Cash payouts and till expenses.** Every payout and expense needs a manager who can settle the till, and the approver is named on the record. A user who holds the session-reconcile permission and works a till themselves is not asked; the entry is recorded in their own name. An older till (1.5.x) records payouts and expenses without asking — update every till to 1.6.0.
- **Unfinished sales.** The till first asks the ERP one last time whether the sale went through. An approval is only asked for when the ERP still cannot say.
- **Age-restricted items** are not a manager approval: the cashier confirms the customer's age at **Complete sale** in the **Age-restricted items** box. **Cancel** always stops the sale (*Sale stopped: age not verified.*). A user whose role holds the age-override permission (Branch Manager by default) also sees a third button, **Override without check**, which completes the sale without the age confirmation. A manager cannot approve the override for a cashier — only the person signed in can use it.

---

## Segregation of duties — why two people, not one

**What it is.** Splitting a sensitive task between two people so that no single person can both create a discrepancy and approve it. At the till, one person physically **counts the drawer** (closes the session), and a different, more senior person **reconciles** that count — confirming it and posting any shortfall or surplus to the accounts.

**Why it exists.** If the person who counted the cash also signed the count off into the books, a missing amount could be quietly absorbed with no second pair of eyes. Two people means every variance is reviewed by someone who did not handle the drawer. It protects honest staff from suspicion just as much as it deters dishonesty.

**How OrbixPOS supports it.**

- The Cashier role holds the permission to **close** a session but **not** to **reconcile** it. A cashier counts and closes their own drawer, and the **Reconcile (Z-read)** row never appears in their menu.
- The Branch Manager role holds the reconcile permission. **In practice the branch manager reconciles a cashier's session in the ERP web app**, on the **POS Sessions** screen. In OrbixPOS, **Reconcile (Z-read)** only appears for the person who closed the session on that till during the same sign-in — once the cashier signs out, the session can no longer be reached from the till.

> **You cannot confirm your own shift.** The ERP refuses it: *You cannot confirm your own shift. Ask a supervisor to confirm it.* Another person with the reconcile permission must do it. A shop with only one manager can have the office switch this rule off.

> **Reconciling is final.** It posts the variance to the general ledger and **cannot be undone**, and a reconciled session cannot be reopened or edited. Always confirm the counted figure with the cashier before you reconcile.

---

## Close, reconcile and the Z-read

**What reconcile (Z-read) is.** Reconcile is the end-of-shift step that **finalises** a cash session and posts its cash variance to the accounts. Its summary is the **Z-read** — the end-of-day "zeroing" report for that drawer. The variance is *counted cash minus expected cash*: a positive number means the drawer is **over**, a negative number means it is **short**.

### Reading the close screen (what the cashier sees)

When the cashier closes the session (**☰** › **Close session** › type the **Counted cash (TZS)** › **Close session**), OrbixPOS shows a **Session closed** panel. It is the same figure you are about to post:

| Line | Meaning |
|---|---|
| **Expected** | What the ERP calculates *should* be in the drawer. Under it: float + float added + cash sales − payouts − safe drops. Card and mobile money are not in it. |
| **Counted** | What the cashier counted and typed in. |
| **Variance** | Counted minus Expected. A green panel means the drawer balances or is over; a red panel means it is short. |

If your company counts by payment type, a **Counted and system** part shows cash, mobile money and card side by side, with the difference for each. A difference in mobile money or card usually means a wrong payment type on a sale; look for it before you reconcile.

The panel ends with *Reconcile (Z-read) posts this variance — supervisor.* The cashier presses **Done**, then signs out (**☰** › **Sign out**). The session is now **CLOSED** and waiting for you.

### How to reconcile a cashier's session (ERP web app)

1. Confirm the counted figure with the cashier.
2. In the ERP web app, open **POS Sessions**. Filter by status **Closed** to see sessions waiting for you.
3. Open the session and check the figures.
4. Press **Reconcile** and confirm. If the cash was short or over by more than your company allows, you must give the reason; it is kept with the shift. The session moves to **RECONCILED** and the variance is posted.
5. The **Z-Read (Final Shift Report)** for the session is shown on the same page.

### Reconciling in OrbixPOS (when you ran and closed the shift yourself)

This works only where the office lets people confirm their own shift. If it does, your account holds the reconcile permission, and you closed the session on this till yourself without signing out:

1. Open the session menu (**☰**). **Reconcile (Z-read)** shows *Post the variance — this is final* (before the session is closed it reads *Close the session first*).
2. Tap it. A **Reconcile session** box says: *This finalises the session and posts the cash variance to the general ledger. This cannot be undone — but the Z-read can be reprinted afterwards, so nothing is lost if the paper jams.*
3. If it asks for the reason for the cash difference, type it. Then tap **Reconcile**.
4. The **Z-read** appears. Read it top to bottom:

   | Z-read line | What it tells you |
   |---|---|
   | **Sales (all tenders)** | Total takings for the shift, all payment types. Under it, **By tender** splits it, for example *Cash 32,020.00 · Mobile 14,000.00*. |
   | **Opening float** | The cash the drawer started with. |
   | **Cash sales** | The cash part of the takings. |
   | **Payouts** | Cash paid out of the drawer (shown as a deduction), with a split such as *Refund (1)*, *Paid out (2)* and *Expense (1)*. Till expenses have their own **Expense** line. |
   | **Float added** / **Safe drops** | Cash moved between the safe and the drawer. |
   | **Expected** | Float + float added + cash sales − payouts − safe drops (cash tips and booking deposits are counted too). |
   | **Counted** | What was counted at close. |
   | **Variance** | Counted − Expected. Shown in red if the drawer was short. |
   | **N invoices** | How many sales the shift rang. |

5. To print it, tap **Print**. Because you hold the reconcile permission, it prints straight away — no approval box.
6. Tap **Finish shift**. The till returns to the **Open shift** screen and is free for the next shift.

### Reprinting a Z-read

After reconciling on the till, **☰** › **Z-read (reprint)** (*The final figures for a reconciled session*) shows the same figures again, marked as a reprint: *This is a reprint. The figures are identical to the original — the Z-read is read-only and posts nothing.* Before reconciliation the row reads *Available once the session is reconciled*. Printing the reprint needs no approval if you hold the reconcile permission yourself, or if a manager already approved opening that copy; otherwise it asks for a manager's approval (**Manager approval — Z-read**).

> **Tip.** A small variance (a coin or two) is normal. A large or repeated variance on the same till or cashier is worth investigating. Use **Today's sales** to review the shift's sales, and the **X-read** earlier in the shift to see whether the drawer drifted at a particular time.

### Session reports — past shifts at the till

**☰** › **Session reports** (*Past shifts: report, Z-read copy, items sold*) lists the sessions of the last 30 days, newest first: session number, status (*Open*, *Closed*, *Reconciled*), when it opened, the cashier and its sales. It starts on **This till**; tap **Branch** to see every till at the branch you may see. It needs the permission to view sessions and the server — the row is hidden from users without that permission and greyed out while the till is offline.

Tap a session to open its report: the status, till, cashier and times; **Net sales** with discounts, VAT and the number of paid sales; **Payment types**; **Departments**; **Waiters** (bills, guests and items voided, with their sales); how many **Items sold**; and the **Bills still open at close** — table orders not yet paid when the session closed, which are *not* in its sales. A session that is not yet reconciled is marked *Provisional*.

Two prints:

- **Print items sold** — the full list of items sold in that session (quantity, unit, item, amount) with a **TOTAL** equal to its net sales, on its own slip, headed **ITEMS SOLD** (or **PROVISIONAL - NOT RECONCILED**). The Z-read slip stays short; this is where the long list goes.
- **Z-read copy** (reconciled sessions only) — that session's Z-read, naming that session and its cashier, printed `*** REPRINT ***`. The usual rule for printing a Z-read applies: a Branch Manager prints straight away; anyone else needs a manager's approval.

On an ERP that does not have session reports yet, the list says *This server does not have session reports yet. Ask for the ERP update.* The same report, with PDF and Excel downloads, is in the ERP under **Point of Sale › Session Reports**.

### If reconcile is missing or fails

| What you see | What to do |
|---|---|
| **Reconcile (Z-read)** is not in the menu | Your account does not hold the reconcile permission, or this is not the session you closed yourself. Reconcile in the ERP web app (**POS Sessions**). |
| **Reconcile (Z-read)** is dimmed with *Close the session first* | The session is still open. It must be counted and closed first. |
| An error message appears after tapping **Reconcile** | Read the message — it comes from the ERP. A common cause is that the session was already reconciled. |
| You reconciled the wrong session by mistake | Reconcile cannot be undone. Contact your administrator or accountant to correct it in the ERP. |

---

## X-read, payouts and reviewing a shift

### X-read — a mid-shift drawer check

**What it is.** A snapshot of the drawer *so far*, taken without closing or resetting anything. Use it to sanity-check a till mid-shift — before a cashier hands over, or if you suspect a problem.

1. On the till, open the session menu (**☰**).
2. Tap **X-read** (*Mid-shift drawer report — resets nothing*).
3. If the cashier's role has no report rights, a **Manager approval — X-read** box opens; a Branch Manager approves it. (With the standard Cashier role, the report opens straight away.)
4. Read the report: **Sales (all tenders)** with the **By tender** split, **Opening float**, **Cash sales**, **Payouts** (as a deduction, with the split by type), **Expected cash**, and the number of invoices. **Expected cash** is shown only to someone who holds the session-reconcile permission, or when such a manager approved the X-read at the till. A cashier reading their own X-read does not see it — so they count the drawer *blind*, and their count cannot be bent to match the figure. It ends with *An X-read does not close the shift and resets nothing.*
5. Tap **Print** for a paper copy (no approval is needed to print an X-read), or **Close**. The shift carries on unchanged.

The X-read also shows **Float added**, **Safe drops**, tips and booking deposits when the shift had any.

An X-read works while the session is open or closed. Once it is reconciled, use the Z-read instead.

### Cash payout — recording cash that leaves the drawer

**What it is.** A record of money taken *out* of the drawer mid-shift — a **Paid out**. Cash that goes to the safe is **not** a payout: use **Safe drop** (below). There is no longer a **Refund** payout: money goes back to a customer only through **Refund / reverse** on the sale. A business expense paid from the drawer is recorded separately, as a **Till expense** (below). Any cash that leaves the drawer must be recorded, or the expected cash — and therefore the variance — will be wrong at close.

1. Open the session menu (**☰**).
2. Tap **Cash payout** (*Cash paid out of the drawer — manager approves*). It is only available while the shift is open.
3. Enter the **Amount (TZS)** and the **Reason (required)** — a few words saying what the cash is for. *A paid-out is booked to the ledger as an expense against the drawer, so the reason is what the entry is filed under.*
4. Tap **Record**. A **Manager approval — cash payout** box opens; a Branch Manager types their own username and password and taps **Approve** (you are not asked if you hold the session-reconcile permission yourself). OrbixPOS confirms *Payout recorded.* or *Payout recorded and posted to the ledger.*

> **No refund payouts.** A refund payout took cash out of the drawer on a typed reason alone, with no stock, sales or VAT reversed. To give money back, use **Refund / reverse** on the sale; for only some items use **Return items**. When neither is possible at the till, record a sales return in the ERP web app. A till still on 1.5.x may show a **Refund** choice: the ERP refuses it for anyone who may not reverse sales (*A cash refund needs a supervisor…*). See the *Receipts and Refunds* chapter (Chapter 6).

### Safe drop and Add float — moving cash to and from the safe

**Safe drop** moves cash from the drawer to the safe. **Add float** brings cash from the safe to the drawer. Both are in the session menu, need a Branch Manager's approval, and show on their own lines on the X-read and Z-read. They are not expenses; the books show the money moving from the till to the safe or back.

The two rows appear only when a safe is set on the till in the ERP (**POS Tills**). Do a safe drop when the drawer holds more than your shop is comfortable with, and count the cash together with the cashier.

### Till expense — business costs paid from the drawer

**What it is.** A record of cash paid out of the drawer for something the business needs — transport, cleaning, a small repair — filed under a **category**. It reduces the expected cash exactly like a payout, but because it carries a category, it appears as its own **Expense** line on the X-read and Z-read and is posted to the ledger under its category, so you can see what till money was spent on without reading every paid-out reason.

**Who can record it.** Anyone whose role holds the till-expense permission — the standard Cashier role does. The **Till expense** row (*Cash paid out for the business — by category*) is only shown to those users, and only works while the session is open.

1. Open the session menu (**☰**) and tap **Till expense**.
2. Enter the **Amount (TZS)**.
3. Under **Category (required)**, tap one of **Transport**, **Cleaning**, **Repairs**, **Meals**, **Utilities** or **Stationery**, or type another category (2 to 40 letters).
4. Under **What was it for? (required)**, say in a few words what was bought.
5. Tap **Record**. A **Manager approval — till expense** box opens for a Branch Manager to approve (not asked if you hold the session-reconcile permission yourself). OrbixPOS confirms *Expense recorded and posted to the ledger.*

> **Check the categories.** Ask cashiers to use the quick-pick categories wherever they fit. A category typed differently each time (for example *Taxi*, *taxi fare*, *Boda*) splits the same kind of cost into several categories. It also helps to have cashiers keep the seller's paper receipt for you.

### Reviewing a shift's sales

- **Today's sales** (in the session menu) lists **today's** till sales at **this branch** from the **ERP** — every sale since midnight on the till's clock, from any till at the branch, newest first. Each line shows the receipt number, the time, the cashier who rang it, and the total. A reversed sale stays in the list, marked **· Reversed**, and reprints as REVERSED. If nothing has been sold yet it reads *No sales at this branch today.* Tap any line to reprint it; the reprint's **CASHIER:** line names the cashier who rang the sale. Reprinting never creates a new sale and never opens the cash drawer.
- **Recent receipts** lists the last receipts stored on **this till**, so it works even if the network is down — but only for sales rung on this till.
- For a full view of a session's sales, payouts and figures, open it in the ERP web app (**POS Sessions**).

---

## Freeing a till that is in use

**What it is.** Only one shift can be open on a till at a time. If a cashier's shift is still open — they went home without closing, or the till app was shut down — nobody else can open that till until the shift is counted and closed.

**What the Open shift screen shows.** Each till tile has a coloured dot:

| Tile | Meaning |
|---|---|
| Green dot, till code | Free — tap to select it. |
| Amber dot, till code followed by *· Your shift* | Your own shift is still open on it. |
| Red dot, faded, with a person's name | Someone else's shift is open on it. |

Tap **Refresh** (next to *Choose a till*) to re-check the tills — for example after a manager has freed one.

**If it is your own shift.** Tapping the tile opens **Your shift is still open**. Press **Resume shift** to carry on where you left off, or **Close shift** to count the drawer now: the **Close your shift** box asks for the **Counted cash (TZS)** — count it physically; the box is deliberately left empty. After **Close shift** you see the variance, and then *Shift closed. The till is free again.* The session still needs reconciling by a manager.

**If it is someone else's shift.** Tapping the tile opens **Till in use**, naming who holds it and since when: *A shift only ends once the drawer is counted — that cashier can close it from their own sign-in, or an administrator can close it in the ERP.*

**How a branch manager frees it.** The standard Branch Manager role can close any cashier's session — from the ERP web app, not from the till:

1. Count the cash in that till's drawer (ideally with a witness).
2. In the ERP web app, open **POS Sessions**, find the open session for that till and open it.
3. Press **Close Session** and enter the counted cash.
4. Reconcile it as usual (it is now **CLOSED**).
5. On the till, press **Refresh** — the tile turns green and the till can be opened again.

---

## Operating multiple tills and branches

**What this is.** A store manager rarely watches just one register. Each till runs its own independent cash session, and each session must be opened, closed and reconciled in its own right — there is no single button that closes "the whole store."

- **One session per till.** Opening a shift ties the device to one till and its session.
- **Each till reconciles separately.** There is no store-wide reconcile.
- **Tills are listed per branch.** The **Open shift** screen shows only the **active** tills of the branch you are working in.
- **Your branch comes from your account.** OrbixPOS works in your default branch. If it could not confirm your usual branch, a yellow strip says *Using branch … — we couldn't confirm your usual branch. Check this is correct before selling.* If you see tills you do not expect, or none at all, check your branch assignment with your administrator.

> **Tip.** Give your tills clear, recognisable names when you create them. At end of day it is far easier to confirm "Front 1, Front 2 and Pharmacy are all reconciled" than to puzzle over codes.

---

## Creating and retiring tills

**What a till is.** A **till** (or register) is the record in the ERP that a cash session attaches to. It has a name and a code, belongs to a branch, and is linked to the cash account where its takings are booked.

### Creating a till

If your account holds the till-management permission (Branch Manager by default), a **New till** button appears beside the **Choose a till** heading on the **Open shift** screen.

1. Sign in and reach the **Open shift** screen.
2. Tap **New till** (next to **Refresh**). If you do not see it, your account lacks the till-management permission.
3. In the **New till** box, type a clear **Till name** — for example *Front 1*.
4. Tap **Create**.
5. OrbixPOS confirms *Till created.* and the new till appears in the grid.

> The ERP attaches the new till to your company's default cash account automatically. You can also create tills in the ERP web app, on the **POS Tills** screen (**New Till**).

### Retiring a till

When a till should no longer be used, it is **deactivated** rather than deleted, so its history stays intact. There is no retire button in OrbixPOS. In the ERP web app, open **POS Tills** and press **Deactivate** on the till (or ask your administrator).

- A deactivated till **disappears from the Open shift list** — the grid only shows active tills.
- Its past sessions are unaffected and stay in the ERP.

> **Note.** If a cashier suddenly cannot find their usual till, a recent deactivation is a likely cause.

---

## Provisioning cashiers — who is allowed to sell

This is the most common reason a new cashier cannot ring sales. It is set up in the **ERP web app**, normally by an administrator; as store manager you should know what is needed so you can spot the problem.

A cashier can only ring sales when **all** of these are true:

1. They have an **active user account**.
2. They are **assigned to the branch** they will sell in (with that branch as their default).
3. They have the **Cashier** role (or a role with the same till permissions).

**Sales agents look after themselves.** Every sale is credited to the person signed in at the till. A cashier who has no sales-agent record gets one automatically on their first sale, named after them, so there is nothing to set up. An administrator can still create or rename the record in the ERP web app (**Parties → Sales Agents**). Archiving a cashier's sales agent is how you stop them selling: the till then refuses their sales until the agent is reactivated.

> **The super-admin (root) cannot sell.** The top-level super-admin account cannot be a sales agent and therefore cannot ring sales. Do not run a register signed in as the root administrator — set up a real cashier user instead.

Three company-level settings also affect every till. Check them once when a shop goes live:

| Setting in the ERP | If it is missing |
|---|---|
| A **walk-in (cash) customer** for the company | Every sale shows **Select customer** and asks the cashier to pick a customer before payment. |
| The company's **address, phone, TIN and VRN** on the company record | Those lines are left off the receipt. |
| A **receipt printer** chosen on each till (**Server setup** on the sign-in screen: tap the version text seven times) | **Print** shows *No receipt printer set — configure one in Setup.* |

### What the office can switch on for the tills

These are set in the ERP web app, mostly under **Sales → Sales Settings**, for the whole company unless the table says otherwise. If a cashier says a button is missing, look here first.

| Setting | What it changes at the till |
|---|---|
| A **safe** on the till | **Safe drop** and **Add float** appear (each till). |
| **Count notes and coins when closing a shift** | **Close session** asks how many of each note and coin. |
| **Cash difference allowed without a reason** | A larger difference needs a reason. |
| **Let cashiers confirm their own shift** | Off by default. Switch it on only for a one-person shop. |
| **Use offers at the till and on invoices**, and points and gift vouchers under **Sales → Points and Vouchers** | Off by default. The buttons appear only when they are on. |
| **Expired stock** and **Let cashiers choose the batch** | A manager approves or it is always refused; whether the cashier may choose the batch. |
| **Prescription medicines** and **Two people for every controlled medicine sale** | No check, allow and list for the pharmacist, or require a prescription; and whether controlled medicines need a second person. |
| Service charge and delivery fee, under **Point of Sale → Restaurant Setup** | Restaurant tools in Chapter 4. |
| **Offline selling** and the restaurant's **main till** | Off by default (each till). See Chapter 9. |

### What it looks like when a cashier is not provisioned

| What you see | What to do |
|---|---|
| The sale is refused: *Your sales agent record is no longer active…* | That cashier's sales agent was archived. If they should sell, ask your administrator to reactivate it in **Parties → Sales Agents**. |
| The sale is refused: *No sales agent could be determined for this sale…* | The user is not an active member of this company (or is the root account). Check their user account and company membership in the ERP web app. |
| The sale is refused while signed in as root / super-admin | The root account cannot sell. Sign in as a properly set-up cashier. |
| A cashier sees no tills, or cannot open a shift | Check the user is assigned to this branch and has the Cashier role. |
| An expected action is not in the menu | The user lacks that permission. Grant the appropriate role in the ERP. |

---

## End-of-day close-out across tills

The routine to square away every till in your store at the end of trading. Each till session is independent, so you work through the tills one at a time. The cashier counts and closes; a manager reconciles.

Do this for **each** active till in the store:

1. **Stop selling on that till.** Make sure no sale is in progress.
2. **(Optional) X-read.** On the till, **☰** › **X-read** to check sales and payouts. Only a manager sees the expected cash on it — do not read it out to the cashier before they count.
3. **Cashier closes the session.** **☰** › **Close session** (*Count the drawer → variance*), count the drawer, type the total into **Counted cash (TZS)**, and tap **Close session**. The cashier's **Session closed** panel shows only the Counted figure; Expected and Variance are shown to a manager.
4. **Note the count.** Record or photograph the panel if your store policy needs a paper trail. Then the cashier taps **Done** and signs out. The session is **CLOSED**, not yet reconciled.
5. **Manager reconciles.** A manager with the reconcile permission — ideally **not** the person who counted — opens the session in the ERP web app (**POS Sessions**), checks the figures and presses **Reconcile**. The session is now **RECONCILED** and the variance is posted.
6. **Move on.** Repeat for the next till.

When every till's session is **RECONCILED**, the store's cash is accounted for the day. The **POS Sessions** list in the ERP web app, filtered by status, is the quickest way to check that no session is left **Open** or **Closed**.

### End-of-day checklist

| For each till | Done? |
|---|---|
| Selling stopped; no sale in progress | ☐ |
| Drawer counted; **Counted cash** entered | ☐ |
| Session **closed**; variance noted; cashier signed out | ☐ |
| Session **reconciled** by a manager (not the person who counted) | ☐ |
| Session shows **RECONCILED** in **POS Sessions** | ☐ |

> **Tip.** On a till, the session's status is at the top of the session menu (the **Status** field: OPEN, CLOSED or RECONCILED).

> **Note.** Once a session is reconciled it is **final** — it cannot be reopened or edited, and no cash can be added to it or taken from it. (While a shift is still open, use **Add float** and **Safe drop**.) If a reconciled session genuinely needs correcting, that is an accounting task for your administrator in the ERP.

---

## Restaurant dashboard and reports (ERP web app)

Restaurant figures are read in the **ERP web app**, not on the till. Sign in on a computer with a manager's account and open **Point of Sale**:

- **Restaurant Dashboard** — today's (or any period's) sales, receipts, guests, spend per guest, discounts, complimentary, refunds, voids and cancellations, each compared with the period before; tables open and bills waiting to be paid right now; busy hours, days of the week, departments, best sellers, waiters and payment types. **Flash report PDF** / **Flash report Excel** print it as a one-page daily summary.
- **Restaurant Reports** — **Sales by waiter**, **Bills paid** and **Pending bills**, each as a **Summary** (per waiter) or **Detail** (per item or per bill); **Sales by hour & day** by department; and **Payments & completion** — payment types, orders paid vs cancelled, refunds, voided receipts, cancelled orders and voided items with their reasons. Every report downloads as PDF, Excel or CSV.

The waiter is whoever holds the table when it is paid (see *Whose table is it?* in the Restaurant chapter).

---

## Quick reference

| Job | Where | Who can do it (standard roles) |
|---|---|---|
| Open a shift / pick a till | **Open shift** screen → mode, till, **Opening float (TZS)**, **Open session** | Cashier |
| Approve a refund, discount or unfinished sale at a till | The **Manager approval** box on the cashier's screen | Sales Manager, Branch Manager |
| Approve a Z-read print, or a report for a cashier without report rights | The **Manager approval** box on the cashier's screen | Branch Manager |
| Create a till | **Open shift** screen → **New till**, or ERP web **POS Tills** | Branch Manager |
| Retire a till | ERP web app → **POS Tills** → **Deactivate** | Branch Manager / administrator |
| Mid-shift drawer check | Session menu (**☰**) → **X-read** | Cashier (or with a Branch Manager's approval) |
| Move cash to or from the safe | Session menu → **Safe drop** / **Add float** | Cashier, with a Branch Manager's approval |
| Take a customer's debt payment | Session menu → **Customer account** → **Take payment** | Cashier |
| Record cash leaving the drawer | Session menu → **Cash payout** | Cashier |
| Record a business expense paid from the till | Session menu → **Till expense** | Cashier |
| Review / reprint a sale | Session menu → **Today's sales** or **Recent receipts** | Anyone signed in |
| Close (count) a drawer | Session menu → **Close session** | Cashier (own shift) |
| Free a till a cashier left open | ERP web app → **POS Sessions** → **Close Session** | Branch Manager |
| Restaurant sales, waiters, pending bills, flash report | ERP web app → **Point of Sale** → **Restaurant Dashboard** / **Restaurant Reports** | Managers with sales-report access |
| Reconcile (post the variance) | ERP web app → **POS Sessions** → **Reconcile** (on the till only where people may confirm their own shift) | Branch Manager, not the person who worked the shift |
| Set up a cashier to sell | ERP web app | Administrator |

---

# Selling Offline

When the till cannot reach the ERP server — the internet is down, the router has restarted, the line is too slow to use — a till that is **allowed to sell offline** keeps taking cash, mobile money and card sales. It keeps every sale safely on the till and sends them to the ERP by itself when the server is back. This chapter explains what changes while you are offline, what you can and cannot do, and what happens afterwards.

> **The rule to remember.** An offline sale is a real sale: the customer has paid and takes the goods. The till writes it to its own storage **before** the receipt prints, marks the receipt **OFFLINE**, and the ERP records it later — at the price the customer paid and at the time it was sold.

---

## Is this till allowed to sell offline?

A manager decides this for each till in the ERP (**POS › Tills**, the **Offline selling** switch). Every till starts with it **off**. On a till where it is off, nothing in this chapter applies: when the server cannot be reached you wait for the connection. Your manager can tell you which tills may sell offline.

---

## Going offline

**When the connection drops.** If the till cannot reach the server, a strip appears at the top: **"No connection — switch to offline?"**. Any cashier may accept it. The till checks for itself that the server really cannot be reached before it lets you switch.

**When the connection is slow but working.** A supervisor or manager can switch the till to offline by hand, from the session menu. They confirm with their **password** (not their PIN), because switching relaxes the rules for the whole till.

While the till is offline you see a red banner at the top of every screen:

**OFFLINE — sales are kept on this till until the server is back**

with how many sales are waiting, how old the prices are ("prices as of 07:40"), and what you may take.

---

## What you can do offline

- Ring **quick sales** to the **walk-in customer**, at the prices the till last received from the server.
- Take **cash**, **mobile money** and **card** — and split a sale between them. For mobile money and card you **must** type the reference (the transaction number from the customer's message, or the card terminal's approval number); the sale will not complete without it.
- Give change for cash as usual.
- Sell items with batches. You cannot choose the batch; take the earliest expiry date from the shelf.
- Simple price offers still come off, where your shop uses offers.
- Print and reprint receipts. Every offline receipt shows `*** OFFLINE SALE ***` and an offline receipt number such as `OFF-T2K7-000153`.
- Open a shift if none is open (see below) and keep selling in the same shift after a restart.

## What you cannot do offline

These need the server and wait until it is back:

- discounts (also the bill discount), complimentary, refunds, returns and reversals, and anything else that needs a manager's approval;
- credit sales, debt payments and sales to a named customer;
- points and gift vouchers, using them or selling them;
- cash payouts, safe drops, added float and till expenses;
- controlled medicines. A medicine that needs a prescription can be sold if you type the details from the paper (Chapter 4);
- phones and other items sold by **IMEI / serial number**, because the number must be checked first;
- restaurant orders, except on the main till (next section);
- **closing your shift** while it still has offline sales waiting to be sent.

**After 24 hours** of offline selling without reaching the server, the till stops taking new sales until it has sent the ones it holds.

---

## The restaurant's main till

The office can choose **one** till as the restaurant's **main till**. When the internet is down, only that till can work with orders. Every other till and tablet shows *No internet. Use the main till.*, so waiters bring their orders there.

**On the main till you can** open a table or takeaway, add items, send slips to the kitchen and bar, print the bill, and take cash, mobile money or card, with a tip. Slips print only on printers this till can reach. For the others, the till says **Tell them now**: tell the station by voice.

**You cannot** void or change what was sent before the internet went down, cancel an order, give a discount, remove the service charge, split, merge or move orders, or work with deliveries, bookings and deposits, tips to be paid out, or the sold-out list. The till says *This needs the internet.* or *Not possible without internet.*

Orders made offline have a number that starts with **R-**. When the internet is back, the till shows *Sending orders* and sends them by itself. Wait until it has finished before you use the other tills for the same tables. If the server did not take something, **Details** shows the order and the reason: show it to a manager.

---

## Opening a shift while offline

If you arrive and no shift is open, the till opens an **offline shift** with your opening float. It is created in the ERP when the till next reaches the server, with the same opening time and float, and the offline sales go into it.

## If the till restarts during an outage

After a power cut or a restart, the sign-in screen says **"No connection to the ERP"** and offers **Sign in offline**. Anyone who has signed in **on this till** before (while it was online) can sign in with their usual password or PIN. You continue in the same shift with the sales already waiting.

- Five wrong tries lock that person out of offline sign-in for 15 minutes.
- Offline sign-in works for 14 days after a person's last online sign-in on this till.

---

## When the server is back

The till notices by itself. It finishes the sale you are ringing, then — at the latest after five minutes — returns to online and sends the waiting sales. If you signed in offline, it asks you to **sign in online** first; nothing is lost while it waits.

Open **Offline sales** from the session menu to see:

- how many sales are waiting and when the till last sent them;
- any sale the ERP **held** instead of recording, with the reason in plain words.

Each sale is recorded once, even if the till sends it twice. The receipt the customer holds keeps its offline number; the ERP links it to the real invoice number, and reprints show both.

---

## For managers: reviewing offline sales

In the ERP, **POS › Offline Sales Review** lists, for your branch:

- sales recorded at a **different price** from today's list price;
- sales that took **stock below zero**;
- sales **sold below cost** (when your below-cost policy is on);
- sales dated in a **closed accounting period**;
- sales the ERP **held** and did not record, with the sale exactly as it was rung;
- every offline period: which till, who switched, why, how long, and how many sales.

Look at each item and **Acknowledge** it, with a note if you like. Nothing on the list stops the books — flagged sales are already recorded.

---

## Quick reference

| You see | It means | What to do |
|---|---|---|
| "No connection — switch to offline?" | The till cannot reach the server | Accept it if the till is allowed offline; otherwise wait |
| Red OFFLINE banner | You are selling offline | Sell as usual: cash, mobile money or card, walk-in only |
| "A mobile money or card payment needs its reference" | The reference box is empty | Type the transaction or approval number |
| "No internet. Use the main till." | This device cannot work with restaurant orders now | Take the order to the main till |
| "… is a controlled medicine. It cannot be sold without internet." | The rule needs the server | Take it out of the sale |
| Close shift refused | Offline sales are still waiting | Wait until they are sent (Offline sales shows the count) |
| "Sign in online" on the banner | The server is back after an offline sign-in | Sign in normally; the sales then go |
| Offline selling stopped after 24 hours | Too long without the server | Get the connection back; the till sends its sales and then sells again |
