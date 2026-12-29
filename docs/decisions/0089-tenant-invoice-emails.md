# ADR-0089: Tenant invoices by email, how to pay, and one-off invoices

Status: Accepted (owner approval 2026-12-29). Migrations V151 and V152. Steps 1 and 2 of issue #580. Extends ADR-0075 and ADR-0088.

Before this, a subscription invoice was visible in the app only. It did not say how to pay, and nobody was told that it had been issued.

## Rulings

1. Tenants pay by bank or mobile money. The invoice shows both. The operator confirms every payment by hand.
2. Payment details are not copied to the invoice. An unpaid invoice always shows the current ones; a PDF already emailed keeps the old ones.
3. A tenant has one billing email. Without it, invoices go to the tenant's administrators. Both the operator and the tenant's
   administrator may change it, also while the tenant is read-only or suspended.
4. An email is sent when an invoice is issued (nightly or by hand) and when a payment is recorded. The PDF is attached to both.
5. An email with no clear outcome is marked and never sent again automatically. The operator decides, with **Send again**.

6. The operator can issue an invoice with their own lines (setup, training, devices). It may be open at the same time as the
   subscription invoice and uses the same number series.
7. Only one-off invoices take part payments. A subscription invoice is still paid in full before the subscription is extended.
8. An unpaid one-off invoice leads to reminders only. It never limits access.
9. A payment on a one-off invoice can be cancelled with a reason. It stays on record and the balance goes back up. An invoice with
   payments cannot be voided until they are cancelled.

Prepaid SMS bundles are step 3 of the issue. They are not covered here.

## Design

**Outbox.** Issuing an invoice or recording a payment writes one `SUBSCRIPTION.BILLING_EMAIL` event in the same transaction. If the
transaction fails, no email leaves. The event carries the invoice as it was at that moment.

**One row per address.** The handler writes a `subscription_billing_emails` row for each recipient before anything is sent. A unique key
on the event and the address means an event handled twice cannot send twice. Sending starts after that commit, on the notification
module's threads (`SendQueue`, now shared with alerts). With nobody to send to, one row says so.

**Outcome.** SENT, FAILED with a reason that is safe to show, or UNKNOWN. A row still PENDING after 10 minutes is shown as UNKNOWN: the
server stopped before it could record the result.

**Account.** The platform's own mail accounts are used. These emails do not count toward a tenant's daily limit, and "stop
everything" stops them too.

**PDF.** Made on request with the documents module's renderer and never stored. The seller's and buyer's name, TIN and VRN are those copied when
the invoice was issued. A paid or void invoice does not say how to pay.

**Reminder.** The reminder 7 days before the due date is skipped when the invoice was issued within those 7 days, because
the invoice email carries the same news. The other reminders are unchanged and still go to the administrators.

**One-off invoices.** They share the invoice table, with a kind and without a plan or period. The balance is never stored: it is the total
less the payments that are not cancelled. Recording or cancelling a payment, voiding, and reminding all lock the invoice row first, so
two payments at the same moment cannot exceed the total. The tenant does not need a plan.

**Cancelling a payment.** Allowed only when the payment has no paid-until date. A subscription payment has already moved the plan's date, so it is
corrected with a new payment, as before. The tenant sees that a payment was cancelled, but not the operator's reason.

**One-off reminders.** Sent by the nightly run to the billing email, with the PDF: once from 3 days before the due date, then once
from 1, 7, 14 and 30 days after it. A missed night does not lose one. The first is skipped when the invoice was issued in those 3 days.
After the last one, the operator follows up from the list of unpaid one-off invoices.

**Access.** Payment details, sending and the billing email are changed with `ORG.SUSPEND` and read with `ORG.CREATE`. The tenant's side needs
`COMPANY.MANAGE`. There are no new permission codes. Payment details are never deleted, only hidden, and every change is audited.

## Consequences

- Until the operator adds payment details and turns on a platform mail account, invoices are still issued, but they do not say how to
  pay and each email is marked as not sent.
- Voiding an invoice or cancelling a payment sends nothing. A tenant may still hold the PDF of a voided invoice, so the operator must tell them.
- A payment recorded with amount zero (free time given) is not confirmed by email.
- Emails waiting in memory are lost if the server stops at that moment. They show as UNKNOWN and can be sent again.
