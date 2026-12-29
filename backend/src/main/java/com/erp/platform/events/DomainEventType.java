package com.erp.platform.events;

/**
 * Canonical event-type and aggregate-type string constants for the transactional outbox
 * (ADR-0009 D-3). Both producers and consumers reference the same constant so a typo cannot
 * silently misroute an event.
 *
 * <p>New event types are added here under their owning module's ADR. Do not scatter string literals
 * in producer / consumer code.
 */
public final class DomainEventType {

    // ---------------------------------------------------------------------------
    // Event types (MODULE.EVENT form)
    // ---------------------------------------------------------------------------

    /** Sales invoice finalised — stock deduction trigger (ADR-0008 D-9, ADR-0009 D-3). */
    public static final String SALE_FINALISED         = "SALE.FINALISED";

    /** Sales invoice voided — compensating reversal trigger (ADR-0008 D-9, ADR-0009 D-3). */
    public static final String SALE_VOIDED            = "SALE.VOIDED";
    /**
     * A POS sale had some of its items returned and refunded in cash from the till (ADR-0072). Stock
     * puts the goods back, GL reverses the returned revenue/VAT against Cash, the cash book mirrors it.
     */
    public static final String POS_SALE_RETURNED      = "POS.SALE.RETURNED";

    /** Restaurant items voided after they were made (ADR-0085 B-2). Stock takes the food out. */
    public static final String RESTAURANT_FOOD_WASTED = "RESTAURANT.FOOD.WASTED";
    public static final String AGG_RESTAURANT_ORDER   = "RESTAURANT_ORDER";

    /** Goods receipt received — stock receipt trigger (ADR-0009 D-3; built by ADR-0011). */
    public static final String STOCK_RECEIVED         = "STOCK.RECEIVED";

    /** Goods receipt voided — compensating receipt reversal (ADR-0009 D-3; built by ADR-0011). */
    public static final String STOCK_RECEIPT_VOIDED   = "STOCK.RECEIPT.VOIDED";

    /** Delivery confirmed — stock-issue + COGS trigger for SO-sourced sales (ADR-0021 D-6). */
    public static final String DELIVERY_CONFIRMED     = "DELIVERY.CONFIRMED";

    /** Delivery returned — COGS reversal + stock-in trigger for returns (ADR-0021 D-11, Stage 2). */
    public static final String DELIVERY_RETURNED      = "DELIVERY.RETURNED";

    // --- approvals (ADR-0022) ---

    /** Approval request submitted — policy matched, PENDING chain created (ADR-0022 D-10). */
    public static final String APPROVAL_SUBMITTED     = "APPROVAL.SUBMITTED";

    /** Approval request reached a terminal state (APPROVED/REJECTED/RECALLED/CANCELLED) (ADR-0022 D-10). */
    public static final String APPROVAL_RESOLVED      = "APPROVAL.RESOLVED";

    // ---------------------------------------------------------------------------
    // Aggregate types (the producing aggregate kind — used for diagnostics/replay)
    // ---------------------------------------------------------------------------

    /** ADR-0075 D-5: a subscription reminder to a tenant's administrators. */
    public static final String SUBSCRIPTION_NOTICE    = "SUBSCRIPTION.NOTICE";
    /** ADR-0075 D-5: the platform operator's daily list of tenants due, by email. */
    public static final String SUBSCRIPTION_OPERATOR_SUMMARY = "SUBSCRIPTION.OPERATOR_SUMMARY";
    /** ADR-0089: email a tenant one invoice, or confirm one payment. */
    public static final String SUBSCRIPTION_BILLING_EMAIL = "SUBSCRIPTION.BILLING_EMAIL";

    /** ADR-0090: a paid (or cancelled) SMS invoice changes the tenant's prepaid balance. */
    public static final String SUBSCRIPTION_SMS_CREDIT = "SUBSCRIPTION.SMS_CREDIT";

    public static final String AGG_SALES_INVOICE  = "SALES_INVOICE";
    public static final String AGG_SUBSCRIPTION   = "SUBSCRIPTION";
    public static final String AGG_GOODS_RECEIPT  = "GOODS_RECEIPT";
    public static final String AGG_DELIVERY       = "DELIVERY";
    public static final String AGG_SALES_RETURN   = "SALES_RETURN";
    public static final String AGG_POS_SALE_RETURN = "POS_SALE_RETURN";

