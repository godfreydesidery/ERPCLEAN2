# 0074 — Mobile POS ("Quick sale") in the OrbixHQ app

- **Status:** Accepted — owner 2026-12-09 (rulings below, and the three calls at the end).
- **Date:** 2026-12-09
- **Deciders:** owner; design by the engineering assistant.
- **Extends:** [ADR-0069](0069-tenant-subscription-plans.md) (plans and add-ons). Uses ADR-0042 (POS sale),
  ADR-0073 (branch menu and branch prices), K7 discount policy, V113 shift time limit.
- **Migration:** `V119__mobile_pos.sql` — DDL in Appendix A, **approved by the owner 2026-12-09**.

## Context

Small shops with no PC want to sell from a phone. The web POS screen (`/admin/pos/sell`) can sell, but it
asks for a company, branch, open session, customer, agent and currency before the first item, which is
too much for a phone. The OrbixHQ app (`mobile_exec`) already signs in, looks up products and closes
tills, but it cannot sell.

The server already supplies most of what a simple screen needs:

- **price** is resolved on the server (contract → customer list → branch price → company list);
- **agent**: when the sale omits `agentId`, the sale goes to the caller's own agent record, and
  `InternalAgentProvisioner` creates that record on the user's first sale when they never had one
  (existing behaviour for every till and web sale). Only a user whose agent was archived, or a user
  who is not an active member of the company (root), cannot sell;
- **payment**: when the sale omits `tenders`, it is settled as one exact CASH payment;
- **customer**: every company has a walk-in customer (`CustomerKind.CASH_WALK_IN`);
- **till cap** and the non-payment ladder (read-only blocks every write, the POS included) are in place.

What is missing: a till for the phone, a way to switch the feature on and off per tenant, and the screen.

## Owner rulings (2026-12-09)

1. Users are **shop attendants**: the phone is the till. Tune for many fast sales a day.
2. Each phone user sells into their **own mobile till**, opened automatically on the first sale of the
   day and closed with the app's existing Close till screen. A mobile till counts toward the till cap.
3. The feature is a **separate paid add-on, "Mobile POS"**, switched on or off per tenant, on any tier.
   The server refuses the sale when it is off; hiding the screen is not enough.
4. v1 includes **camera barcode scan, Bluetooth printing, an optional customer picker and line
   discounts**.
5. The **server creates the mobile till** automatically; a manager does not register it.
6. A user who **cannot sell for lack of an agent** gets a clear message; Mobile POS adds no agent
   creation of its own. (Correction made while building: the existing sale path already creates a
   missing agent on a user's first sale, so this case is narrower than first described — it means an
   archived agent, or the root account.)
7. Phone sales are **non-fiscal** in v1 (the EFD/VFD file drop runs only on the Windows POS). This is
   allowed and stated in the manual and in the add-on's description.
8. V119 DDL approved as drafted.

## Decision

### D-1 · A third add-on: `MOBILE_POS`

`AddOn.MOBILE_POS("Mobile POS")` joins RESTAURANT and ORBIXHQ, stored in the new
`organisation_subscriptions.addon_mobile_pos` (default `false` for every existing tenant). The operator
switches it on the tenant subscription screen, the same way as the other two. It can be on only while
ORBIXHQ is on (see the calls at the end). `Entitlement`,
`TenantSubscriptionDto`, `UpdateTenantSubscriptionRequest` and `SubscriptionSummaryDto` gain the flag
(additive fields). Switching it is audited like every subscription change.

The ADR-0069 D-4 exemptions apply unchanged: the platform operator (root), system principals and
**tenants without a plan** are never gated. See open call 2 for what that means for LAN installs.

### D-2 · The gate is on the till, not on a header

A till with `mobile_user_id` set is a **mobile till**. The rule is enforced in the sales module where a
mobile till is used, so it holds for every client, a tampered app included:

| Action on a mobile till | Allowed when |
|---|---|
| create it (D-3) | add-on on, caller holds `POS.SESSION.OPEN` and `POS.SALE.CREATE` |
| open a session | add-on on, **caller is the till's user** |
| sell (`POST /pos/sales`) | add-on on, **caller is the till's user** (plus every existing sale rule) |
| close, reconcile, X/Z read, session reports | always, under the existing permissions |

