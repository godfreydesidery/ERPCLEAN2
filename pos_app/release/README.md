# OrbixPOS {{VERSION}} (Windows x64)

Build: {{BUILD}}

OrbixPOS is the till (point-of-sale) app for OrbixERP. It runs on the till PC and talks to
your OrbixERP server over the network. Prices, VAT, stock and totals all come from the
server; the till holds no price list of its own.

This guide is for whoever installs and looks after the tills. Cashiers and supervisors: see
`Docs\OrbixPOS-User-Manual.docx` for day-to-day use.

**Contents**

1. What is in this folder
2. What you need
3. Before you install: set up the ERP (once per shop)
4. Installing on a till PC
5. First run: server setup and receipt printer
6. HTTPS: when the server uses its own certificate
7. Upgrading to a new version
8. Where the till keeps its settings
9. Troubleshooting
10. Getting help
11. What is new in this version

---

## 1. What is in this folder

| File | What it is |
|---|---|
| `pos_app.exe` | The till app. Start this. |
| `flutter_windows.dll`, `data\`, other `.dll` files, `native_assets.json` | Parts of the app. Keep them next to `pos_app.exe`; do not move or delete them. |
| `README.txt` | This guide. Opens in Notepad. |
| `Docs\OrbixPOS-User-Manual.docx` | The user manual for cashiers, supervisors and managers. Opens in Word, LibreOffice or WordPad. |
| `Docs\OrbixPOS-User-Manual.txt` | The same manual as plain text, for a PC without Word. |
| `Docs\RELEASE-NOTES.txt` | What changed in every version. |

Every guide also comes as a Markdown file with the same name, for anyone who prefers a
Markdown viewer; the text is identical.

---

## 2. What you need

**Till PC**

- Windows 10 or Windows 11, 64-bit.
- The Microsoft Visual C++ Redistributable (x64), 2015-2022. Most PCs already have it. If
  `pos_app.exe` will not start and Windows says `MSVCP140.dll` or `VCRUNTIME140.dll` was not
  found, install it from Microsoft: search for "Visual C++ Redistributable latest supported
  downloads" and install the **X64** version.
- A network connection to the OrbixERP server. A cable is better than Wi-Fi at a till.

**Receipt printer** (optional, but normal)

- Installed in Windows with its driver, so it appears under *Settings > Bluetooth & devices >
  Printers & scanners*.
- 58 mm or 80 mm paper. 80 mm is easier to read on a long basket.
- Thermal printers that understand ESC/POS (most of them) also cut the paper and can open the
  cash drawer.

**Cash drawer** (optional)

- Plugged into the receipt printer's drawer port (the small RJ11/RJ12 socket). The till opens
  it through the printer after a receipt.

**Barcode scanner** (optional)

- Any USB scanner working as a keyboard (the factory default for most), set to send **Enter**
  after each code. Test it in Notepad first: a scan should type the digits and move to a new
  line.

---

## 3. Before you install: set up the ERP (once per shop)

An administrator does this in the OrbixERP web app. A till cannot sell until all of it is in
place.

1. **Products and prices.** The items to sell exist, are active, and have a price on the
   price list the branch sells from. An item with no price cannot be rung up.
2. **A till for the branch.** *Point of Sale > POS Tills*: add a till for each counter (for
   example "Till 1"). Till names must be unique within a branch.
3. **A user for each cashier.** *Administration > Users*: create the user, assign the branch
   (make it the user's default branch) and give the role **Cashier**. Every cashier needs
   their own login. Do not share logins: every sale, refund and drawer count is recorded
   against the person signed in.
4. **Sales agents: nothing to do.** Every sale is credited to the person signed in at the till.
   A cashier with no sales-agent record gets one automatically on their first sale, named after
   them. Create it yourself in *Parties > Sales Agents* (an **INTERNAL** agent linked to the
   user) only if you want a particular code or name. To stop someone selling, archive their
   agent: the till then refuses their sales until it is reactivated.
5. **At least one manager.** A user with the **Branch Manager** role (or another role that
   holds the same approvals). The till asks a manager to approve refunds, the X-read and
   Z-read drawer reports, and discounts larger than a cashier may give alone. The manager
   types their own username and password at the till; the cashier stays signed in.

> The super-administrator account cannot sell at a till. Use a real cashier account.

---

## 4. Installing on a till PC

Each version comes two ways, holding exactly the same app:

- `OrbixPOS-{{VERSION}}-setup.exe` - the installer. **Use this one.**
- `OrbixPOS-{{VERSION}}-windows.zip` - the same files to unzip by hand, for a PC where the
  installer cannot be used.

### With the installer (recommended)

1. Close OrbixPOS if it is open (the installer waits until it is closed).
2. Run `OrbixPOS-{{VERSION}}-setup.exe`.
3. Leave *Put an OrbixPOS shortcut on the desktop* ticked. Leave *Reset this till's settings*
   unticked (see section 8 for when to use it).
4. Click *Install*, then *Finish*. OrbixPOS starts.

The installer needs no administrator password: it installs for the Windows user running it,
into `%LOCALAPPDATA%\Programs\OrbixPOS`. It adds an **OrbixPOS** shortcut to the desktop and
the Start menu, and an entry under *Settings > Apps*, which is how it is removed.

**A till set up from the zip** before the installer existed does not need to be removed
first. The installer finds the old copy through its desktop or Start-menu shortcut (or at
`C:\OrbixPOS`), installs over it in the same folder, keeps the `certs` folder and the
settings, and replaces the old desktop shortcut with the new **OrbixPOS** one.

### From the zip

1. Make a folder, for example `C:\OrbixPOS`.
2. Unzip everything in this zip into it, keeping the folder structure (right-click the zip >
   *Extract All*). Do not run the app from inside the zip.
3. Optional: right-click `pos_app.exe` > *Send to* > *Desktop (create shortcut)*, so the
   cashier can start the till from the desktop.
4. Start `pos_app.exe`.

To remove a zip copy, delete the folder (and see section 8 for the settings).

### "Windows protected your PC"

Windows may show this the first time the installer or `pos_app.exe` runs. Click *More info*
and then *Run anyway*. This happens because the app is not signed with a commercial
certificate; it does not mean anything is wrong.

---

## 5. First run: server setup and receipt printer

Server setup is hidden so nobody changes it by accident. On the sign-in screen, tap the
version text at the bottom (*OrbixPOS {{VERSION}}*) **seven times** quickly; the till counts down
after the fourth tap. On a new till that cannot reach the ERP yet, a **Server setup** link also
appears below *Sign in* after the first failed sign-in. The *Setup & diagnostics* window opens.

### ERP host

Type the address of your OrbixERP server: the scheme and the host (and port) **only**, with
nothing after it. The app adds `/api/v1` itself.

| Address | When |
|---|---|
| `http://192.168.1.10:8080` | OrbixERP server installed with the standard server bundle (port 8080) |
| `http://192.168.1.10:8081` | OrbixERP installed as a Windows service on a shop PC (port 8081) |
| `https://erp.mycompany.co.tz` | A server with HTTPS turned on |
| `http://localhost:8081` | The server is on this same PC (the box may already show this) |

