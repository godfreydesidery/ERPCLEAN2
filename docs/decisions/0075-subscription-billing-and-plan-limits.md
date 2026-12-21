# 0075 — Subscription billing, reminders, and fairer plan limits

- **Status:** Accepted (2026-12-10). Owner rulings A–H and the products cap, from the 2026-12-10
  review of ADR-0069 against the pharmacy system's billing. The DDL
  (`V120__subscription_billing.sql`) was approved as shown, and the products-cap override column
  was approved the same day as an addition to it.
- **Builds on:** ADR-0069 (plans, caps, the non-payment ladder), ADR-0074 (Mobile POS add-on),
  ADR-0068 (offline POS sync), ADR-0024 (notifications), ADR-0009 (transactional outbox).
- **Amends ADR-0069:** D-6 (a suspended tenant's administrators may now sign in to read; offline
  sales made while read-only are deferred instead of held), D-5 (what takes a user seat), D-8
  (payments can settle an invoice). Everything else in ADR-0069 stands.
- **Tracked in:** GitHub issue #455.

## Context

ADR-0069 v1 left billing to the operator: a payment was a free-form row that moved paid-until. There
was no price list, no invoice, no reminder before the ladder bit, and nothing told a tenant *why*
a screen was missing. It also counted every active user as a seat, so a restaurant could not add PIN
waiters without buying a bigger plan. Once suspended, nobody at the tenant could sign in even to see
what they owed. The pharmacy system (pharmacy-core-api) had a price table, numbered invoices and
reminders. We took those ideas, but not its stored status and nightly state machine. The ERP keeps
ADR-0069's computed stage.

## Decision

### D-1 · A price list (ruling A)

`subscription_prices` holds one price per billable item (each plan and each add-on) and billing
cycle (monthly, quarterly, half-yearly, annual). Prices **exclude VAT**. The operator edits the list
on the platform console. A tenant can instead have a **contract price**
(`organisation_subscriptions.contract_amount`/`contract_currency`, both or neither): one negotiated
amount per period that replaces the list. A custom cycle has no list price and needs a contract
price.

### D-2 · Numbered invoices; a payment against one moves paid-until (rulings A, G)

- `subscription_invoices` and `subscription_invoice_lines`, numbered `SUB-000001` from a sequence.
  An issued number is never reused.
- **Period:** it starts the day after the due date (paid-until, or the trial end), so paying carries
  on from where the last period stopped. A suspended tenant, or one that never lapses, restarts
  from today. The period lasts one billing cycle, or ends on the operator's date for a custom
  cycle. **Due date:** the current due date.
- **Charges:** the contract line, or the plan line plus one line per add-on held. A missing price is
  refused, never guessed. Prices in different currencies are refused too.
- **VAT:** `erp.subscriptions.vat-rate` (default 18%) is added on top (HALF_UP to cents). The seller
  (the platform organisation's primary company, with its TIN/VRN) and the buyer are copied onto the
  invoice when it is issued, so later edits never change an issued tax document.
- **One open invoice per tenant** (partial unique index). A change to the plan, add-ons, cycle,
  contract, paid-until or trial **voids** the open invoice, because it was priced on the old terms.
  A free-form payment that moves paid-until voids it too.
- **Payment:** with `invoiceUid`, the amount and currency must equal the invoice total, the invoice
  becomes PAID, and paid-until becomes the period end (`subscription_payments.invoice_id`, unique).
  Without one, paid-until is required and may not move back unless the operator confirms it
  (`allowEarlierPaidUntil`). A payment can never be dated in the future.
- **The stage stays computed** from dates (ADR-0069 D-6). Invoices only feed paid-until, so voiding
  one is always safe: the next run issues a fresh one.
- **Nightly run** (`SubscriptionLifecycleJob`, `erp.subscriptions.lifecycle.cron`, default 02:20
  Africa/Dar_es_Salaam): for each tenant, in its own transaction, it issues the next invoice once
  today is within `erp.subscriptions.invoice-lead-days` (7) of the due date. A suspended tenant is
  not invoiced automatically; the operator restarts it with "Issue now". The run is idempotent.

### D-3 · "Not in your plan" (ruling E)

`/auth/me`'s subscription summary lists the modules the plan lacks (`lockedModules`). Each entry
carries the same code-to-module rule the server applies (prefixes, exact codes, exceptions) and
where the module is available ("Premium plan", "Restaurant add-on"). Menus are unchanged. A route
blocked for a code in a locked module shows a "Not in your plan" page. Administrators get **Request
upgrade**; other staff are told to ask their administrator.

### D-4 · Seats: only users beyond the waiter bundle count (ruling D)

The user cap counts **seats**: active, non-root users whose active role grants confer at least one
permission outside the global `WAITER` role. A user with no roles, or with waiter-level roles only,
takes no seat (`OrganisationSubscriptionRepository.countSeats`). So creating a user no longer checks
the cap. It is checked when a seat can appear:

- a role is granted;
- a tenant role's permissions are widened;
- a user is re-enabled.

The check locks the subscription row, counts before and after the change, and refuses only when the
change raised the count above the cap. A tenant already over the cap after a downgrade keeps
working. Refusals give the numbers, e.g. "Your Basic plan allows up to 5 users, and 5 are in use."

### D-5 · Reminders, by email (ruling F, as amended 2026-12-10)

The nightly run publishes `SUBSCRIPTION.NOTICE` (outbox) for the notice that applies today:

- 7, 3 and 1 days before the due date (buckets 4–7, 2–3, 0–1 days);
- overdue (grace);
- read-only;
- suspended.

Each key `subscription:{org}:{bucket}:{due}` is published **once**. Before publishing, the run
checks the outbox for an event with that key, using the (aggregate_type, aggregate_id) index. The
notifications module emails the tenant's administrators (active holders of `COMPANY.MANAGE` with an
email address). **Email only, no in-app notice:** the owner ruled this on 2026-12-10, because an
in-app notice needs new `notification_types` keys, and V21 fixes the allowed keys with a CHECK
constraint, which would mean more DDL. The banner and the My subscription page already show the
same state in the app. The operator, who holds no roles, gets a daily summary email
(`SUBSCRIPTION.OPERATOR_SUMMARY`) at `erp.subscriptions.operator-email`. No SMTP, or a blank
address, means no email is sent.

