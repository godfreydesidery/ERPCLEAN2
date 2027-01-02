# ADR-0093: Expenses, supplier debts and unknown costs in plain words

Status: Accepted (owner approval 2027-01-02, "the parts which do not touch migrations"). No migration, no new permission. Issue #592.
Extends ADR-0091 ruling 3 and ADR-0024.

## Problem

Small businesses without an accountant leave expenses and supplier bills out, because the screens ask for ledger accounts. Profit then
looks higher than it is, and nobody can say what is owed.

## Design

**Expenses by kind.** Record Expense (web and phone) asks what the money was for, how much, from which account and when. The server picks
the ledger account. The entry itself is the ordinary direct cash or bank entry, so the books, limits and approvals are unchanged.

| Kind | Account |
|---|---|
| Rent | 5200 |
| Wages | 5300 |
| Electricity, water, internet | 5400 |
| Transport | 5410, created on first use |
| Other | 5490 Other Expenses, created on first use |

The till's own expense account (5175) is not used: it lies inside the cost of sales band. The same expense twice within two minutes is
refused, and so is a future date. Repeat only fills the form in.

**A bill from a receipt.** A goods receipt asks whether the goods were paid for. "Paid now" and "Pay later" enter and match the supplier's
bill from the receipt itself, then "Paid now" opens the ordinary payment screen. Goods already on a bill are not billed twice. A delivery
without an order can still not be paid until a manager approves it, where the company asks for that.

**Who Do We Owe** is the supplier ageing in one plain list, oldest debt first. Suppliers in credit are left out.

**Unknown cost is one rule.** The Sales Summary, the Sales Report and the Profitability Report now share it (`NoCostSql`). Goods that
recorded no cost show a dash and are left out of the margin. ADR-0091 had changed the first report only.

**In every plan (owner ruling 2027-01-02).** Recording expenses and entering and paying supplier bills are part of Basic. Cash accounts,
transfers, reconciliation, cheques, petty cash, supplier debit notes and supplier opening balances stay in Standard. On Basic a person
lists only the expenses they recorded, because seeing all cash entries needs `CASH.VIEW`, which is in Standard.

## Consequences

- Cash / Bank Entry uses the same permission as Record Expense, so it is open on Basic too.

- Past margins in the Sales Report and the Profitability Report change where such goods were sold. Sales figures do not.
- The Sales Report still shows a recipe dish at zero cost, because the cost is on its ingredients. The Profitability Report puts it on the dish.
- "No expenses recorded" is shown beside the profit on the dashboard and the Income Statement when the period has no operating expense.

## Left out

A company's own list of expense kinds and a photo of the receipt both need a new table. Billing a receipt from the phone was not asked for.