    // --- approvals (ADR-0022) ---
    public static final String AGG_APPROVAL_REQUEST = "APPROVAL_REQUEST";

    // --- documents (ADR-0023) ---
    /** A document PDF was rendered and the record committed (ADR-0023 D-7). */
    public static final String DOCUMENT_GENERATED     = "DOCUMENT.GENERATED";
    public static final String AGG_GENERATED_DOCUMENT = "GENERATED_DOCUMENT";

    // --- inventory-depth (ADR-0028) ---

    /** Stock transfer dispatched — TRANSFER_OUT at source + in-transit holding (ADR-0028 D-12). */
    public static final String STOCK_TRANSFER_DISPATCHED = "STOCK.TRANSFER.DISPATCHED";

    /** Stock transfer received — TRANSFER_IN from in-transit to dest (ADR-0028 D-12). */
    public static final String STOCK_TRANSFER_RECEIVED   = "STOCK.TRANSFER.RECEIVED";

    /** Stock count posted — informational (GL posts synchronously, not via this event) (ADR-0028 D-12). */
    public static final String STOCK_COUNT_POSTED        = "STOCK.COUNT.POSTED";

    public static final String AGG_STOCK_TRANSFER        = "STOCK_TRANSFER";
    public static final String AGG_STOCK_COUNT           = "STOCK_COUNT";
    // --- fixed-assets (ADR-0030) ---
    /** A depreciation run completed and the GL journal was posted (ADR-0030 D-8). */
    public static final String DEPRECIATION_RUN_EXECUTED = "DEPRECIATION.RUN.EXECUTED";
    public static final String AGG_DEPRECIATION_RUN      = "DEPRECIATION_RUN";

    // --- procurement-depth (ADR-0027) ---

    /** Landed cost confirmed — capitalise allocated amounts into inventory value (ADR-0027 D-5). */
    public static final String LANDED_COST_ALLOCATED = "LANDED_COST.ALLOCATED";

    /** Purchase return confirmed — stock-out at original receipt cost + AP debit note (ADR-0027 D-7). */
    public static final String PURCHASE_RETURNED      = "PURCHASE.RETURNED";

    /**
     * A matched supplier bill differs from the receipt value of its goods (ACC-17 / LBO-13): the AP
     * journal already moved the on-hand share into GL Inventory; the stock module re-averages the
     * product cost by the same amount so the sub-ledger keeps tying to GL 1300. No GL in the handler.
     */
    public static final String BILL_COST_VARIANCE    = "AP.BILL.COST_VARIANCE";
    public static final String AGG_SUPPLIER_BILL     = "SUPPLIER_BILL";

    public static final String AGG_LANDED_COST    = "LANDED_COST";
    public static final String AGG_PURCHASE_RETURN = "PURCHASE_RETURN";

    // --- sales-depth (ADR-0029) ---

    /** Drop-ship SO line fulfilled by supplier — triggers COGS at supplier cost (ADR-0029 D-11). */
    public static final String DROPSHIP_FULFILLED       = "DROPSHIP.FULFILLED";

    /** Standing order generation run produced a child SO (ADR-0029 D-14). */
    public static final String STANDING_ORDER_GENERATED = "STANDING_ORDER.GENERATED";

    public static final String AGG_SALES_ORDER    = "SALES_ORDER";
    public static final String AGG_STANDING_ORDER = "STANDING_ORDER";

    // --- hr-payroll (ADR-0032) ---

    /** Payroll run finalised/posted — GL posting + Cash disbursement trigger (ADR-0032 D-11). */
    public static final String PAYROLL_FINALISED  = "PAYROLL.FINALISED";

    /** Payroll run reversed — GL reversal trigger (ADR-0032 D-11). */
    public static final String PAYROLL_REVERSED   = "PAYROLL.REVERSED";

    public static final String AGG_PAYROLL_RUN    = "PAYROLL_RUN";

