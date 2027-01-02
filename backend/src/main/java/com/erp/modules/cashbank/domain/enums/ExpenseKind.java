package com.erp.modules.cashbank.domain.enums;

/**
 * What an expense was for, in the words a shop owner uses (ADR-0093), and the expense account it
 * posts to. The first three are in every company's standard chart; the others are added to the chart
 * the first time somebody records one.
 *
 * <p>None of them may sit in 5100-5199: the income statement reads that band as cost of sales.
 */
public enum ExpenseKind {

    RENT("Rent", "5200", null),
    WAGES("Wages and salaries", "5300", null),
    UTILITIES("Electricity and water", "5400", null),
    TRANSPORT("Transport", "5410", "Transport"),
    OTHER("Other", "5490", "Other Expenses");

    private final String label;
    private final String accountCode;
    private final String createdName;

    ExpenseKind(String label, String accountCode, String createdName) {
        this.label = label;
        this.accountCode = accountCode;
        this.createdName = createdName;
    }

    public String label() {
        return label;
    }

    public String accountCode() {
        return accountCode;
    }

    /** The name of the account to add when the company has none; null for a standard account. */
    public String createdName() {
        return createdName;
    }

    /** The kind an expense on this account belongs to; null for any other account. */
    public static ExpenseKind of(String accountCode, String accountName) {
        for (ExpenseKind k : values()) {
            if (k.createdName == null ? k.accountCode.equals(accountCode)
                    : k.createdName.equalsIgnoreCase(accountName)) {
                return k;
            }
        }
        return null;
    }
}