Closing is never blocked, so a shift that was open when the add-on was switched off can still be counted
and settled. Nothing is deleted when the add-on goes off (ADR-0069 D-5); the tills and their history
stay, and new sales are refused with "Mobile POS is not part of your plan. Please contact your
provider to add it."

Ordinary tills are untouched: the Windows/Android POS and the web POS keep working on every plan.
This differs on purpose from the ORBIXHQ gate (ADR-0069 D-9), which trusts the `X-Client-App` header
because it is only a commercial gate over endpoints the web already offers. Mobile POS adds a new way
to sell, so it is checked on the data.

### D-3 · The mobile till is created and opened by the server

Two new endpoints, both scoped to the caller and the branch in `RequestContext`:

- **`GET /api/v1/pos/mobile-till`** — reads the caller's state at the current branch without changing
  anything: whether they can sell, why not (D-5), their till and its open session if any, and today's
  sales on it. The app calls this to decide what to show.
- **`POST /api/v1/pos/mobile-till/session`** — find-or-create the caller's mobile till at the current
  branch, open its session when none is open, and return the session. Idempotent: a second call returns
  the same open session.

Creation follows `PosTillProvisioner`: the company's default cash account (else its first active
one), a code from the till number generator, name **"Mobile — {user's display name}"**, and the plan's
till cap checked first (`CapResource.TILLS`). The unique index in Appendix A makes a race between two
first sales create one till, not two. The opening float is **0** unless the app sends one (the
attendant may type the cash already in the drawer; it is optional).

A mobile till belongs to **one user at one branch**. An attendant working at two branches gets one at
each.

### D-4 · A shift left open is closed by a person, not by the server

The V113 shift time limit applies to mobile tills as to any till. When yesterday's mobile session is
still open, the server does not close it (that would skip the cash count). `GET /pos/mobile-till`
reports it, and the app sends the attendant to Close till (cash count → close) before the first sale.
The next sale then opens a new session.

### D-5 · "Can I sell?" is answered before the first item

`GET /pos/mobile-till` returns `canSell` and, when false, one reason code that the app turns into a
plain message:

| Reason | App message |
|---|---|
| `NOT_IN_PLAN` | Mobile POS is not part of your plan. Please contact your provider to add it. |
| `NO_PERMISSION` | You are not allowed to sell. Ask your manager. |
| `NO_AGENT` | Your sales agent record is not active. Ask your manager to reactivate it. (Root: "This account cannot sell.") |
| `TILL_INACTIVE` | Your phone till has been switched off. Ask your manager. |
| `TILL_LIMIT` | Your plan's till limit is reached. Ask your provider. |
| `NO_CASH_ACCOUNT` | The company has no cash account for a till. Ask your manager. |
| `SHIFT_TOO_OLD` | Your till from {date} is still open. Close it first. |
| `READ_ONLY` | The system is read-only until the subscription is paid. |

The sale endpoint still enforces every rule itself; this read only spares the attendant a failed
checkout.

### D-6 · The screen and its defaults

The app adds a **Quick sale** screen: search or scan → tap to add → +/− quantity → total → payment →
**Done** → receipt (print or share).