    // --- notifications (ADR-0024) ---
    /** AR receipt recorded and allocated — payment notification trigger (ADR-0024 D-8). */
    public static final String PAYMENT_RECEIVED       = "PAYMENT.RECEIVED";
    public static final String AGG_AR_RECEIPT         = "AR_RECEIPT";

    // --- cash & bank cheque-bounce reversal (ADR-0041 D3) ---
    /**
     * An inbound/outbound cheque was returned unpaid (BOUNCED transition). The owning AR receipt
     * (inbound) or AP payment (outbound) must post an APPEND-ONLY reversing JournalEntry of its
     * cash leg and restore the relieved open item (ADR-0041 D3 — closes the deferred D-9 follow-up).
     */
    public static final String CHEQUE_BOUNCED         = "CHEQUE.BOUNCED";
    public static final String AGG_CHEQUE             = "CHEQUE";

    // --- projects (ADR-0033) ---

    /** Materials issued to a project — triggers cost recording on the project dimension (ADR-0033 D-5). */
    public static final String PROJECT_MATERIAL_ISSUED = "PROJECT.MATERIAL.ISSUED";
    public static final String AGG_PROJECT_ISSUE       = "PROJECT_ISSUE";

    // --- budgeting (ADR-0034) ---
    /**
     * Reserved for future deferred enforcement/commitment round (ADR-0034 D-9).
     * Declared here to claim the namespace; NOT published in v1.
     */
    public static final String BUDGET_VERSION_APPROVED = "BUDGET.VERSION.APPROVED";
    public static final String AGG_BUDGET_VERSION       = "BUDGET_VERSION";

    // --- manufacturing (ADR-0035 D-11) ---

    /** Work order released — BOM pinned, components planned; informational (ADR-0035 D-11). */
    public static final String WORK_ORDER_RELEASED  = "WORK_ORDER.RELEASED";

    /** Work order completed — finished goods received; informational (ADR-0035 D-11). */
    public static final String WORK_ORDER_COMPLETED = "WORK_ORDER.COMPLETED";

    public static final String AGG_WORK_ORDER = "WORK_ORDER";

    // --- FX / Multi-currency (ADR-0036 D-6/D-10) ---

    /**
     * FX revaluation run posted — GL journal committed; reversal scheduled (ADR-0036 D-6).
     * Audit/downstream consumers subscribe to this for notifications or reporting.
     */
    public static final String FX_REVALUATION_EXECUTED = "FX.REVALUATION.EXECUTED";
    public static final String AGG_FX_REVALUATION_RUN   = "FX_REVALUATION_RUN";

    // --- van-stock reconciliation (D-8, ADR-0051) ---

    /**
     * A van reconciliation worksheet was marked RECONCILED. Informational only — RECORD-ONLY
     * (ADR-0051 D-8.2): no stock movement or GL journal is posted for this event; it exists for
     * downstream reporting/notification consumers.
     */
    public static final String VAN_RECONCILED           = "VAN.RECONCILED";
    public static final String AGG_VAN_RECONCILIATION    = "VAN_RECONCILIATION";

    // --- POS till cash (gap review wave 3, ARC-08) ---

    /**
     * A POS till payout / expense or a session over/short has been posted to the GL. The cash
     * book consumes it and writes the matching cash_transactions row (it never posts to the GL).
     */
    public static final String POS_CASH_MOVED           = "POS.CASH.MOVED";
    public static final String AGG_POS_SESSION          = "POS_SESSION";

    // --- GL posting exception re-post (gap review G-14 / INT-G04) ---

    /**
     * A failed GL sale / sale-void / item-return posting was re-posted successfully from the Posting
     * Exceptions screen. The cash book consumes it and back-fills the cash rows the original
     * {@code SALE.FINALISED} / {@code SALE.VOIDED} / {@code POS.SALE.RETURNED} handler could not
     * write because the journal did not exist yet. Idempotent on the consumer side.
     */
    public static final String GL_SALE_REPOSTED         = "GL.SALE.REPOSTED";
    public static final String AGG_GL_POSTING_EXCEPTION = "GL_POSTING_EXCEPTION";

    private DomainEventType() {
    }
}