### D-6 · Upgrade requests (ruling E)

A tenant administrator can ask for an upgrade (an optional module and a note). Only one request can
be open per tenant. Requests are stored in `subscription_upgrade_requests` for the operator's
desk, which marks them done or declined. They are not sent as notifications, because the operator
holds no roles.

### D-7 · Suspended: administrators may read (ruling B)

Sign-in refuses a suspended tenant's users **after** the password is verified, so the refusal never
discloses the tenant's state to someone guessing names. It lets in holders of `COMPANY.MANAGE` in
their default scope. The refresh check works the same way. PIN sign-in stays refused. For those
administrators, the access guard allows GET/HEAD, document rendering (exports, reprints) and
the upgrade request. Every other write is refused. Their staff stay out.

### D-8 · Read-only: closing the shift works; late offline sales wait (ruling C)

While read-only, the guard also allows closing a POS session, the cash count (`reconcile`) and the
authorised X/Z reads. Selling stays blocked. Offline sales made after read-only began are no longer
written to the held-for-review list. The sync answers **`DEFERRED`**, writes nothing, and the till
keeps them: an unknown status never settles a sale there. The till sends them again on every sync,
so they post by themselves once the subscription is paid. The till tells the cashier why. A shift
with deferred sales cannot close until they post, which is the till's existing rule.

### D-9 · Clients identify themselves (ruling H)

Every request from the web, POS and OrbixHQ carries `X-Client-App` (`web` / `pos` / `orbixhq`) and
`X-Client-Version`. A tenant request without the header is logged, at most once an hour per tenant.
`erp.subscriptions.require-client-id` (**off** by default) refuses such requests. It also refuses
an OrbixHQ older than `erp.subscriptions.orbixhq-min-version` (1.4.2). The operator turns it on
once old apps are gone. Old OrbixHQ builds and the POS sent no header before this change, so the
two cannot be told apart until then.

### D-10 · Plans cap products (owner, 2026-12-10)

Products cap: Basic **500**, Standard **2,000**, Premium **10,000**, Enterprise unlimited. The count
is non-archived products across the tenant's companies. A per-tenant override is stored in
`organisation_subscriptions.max_products_override`. The check runs in `ProductServiceImpl.create`,
the only place a product is created (web, bulk import, OrbixHQ "New item", the till's "add
product"), and when a product is restored from the archive. As with every cap, nothing a tenant has
is removed.

## Consequences

- New operator endpoints, all checked again in the service as root-only:
  - `/subscription-prices`;
  - `/subscription-invoices/uid/{uid}` (with `/void`);
  - `/organisations/uid/{uid}/subscription/invoices`;
  - `/subscriptions/{due,overview,upgrade-requests}`.

  Reads need `ORG.CREATE` and writes `ORG.SUSPEND`. The tenant endpoints are `/my-subscription`
  (with `/invoices/uid/{uid}` and `/upgrade-requests`) under `COMPANY.MANAGE`. No new permission
  codes.
- The shared instance needs SMTP (`ERP_MAIL_FROM` and the mail settings) for emailed reminders and
  the operator summary. Without it no reminder is sent; the banner and the My subscription page
  still show the state.
- `TenantScopedRepositoryRulesTest` allow-lists the operator-wide queries, with reasons.

## Alternatives considered

- **The pharmacy's stored status and nightly state machine.** Rejected. ADR-0069's computed stage
  cannot drift, and a pharmacy bug (a plan change while past due voids the invoice, and the tenant
  is then never invoiced or suspended) showed the cost of the stored approach.
- **Notifying the operator through the notification system.** Rejected for now: root holds no
  roles, so no audience reaches it. Configuration email plus the console desk is enough.
- **Counting every active user as a seat.** Rejected by ruling D: waiters would push restaurants up
  a tier.

## Appendix — DDL

`backend/src/main/resources/db/migration/V120__subscription_billing.sql`, approved 2026-12-10, with
the `max_products_override` column (section 2b) approved the same day.
