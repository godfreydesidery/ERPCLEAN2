# ADR-0081: Customer display on the Windows till

- **Status:** Accepted (2026-12-26). **The display commands are assumed from public manuals and have
  not been tried on a real display.**
- **Gap:** POS-G37 (customer display part; camera scanning stays open).
- **Scope:** till app only. No server, web, API or migration change, and no new package.

## Context

Shops have customer displays wired to their tills, and OrbixPOS could not use them. The type first
asked for shows **digits only**: a green 7-segment LED unit of about 8 digits, mounted behind an
all-in-one till, reading `0.00` when idle, with no brand on it. Others are two lines of 20 characters.

These displays sit on a serial (COM) port, often through a USB adapter. A serial port can be missing,
unplugged, held by another program, or stuck inside its driver, and there is usually no reply from the
display at all. Selling must not depend on any of that.

## Decision

**D-1. One setting per till, off by default.** It is in Setup & diagnostics beside the printer and is
stored on the device (`cfg.display.*`). A till set up before this reads as off. Off means no port is
opened and nothing listens. It exists on Windows only; elsewhere the setting is hidden.

**D-2. Two types.** *Numbers only (LED)* is the default. *Two lines of text* has three command sets.
Port, speed and command set can all be changed on site.

| Type | Start-up bytes | A message |
| --- | --- | --- |
| Numbers only, "LED8", 2400 baud | `0C 1B 40` | `1B 73 n` (light: `0` none, `2` total, `4` change), `1B 51 41` digits `0D`; blank = `0C` |
| Text, CD5220, 9600 baud | `0C 1B 40 1B 11 1B 5F 00` | `1B 51 41` 20 chars `0D`, `1B 51 42` 20 chars `0D` |
| Text, ESC/POS, 9600 baud | `0C 1B 40 1F 01 1F 43 00` | `1F 24 01 01` 20 chars, `1F 24 01 02` 20 chars |
| Text, plain, 9600 baud | `0C` | `0C` and 40 characters |

All are 8N1 without handshake, with DTR and RTS on. The light command can be switched off for a unit
that has no lights and shows it as rubbish.

**D-3. What it shows.**

| Moment | Two lines | Numbers only |
| --- | --- | --- |
| Between sales | Shop name or own text, WELCOME | `0` (`0.00` in a currency with cents) |
| Item added or changed | Name; quantity x price, line total | **Running total** |
| Line removed | TOTAL so far | Running total |
| Payment screen | TOTAL, following a discount | Total |
| After payment | PAID, CHANGE | Change |

Numbers only shows the running total rather than the item's price followed by the total. With no
letters the customer cannot tell the two apart, and at scanning speed the price would be replaced
before it could be read.

CHANGE stays for 8 seconds after the receipt is closed, or until the next item. A held sale, sign-out
and shift close go back to idle. Closing the app or switching the display off blanks it.

Restaurant orders show nothing until the payment screen opens.

**D-4. Never a wrong amount.** The figure comes from the same basket and payment total the cashier
sees. An amount is never cut. If it does not fit, the thousands separators go, then a trailing `.00`;
if it still does not fit it is left blank. While any line has no price the total is unknown: it is
blank on numbers, and TOTAL without a figure on text. The digits display takes only digits, `.` and
`-`; the minus sign uses up one of the 8 digits.

**D-5. The sale never waits.** Callers hand over a message and get nothing back.

- All port work runs on an isolate of its own.
- One message is out at a time and only the newest waits, so there is no queue.
- A write is cancelled after 1 second. A failed port is closed and tried again after 2, 5, then every
  15 seconds, without telling the cashier, and always with what is current.
- A stuck port can delay a settings change by 2 seconds and closing the app by 0.3 seconds at most.
  It never delays a sale. Settings changes and tests run one after the other.

**D-6. Nothing private.** Never shown: customer names, notes, debts, cost, the cashier. A sale on
account shows only its total; a complimentary one shows THANK YOU. Item names do show on a text
display, in a pharmacy too. A pharmacy that does not want that can use the numbers type.

**D-7. Plain ASCII.** Accents are folded and control characters become spaces, so a product name can
never act as a command. Words follow the till's screen language.

## Left out

- **A display wired through the receipt printer.** The Windows print queue would hold totals while the
  printer is off and print or show them later, a printer without a display port would print every
  scan, and the present print call runs on the screen's thread.
- Second-screen (monitor) displays, scrolling text and brightness.

## Consequences

- Before relying on it, run **Test display** on the real unit and note its type, port and speed. The
  bytes above are what to compare if it stays blank or shows rubbish.
- A display switched on after the till stays blank until the next message.
- A working port with nothing plugged in looks the same as a working display. Only a person looking
  at it can confirm it, and the test says so.
- If a driver hangs while a port is being opened or closed, that isolate stays stuck until the driver
  lets go or Windows ends the app.

## Sources

- LED8 command sheet: <https://forum.sambapos.com/uploads/default/original/3X/c/7/c770563f7d9023f97894ff2984082d992028681d.pdf>
- CD5220/CD6220 manual, sections 5, 6.1 and 6.7: <https://cdn.barcodesinc.com/resources/CD5220_Manual.pdf>
- A second display manual with the same CD5220 and ESC/POS lists (8.2, 8.8): <https://www.jarltech.com/ger_new/new/support/cd/41.pdf>