Use the same address people type in the browser to open OrbixERP, without anything after the
host or port - your administrator or supplier knows it. Do **not** add `/api/v1` or any other
path; the app adds `/api/v1` itself and the test fails if it is there twice.

Click **Test connection**. You should see "Reachable - ERP is UP." If you see "Could not
reach the ERP at this host.", see section 9.

### Receipt printer

| Setting | What to choose |
|---|---|
| Printer | The receipt printer, from the list. |
| Paper width | 58 mm (32 columns) or 80 mm (48 columns) - match the paper in the printer. |
| Print mode | "Thermal (ESC/POS + cut)" for a thermal receipt printer; "Plain text" only for a printer that prints garbage in thermal mode. |
| Open cash drawer after printing | Tick it if a cash drawer is connected to the printer (thermal mode only). |

Click **Test print**. The test slip shows two amounts that must line up flush on the right
edge. If they wrap or run off the edge, the paper width does not match the paper.

Click **Save**. Then sign in with the cashier's username and password and open the shift (the
user manual explains opening a shift).

The setup window is only on the sign-in screen. To change the server or the printer later,
sign out first.

---

## 6. HTTPS: when the server uses its own certificate

Skip this section if the ERP host starts with `http://`, or if your server has a real
certificate from a public authority (the browser shows a padlock without any warning).

