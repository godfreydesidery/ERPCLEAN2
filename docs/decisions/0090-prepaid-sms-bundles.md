# ADR-0090: Prepaid SMS bundles

Status: Accepted (owner approval 2026-12-29). Migration V153. Step 3 of issue #580. Extends ADR-0088 and ADR-0089.

Every SMS sent through the platform's account costs the platform money, so that account was closed to tenants (ADR-0088). They can now
use it, for messages they have paid for in advance.

## Rulings

1. The operator sells bundles: a number of messages at a price before VAT. The operator sets the prices and can change them at any time.
   No plan includes SMS.
2. Only the operator issues an SMS invoice. Tenants see their balance and the prices, and contact the operator to buy.
3. An SMS invoice is paid in full. The messages are added when it is paid. They never expire.
4. The tenant is warned by email once, when 20% of the last bundle is left.
5. Cancelling an SMS payment takes its messages back. The balance may go below zero; SMS then stop until the tenant buys more.
6. The operator can correct a balance by hand with a reason, but not below zero.
7. An unpaid SMS invoice leads to reminders only, like a one-off invoice.

## Design

**Invoice.** A third kind, `SMS`, beside `SUBSCRIPTION` and `ONE_OFF`. It has one line and copies the bundle's size and price, so changing a
bundle affects new invoices only. Everything else (number series, email, reminders, cancelling, voiding) is as for one-off invoices.

**Balance.** The subscription module does not touch balances. Payment and cancellation write a `SUBSCRIPTION.SMS_CREDIT` event in the
same transaction, and the notifications module applies it. A unique key on the payment and the kind of change means an event handled
twice counts once. The messages arrive a few seconds after the payment is recorded.

`notification_credits` holds the balance. `notification_credit_moves` holds every purchase, reversal and correction and is only added to. A
sent message is not a move: it is counted in `notification_daily_usage`. So balance = sum of the moves less the platform SMS used.

**Sending.** One place in the tenant's daily limit and one message from the balance are taken together, in one transaction, before the
provider is called. Taking is one conditional update, so messages sent at the same moment cannot spend more than the balance. If the
provider clearly refuses, both are given back. If the outcome is unknown, both stay used, because the message may have been sent and charged.
With no balance the delivery log says `NO_CREDIT`. Alerts in the app continue.

**Who can use it.** The choice "Use the OrbixERP account" is offered for SMS only while the platform has an SMS account turned on. A tenant's own
account is not charged. The operator's own test messages are not charged to a tenant.

**Warning.** Sent to the tenant's administrators through the platform's mail account. It is marked before it is sent, so it is never
repeated for the same bundle, also when sending it fails. The balance also shows under My subscription and Sending accounts.

**Access.** No new permission codes. Bundles, SMS invoices and corrections need `ORG.SUSPEND`, reading them `ORG.CREATE`. The tenant's balance needs
`COMPANY.MANAGE`. The tenant does not see the operator's reason for a correction, on the screen or in its data export.

**Fix made here.** Writes under `/api/v1/platform` were refused while the operator worked in the platform organisation, so sending accounts and
limits could not be saved there. They are now allowed.

## Consequences

- One message is one SMS of up to 160 characters (ADR-0088), so one unit of the balance is one SMS.
- The operator must keep credit with the SMS provider. The system does not compare it with what tenants have bought.
- A cancelled bundle that was already used leaves a balance below zero, which the next purchase first makes up for.
