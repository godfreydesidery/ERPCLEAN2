# ADR-0094: Set-up check

Status: Accepted (owner approval 2027-01-02, "the parts which do not touch migrations"). No migration, no new permission. Issue #591.

## Problem

Much of what goes wrong after go-live is set-up. No screen says what is missing, so wrong figures build up for weeks.

## Design

**One page per company,** Set-up Check. Each line says what was found, why it matters, and links to the screen that fixes it. It only reads.
A check is one query (`SetupCheck`) that returns a name per thing found; the wording and the link are on the screen.

**A line follows the permissions of the screen it links to.** A person who could not put it right does not see it.

| Check | Shown when |
|---|---|
| Company details | no TIN or no legal name |
| VRN | VAT registered without one |
| Cost with VAT | more than half of at least 20 sales in 30 days are below cost before VAT and not after it |
| Takings in cash | card or mobile money in 30 days, and no account chosen for it |
| Shifts nobody can reconcile | closed for 3 days, and nobody allowed has signed in for 14 days. Not shown where cashiers may reconcile their own |
| No expense | none in 30 days, in a company selling for longer than that |
| Goods not billed | received more than 14 days ago at a cost, with no supplier bill |
| Sold, not stocked | 5 sales or more in 30 days, not kept in stock, no recipe |
| Serial in the name | 15 digits, or "IMEI", "S/N" or "Serial no" with a number, and serial tracking is off |
| Opening stock corrected | at least 10 products and a fifth of them, within 14 days. Shown for 60 days |
| No selling price | for sale, with no price in force |
| Never signed in | account older than 7 days, with no till PIN |
| One account does all | 50 sales or more, and every sale, delivery and shift in one name, while other accounts exist |
| Plan limit | nine tenths or more used. A note, not an open item. A limit of one is left out |

**The tenant list** shows the platform operator each tenant's open items, last sale and last sign-in, in a separate request so the list
does not wait for it. It marks a sign-up older than 14 days that never sold and that nobody uses, and tenants with the same name or TIN.
No figures or user names of a tenant are shown.

## Left out

Dismissing a line with a reason needs a table, so a line stays until it is put right. The limits above are fixed for the same reason.
