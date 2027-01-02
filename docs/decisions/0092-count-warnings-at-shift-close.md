# ADR-0092: Warnings about a cash count, before the shift closes

Status: Accepted (owner approval 2027-01-02, "the parts which do not touch migrations"). No migration. Issue #590. Extends ADR-0084.

## Problem

A difference between the counted and the expected cash is booked as cash over or short when the shift is reconciled. Two mistakes are not
differences at all: mobile money or card takings typed into the cash, and cash left from the shift before when the opening float was entered
as zero. Both put gains in the accounts that never happened.

## Design

**One check, on the server.** `POST /api/v1/pos/sessions/uid/{uid}/count-check` takes the body of the close and returns a list of warnings.
It changes nothing and refuses nothing. The web, the till and the phone app all call it, then ask "go back and check" or "close anyway".
When the check cannot be reached the shift closes as before. Permission: `POS.SESSION.CLOSE`.

| Code | When | Who is told |
|---|---|---|
| `OTHER_MONEY_IN_CASH` | the cash is over by exactly the mobile money, card or cheque takings, or all of them together | people who may reconcile |
| `SAME_AS_OTHER_COUNT` | the cash and another payment type were counted as the same amount | everyone |
| `LAST_COUNT_IN_CASH` | the count equals what the shift before counted on that till, and the opening float is less than that | everyone |
| | the cash is over by exactly that amount | people who may reconcile |
| `OTHER_MONEY_NOT_COUNTED` | the shift took that kind of money and no total was entered | everyone |

**Counting blind stays blind (POS-04).** A cashier who may not reconcile never gets a warning that depends on the expected cash. Otherwise
trying amounts until the warning appears would give the expected cash away. They get only the rules built from what they typed or already
know. The price is that a blind cashier who adds mobile money to the cash is often not stopped at the close; the person who reconciles is.

**The person who reconciles** sees the same warnings on the closed shift (`countWarnings` on the session) before the difference is booked.

**Opening float.** `GET /api/v1/pos/sessions/last-count?tillUid=` returns the last count on a till, unless that shift is on a bank deposit.
The screens offer it as the opening float; nobody is made to use it. Permission: `POS.SESSION.OPEN`.

**Waiting shifts** closed two days ago or more are marked in the POS Sessions list.

## Not built, because each needs a migration

- A notification that closed shifts are waiting (a new alert type).
- A company switch to stop asking for the mobile money and card totals. The warning can be passed with one press instead.
