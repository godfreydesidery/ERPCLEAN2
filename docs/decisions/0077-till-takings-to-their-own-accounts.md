# ADR-0077: Card, mobile money and cheque takings to their own accounts

- **Status:** Accepted (2026-12-26). The owner approved the rules below and migration V121.
- **Builds on:** ADR-0016 (cash and bank), ADR-0041 D3 (payment instrument), ADR-0042 D-3 (POS tenders).
- **Gap:** #491.

## Context

`sales_invoice_payments.cash_bank_account_id` already decides which GL account a payment is debited
to, and the cash book mirrors the journal. But the till never sends an account, so the column is
empty and every tender posts to the company Cash account. Cash in the books is then more than the
drawer holds, and the bank and mobile money accounts show nothing until someone moves the money by hand.

## Decision

1. **One settings table, `pos_tender_accounts`.** A row says "this tender goes to this account" for
   the company, one branch or one till. The narrowest row wins: till, branch, company.
2. **The server decides, when the payment is saved.** The account is written on the payment row, so
   changing a setting never moves a past sale, even one that has not posted yet. The till app does
   not change. An account named by the till is still honoured, but only if it is an active account of
   the same company; otherwise it is ignored and the setting is used.
3. **CASH and COMPLIMENTARY are never mapped.** Cash belongs to the drawer count; complimentary has
   its own expense account. The account behind the GL `CASH` setting cannot be chosen either.
4. **Nothing set = as before.** An empty table gives exactly the old postings.
5. **A setting never blocks a sale.** A missing account is a warning on the web, not an error. A debt
   payment uses the receipt service, which refuses an unusable account, so in that case it falls back
   to the company default.
6. **An account in use cannot be deactivated.** The accountant must change or remove the setting
   first.
7. **Permission: the existing `CASH.ACCOUNT.MANAGE`.** Choosing where money is booked is an
   accounting decision, not a till one. Every change is audited. The panel is on both POS Tills and
   Cash & Bank Accounts because the roles that hold this permission cannot all open POS Tills.

It covers counter and phone sales, restaurant bills, offline sales (including held sales posted later,
ADR-0076) and debt payments at the till.

## Consequences

- Cash in the books matches the drawer from the day the accounts are set. Expected cash at close is
  unchanged: it already counted cash tenders only.
- A reversed sale takes the money back out of the account it went into, because it reverses the
  original journal.
- An item return is refunded in cash (ADR-0072), so a returned card sale leaves the card money in the
  bank and reduces Cash. That is what physically happens.
- Takings booked before the setup stay in Cash. They are moved with a Cash Transfer, which keeps the
  cash book and the ledger equal; a manual journal would not.
- Payments entered on back-office invoices are not mapped. They can be added later through the same
  lookup.
- Card fees and settlement delays are not modelled: the full amount is booked to the account when the
  sale is made.
