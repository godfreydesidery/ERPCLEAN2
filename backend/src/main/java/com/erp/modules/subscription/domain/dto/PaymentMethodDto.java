package com.erp.modules.subscription.domain.dto;

/**
 * How to pay the platform (ADR-0089).
 *
 * @param kind         BANK or MOBILE_MONEY
 * @param currencyCode null = any currency
 */
public record PaymentMethodDto(
        String uid,
        String kind,
        String providerName,
        String accountName,
        String accountNo,
        String bankBranch,
        String swiftBic,
        String currencyCode,
        String instructions,
        int sortOrder,
        boolean active) {

    /** Whether an amount in this currency can be paid this way. */
    public boolean takes(String currency) {
        return currencyCode == null || currencyCode.equals(currency);
    }

    /** One line for an email or a printed invoice. */
    public String oneLine() {
        StringBuilder b = new StringBuilder(providerName).append(": ").append(accountNo)
                .append(", ").append(accountName);
        if (bankBranch != null) {
            b.append(", branch ").append(bankBranch);
        }
        if (swiftBic != null) {
            b.append(", SWIFT ").append(swiftBic);
        }
        if (instructions != null) {
            b.append(". ").append(instructions);
        }
        return b.toString();
    }
}
