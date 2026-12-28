# ADR-0088: Sending accounts for email, SMS and WhatsApp

Status: Accepted (owner approval 2026-12-28). Migrations V148 and V149. Issue #575. Extends ADR-0024.

Step 1 (this ADR's code) covers accounts, email, alert settings and approval alert emails. SMS (Beem), WhatsApp (Meta), prepaid
SMS bundles, and the till, void and daily summary alerts are later steps.

## Rulings

1. Account passwords live in the database, encrypted. The key lives outside it (`ERP_SECRETS_KEY`).
2. A tenant uses the platform's account or its own, per channel, or turns the channel off. The default is the platform's for email and
   off for every other channel.
3. An account belongs to the tenant. One company may have its own as an exception.
4. Only someone who holds `NOTIFICATION.PROVIDER.MANAGE` in every active company of the tenant (at any branch) may change the shared
   accounts and the choice. Others change their own company's account only.
5. Until daily summaries exist, only approval alerts are emailed. The rest stay in the app.
6. An alert marked required cannot be muted.
7. The platform operator sees each tenant's usage, sets a daily limit (200 emails by default, or a tenant's own number) and can stop one
   tenant's use of the platform's accounts, or all sending. The stop for all also covers tenants' own accounts and subscription notices.

## Design

**Provider = adapter.** `ChannelAdapter` names its channel, its fields and how to send. The table and the screen follow the fields, so
a new provider is one new class.

**Encryption.** AES-256-GCM, bound to the row's uid, so a value copied to another row does not open. The stored text names its key, and
`ERP_SECRETS_PREVIOUS_KEYS` keeps old ones readable while a key is changed. With no key the app starts, but passwords cannot be saved.
Installers create the key once and never replace it. Reads return the last characters only. Archiving erases the secret. Tenant exports leave it out.

**Life of an account.** DRAFT, tested, ACTIVE, INACTIVE, ARCHIVED. It must pass a test before it is turned on. Changing the connection
sends it back to DRAFT. Changing the server, port or user name drops the saved password, so it can never be sent to a server
its owner did not choose.

**Sending** happens after the business transaction commits, on its own threads. Accounts are tried in order. The next one is
tried only when the server clearly refused the message. A lost connection after the message was handed over counts as "unknown" and
is not retried, because a second account could send it twice. An own account never falls back to the platform's.

**Mail servers.** Encryption is required whenever there is a login. A tenant's account may not point to a private network address, except on a
customer's own server (`ERP_MAIL_ALLOW_PRIVATE_HOSTS=true`).

**Limits and stops (V149).** Checked just before each message, not when the alert is raised, so a stop also holds back messages already
waiting. One statement counts the message and checks the limit, so simultaneous messages cannot pass it. A clear refusal gives the
place back; an unknown outcome does not. The day runs midnight to midnight in Dar es Salaam for every tenant. The operator's own notices and
test messages are not counted. The operator may test its accounts during a stop. The stop reason is left out of a tenant's data export.

**Log.** Every email leaves a delivery row with the account used, or one row with the reason it was not sent.

## Consequences

- A lost key means typing the account passwords again. Nothing else is lost.
- Emails waiting in memory are lost if the server stops at that moment. The alert is still in the app, and the delivery row stays PENDING.
- Messages held back by a stop or limit are not sent later. This includes subscription notices, which are published once.
- `minimum_amount` and `daily_time` (V148) are unused until the next step.