| Field | Default | Change it? |
|---|---|---|
| Customer | the company's walk-in customer | optional picker, server search |
| Agent | omitted (the caller's own agent) | no |
| Currency | the company's base currency | no |
| Price | server-resolved at the current branch (ADR-0073) | no |
| Line discount | none | yes; above the K7 ceiling a supervisor approves on the phone (`POST /auth/verify-authority`), per line |
| Payment | exact cash | Cash / Mobile money / Card; amount tendered shows change |

- The product list is the **branch menu** (ADR-0073): items not sold at this branch do not appear.
- **Barcode scan** uses the phone camera; a scanned code goes through the same barcode lookup as the POS.
  The PWA reads barcodes with ZXing served from its own site (`web/zxing/`), because its security policy
  allows no third-party script; its `Permissions-Policy` allows the camera for the site itself only.
- **Receipt**: printed on a Bluetooth ESC/POS slip printer (the same printers the Android POS supports)
  or shared from the phone as a PDF or text (the app's existing share sheet). It carries **no fiscal
  block** and says "Not a fiscal receipt": fiscal details appear only from
  real fiscalisation (standing rule since 2026-10-02).
- **Online only** in v1. The sale is sent once with an idempotency key, so a retry after a dropped
  connection cannot ring it twice.
- **Restaurant tenants:** Quick sale is a plain retail sale; it sends nothing to the kitchen or bar.
- **Who sees what:** the app opens on Quick sale for a user who can sell (`POS.SALE.CREATE`) but
  neither reconciles tills (`POS.SESSION.RECONCILE`) nor sees stock valuation
  (`INVENTORY.VALUATION.VIEW`) — an attendant. Its menu has "Reports and more" to open the full app.
  Owners and managers see Quick sale as one more tile under Operations. Everything stays permission-
  driven; no new permission codes.

### D-7 · Other clients see mobile tills for what they are

`PosTillDto` gains `mobileUserId` (additive; null for a counter till). The till's name already
names the user ("Mobile — Asha"). The web till list labels mobile
tills; the Windows/Android POS leaves them out of its till picker. Session lists, X/Z reads and sales
reports treat them as any other till, so a manager reconciles a phone till like a counter till.

## Consequences

- One small migration; no change to existing tills, sales or tenants. Off for every tenant until the
  operator turns it on.
- Phone sales post to stock, GL and reports exactly like till sales, because they are till sales.
- A VAT-registered tenant using Mobile POS issues non-fiscal receipts from phones in v1. The operator
  decides per tenant; the manual says so.
- The OrbixHQ app gains two packages: a camera barcode scanner and a Bluetooth printer driver.
  Bluetooth printing works in the Android APKs only; the iPhone PWA shares the receipt instead (iOS
  Safari has no Web Bluetooth).
- Each brand flavour gets the feature in the next APK set; it stays hidden for tenants without it.

## Alternatives considered

- **Sell into a till that is already open at the branch.** Rejected: two people's cash in one drawer
  breaks the cash count and the Z report.
- **Gate on the `X-Client-App` header only.** Rejected for this feature (D-2): a header cannot stop a
  client from selling.
- **A tier feature instead of an add-on.** The owner chose a paid add-on so it can be sold to any tier.
- **Close a stale shift automatically.** Rejected (D-4): it would skip the cash count.

## Calls answered by the owner — 2026-12-09

1. **Mobile POS requires the OrbixHQ add-on.** The OrbixHQ app identifies itself, and a tenant without
   the ORBIXHQ add-on is refused on every call (ADR-0069 D-9). Mobile POS is therefore sold on top of
   OrbixHQ: the server refuses a subscription update that turns MOBILE_POS on with ORBIXHQ off, the
   operator screen disables the switch until OrbixHQ is on, and turning OrbixHQ off turns Mobile POS
   off with it. The D-9 gate is not reworked.
   **Owner, during the build:** a save that does not mention Mobile POS (an older console) keeps the
   current setting; Mobile POS goes off only when it is sent as off, or when OrbixHQ is turned off.
2. **LAN installs stay ungated.** They have no plan, and ADR-0069 never gates a plan-less tenant, so
   their attendants can sell from phones with nothing switched on — the same as every other module
   there. A licence key for LAN installs is a separate design.
3. **App version 1.6.0.** 1.5.0 stays reserved for the approvals inbox, low stock and sales breakdowns.

## Appendix A — DDL (`V119__mobile_pos.sql`) · approved 2026-12-09

```sql
SET LOCAL lock_timeout = '10s';

-- D-1: the Mobile POS add-on switch (off for every tenant until the operator turns it on)
ALTER TABLE organisation_subscriptions
    ADD COLUMN addon_mobile_pos BOOLEAN NOT NULL DEFAULT false;

-- D-2/D-3: a till that belongs to one phone user (NULL = an ordinary counter till, as today)
ALTER TABLE pos_tills
    ADD COLUMN mobile_user_id BIGINT REFERENCES app_users(id);

-- D-3: one mobile till per user per branch
CREATE UNIQUE INDEX ux_pos_tills_mobile_user_branch
    ON pos_tills (branch_id, mobile_user_id)
    WHERE mobile_user_id IS NOT NULL;
```

Both columns are additive (defaulted or nullable), so existing rows need no backfill. `pos_tills` is
small on every estate, so the index is built inside the migration.