If the server uses a self-signed certificate (the browser warns that the connection is "not
private"), the till refuses to connect until it is told to trust that server. *Test
connection* then says "Could not reach the ERP at this host." Clicking through a warning is
not possible in the till, on purpose.

To trust the server:

1. **Get the server's certificate authority file.** On a standard OrbixERP server with HTTPS
   turned on, the server administrator runs:

   ```
   docker exec orbixerp-caddy cat /data/caddy/pki/authorities/local/root.crt > orbixerp-ca.crt
   ```

   For any other setup, ask your supplier for the server's CA certificate. It must be a text
   file that starts with `-----BEGIN CERTIFICATE-----`.
2. **Put it next to the app.** On the till PC, make a folder named `certs` next to
   `pos_app.exe` (for example `C:\OrbixPOS\certs`) and copy the file into it. The name does
   not matter as long as it ends in `.crt` or `.pem`. One file per server is fine.
3. **Restart the till.** Close OrbixPOS completely and start it again. The till reads the
   certificates only when it starts.
4. **Use the right name.** In *Server setup*, the ERP host must use the same name the
   certificate was made for - usually the name, not the IP address.

The certificate check stays fully on. The till trusts only the public authorities and the
files in the `certs` folder.

If the server's certificate store is ever lost and recreated, every till stops connecting at
once. Repeat the steps above with the new file.

---

## 7. Upgrading to a new version

1. Ask each cashier to finish the sale in progress. A shift can stay open; the till resumes
   it after the upgrade.
2. Close OrbixPOS.
3. Run the new version's `OrbixPOS-<version>-setup.exe`. It replaces the installed version in
   place: do not uninstall first. (From the zip instead: unzip the new version over the old
   folder, replacing the files, and keep the `certs` folder.)
4. Start OrbixPOS. The server address, printer settings and sign-in are kept.
5. Do a test sale and print a receipt before the shop gets busy.

Check the version: it shows at the bottom of the sign-in screen and at the bottom of the
Session menu, and must match this guide's title. To go back, run the previous version's
setup.exe the same way (or unzip its zip over the folder).

The till and the ERP server are upgraded separately. Your supplier tells you when a new till
version needs a newer server.

---

## 8. Where the till keeps its settings

Settings are stored for the Windows user, not in the app folder:

```
%APPDATA%\net.otapp\Orbix POS\shared_preferences.json
```

(Paste the folder part into the File Explorer address bar to open it.)

That file holds the server address, the printer settings, the sign-in, and the last 50
receipts the till can reprint without the network.

- **Moving a till to a new PC:** install the app, then run *Server setup* again. Shifts and
  sales live on the server, not on the PC.
- **Starting completely fresh** (for example when OrbixPOS stays on its loading screen and
  never reaches sign-in): run the setup.exe again and tick *Reset this till's settings*. It
  renames the folder to `Orbix POS (reset <date and time>)` rather than deleting it, so the
  old settings can still be looked up. Without the installer: close OrbixPOS and rename that
  folder yourself. Either way the till forgets the server, the printer and the sign-in;
  nothing is lost on the server. Write down the server address and the printer settings
  first.
- **Sales made offline** (when offline selling is switched on) wait in the `offline` folder
  inside it until the server can be reached. Before resetting a till that sold offline, sign
  in while the server can be reached so they are sent; the installer warns if some may still
  be waiting.
- Uninstalling keeps this folder, so reinstalling brings the till back as it was.
- Each Windows user on the same PC has separate settings.

---

## 9. Troubleshooting

### `pos_app.exe` does not start, "MSVCP140.dll was not found"

Install the Visual C++ Redistributable (section 2).

### `pos_app.exe` does not start, nothing happens

Run the setup.exe again: it puts back every file. From the zip: check every file from the zip
is in the folder, next to `pos_app.exe`, including the `data` folder. Unzip again if unsure.

### OrbixPOS stays on its loading screen and never reaches sign-in

Wait two minutes: a till that cannot reach the server tries for a while before it shows the
sign-in screen with a message. If it still does not get there, close it, end any `pos_app`
left in Task Manager, and reset the till's settings (section 8).

### "Could not reach the ERP at this host."

- Open the same address in a browser on the till PC. If the browser cannot open it either, it
  is a network or server problem: check the cable or Wi-Fi, that the server is on, and the
  firewall.
- Check the address has no `/api/v1` or other path after the host or port.
- `http` vs `https`: use the one the browser uses.
- If the browser shows a certificate warning, see section 6.
- After adding a certificate, the app must be closed and started again.

### Sign-in fails with a message from the server

The message says why (wrong password, user inactive, no branch assigned). Fix it in the ERP
web app (section 3).

### The till signs in but will not open a shift, or will not post a sale

Check section 3: a till for the branch, the cashier's default branch and the Cashier role. If
the message says the sales agent record is no longer active, an administrator archived the
cashier's agent: reactivate it in *Parties > Sales Agents*.

### "You do not have permission for this action."

The signed-in user's role does not include that action. A manager can approve some actions at
the till; others need the role changed in the ERP web app.

### A till shows as in use by someone else

The till names the cashier whose shift is open on it. That cashier can sign in and resume or
close their shift. Otherwise a branch manager closes the session in the ERP web app (*Point of
Sale > POS Sessions*), for example after a PC was switched off mid-shift. The user manual has
the details.

### An item scans but the price is 0.00, or "no price"

The item has no price on the branch's price list. Fix it in the ERP.

### Scanning adds nothing, or the wrong item

- Test the scanner in Notepad (section 2): it must type the code and press Enter.
- Scanning a code that is not set up as a barcode of an item finds nothing. Add the barcode to
  the item in the ERP.
- Versions before 1.5.2 could add the previous item on fast scans; upgrade.

### A sale ends with a question about whether it went through

The network dropped, or the server was still busy, while the sale was being saved. Use the
retry the till offers: it re-sends the **same** sale, so the customer is never charged twice,
and it shows the reason the server gave. The till keeps asking about that sale, even after a
restart, until the server confirms it. If it keeps failing, keep the customer's goods and
payment aside and call a manager.

### "No receipt printer set - configure one in Setup."

Sign out, open *Server setup* (tap the version text seven times), choose the printer, *Save*.

### The receipt prints strange characters, or nothing

- Try print mode "Plain text" if the printer is not a thermal ESC/POS printer.
- Print a Windows test page from the printer's properties. If that fails too, it is the
  printer or its driver.

### The receipt wraps badly or the totals do not line up

The paper width setting does not match the paper (58 mm or 80 mm).

### The cash drawer does not open

Tick "Open cash drawer after printing", use thermal mode, and check the drawer cable is in the
printer's drawer port, not a phone socket. The drawer opens on the first print of a sale's own
receipt only - by design it stays shut for a reprint, a gift receipt, a reversed sale or a second
copy.

> **About receipts:** the OrbixPOS receipt is an ordinary sales receipt. It is **not** a TRA
> fiscal (EFD/VFD) receipt and carries no TRA verification code. Issue fiscal receipts the way
> your business does today.

---

## 10. Getting help

When you contact your supplier, send:

- the version (shown at the bottom of the sign-in screen) and the *Build* line from the
  top of this guide;
- the till name and branch, and the cashier signed in;
- the date and time it happened;
- a photo or screenshot of the message on the screen (the exact words matter);
- for printing problems, the printer make and model and a photo of the receipt.

---

## 11. What is new in this version

{{NOTES}}
