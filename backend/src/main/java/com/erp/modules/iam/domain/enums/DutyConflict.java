package com.erp.modules.iam.domain.enums;

import lombok.Getter;

/** Two permissions one person should not hold together (ADR-0084 B-4). */
@Getter
public enum DutyConflict {
    SUPPLIER_PAY("Can add a supplier and pay it", "SUPPLIER.MANAGE", "AP.PAYMENT.RUN"),
    BILL_PAY("Can enter a supplier bill and pay it", "AP.BILL.ENTER", "AP.PAYMENT.RUN"),
    PAYMENT_REVERSE("Can pay a supplier and reverse the payment", "AP.PAYMENT.RUN", "AP.PAYMENT.REVERSE"),
    ORDER_APPROVE("Can raise a purchase order and approve it", "PURCHASE.ORDER.CREATE", "PURCHASE.ORDER.APPROVE"),
    REQUISITION_APPROVE("Can raise a purchase request and approve it",
            "PURCHASE.REQUISITION.CREATE", "PURCHASE.REQUISITION.APPROVE"),
    ORDER_RECEIVE("Can order goods and receive them", "PURCHASE.ORDER.CREATE", "PURCHASE.RECEIVE"),
    RECEIPT_REVERSE("Can record a customer receipt and reverse it", "AR.RECEIPT.RECORD", "AR.RECEIPT.REVERSE"),
    RECEIPT_WRITE_OFF("Can take a customer's money and write off the debt", "AR.RECEIPT.RECORD", "AR.WRITEOFF"),
    CREDIT_SELL("Can set a customer's credit and sell to them", "CUSTOMER.CREDIT.MANAGE", "SALES.INVOICE.CREATE"),
    TILL_RECONCILE("Can run a till and check its cash", "POS.SESSION.CLOSE", "POS.SESSION.RECONCILE"),
    CASH_RECONCILE("Can record cash entries and reconcile the account", "CASH.ENTRY.RECORD", "CASH.RECONCILE"),
    COUNT_POST("Can count stock and post the count", "STOCK.COUNT.CREATE", "STOCK.COUNT.POST"),
    WRITE_OFF_APPROVE("Can write off stock and approve it", "STOCK.WRITEOFF.CREATE", "STOCK.WRITEOFF.APPROVE"),
    JOURNAL_PERIOD("Can post journals and close or reopen periods", "GL.POST", "GL.PERIOD.CLOSE"),
    EMPLOYEE_PAYROLL("Can add an employee and run payroll", "HR.EMPLOYEE.MANAGE", "HR.PAYROLL.RUN"),
    PAYROLL_APPROVE("Can run payroll and approve it", "HR.PAYROLL.RUN", "HR.PAYROLL.APPROVE"),
    PAYROLL_PAY("Can run payroll and pay it out", "HR.PAYROLL.RUN", "HR.PAYROLL.DISBURSE"),
    POLICY_DECIDE("Can change approval rules and approve", "APPROVALS.POLICY.MANAGE", "APPROVALS.DECIDE"),
    USER_ROLE("Can add users and change what roles allow", "USER.MANAGE", "ROLE.MANAGE");

    private final String title;
    private final String permissionA;
    private final String permissionB;

    DutyConflict(String title, String permissionA, String permissionB) {
        this.title       = title;
        this.permissionA = permissionA;
        this.permissionB = permissionB;
    }
}
