package com.erp.platform.audit;

/**
 * Catalogue of {@code action} string constants for {@code audit_log.action} (DATA-MODEL §1.11,
 * ADR-0004 D-6). Use these constants at every emit call site to prevent typos and ease
 * grep-ability. Not all actions are wired to emit calls yet — they are defined here so the full
 * catalogue is visible and searchable from day one.
 */
public final class AuditActions {

    private AuditActions() {
    }

    // -- User lifecycle -------------------------------------------------------
    public static final String USER_CREATE       = "USER.CREATE";
    public static final String USER_DISABLE      = "USER.DISABLE";
    public static final String USER_ENABLE       = "USER.ENABLE";
    public static final String USER_UNLOCK       = "USER.UNLOCK";
    public static final String USER_PASSWORD_SET = "USER.PASSWORD_SET";
    public static final String USER_UPDATE       = "USER.UPDATE";

    // -- Role management ------------------------------------------------------
    public static final String ROLE_GRANT           = "ROLE.GRANT";
    public static final String ROLE_REVOKE          = "ROLE.REVOKE";
    public static final String ROLE_CREATE          = "ROLE.CREATE";
    public static final String ROLE_PERMISSIONS_SET = "ROLE.PERMISSIONS_SET";
    /**
     * A privileged role assignment — the granted role carries a reserved "power-to-delegate"
     * permission (ADR-0059). Emitted alongside {@link #ROLE_GRANT} so privileged conferrals are a
     * distinct, high-signal audit line (only root/org-admin-tier callers can produce one).
     */
    public static final String ROLE_GRANT_PRIVILEGED = "ROLE.GRANT.PRIVILEGED";

    // -- Branch assignment ----------------------------------------------------
    public static final String BRANCH_ASSIGN      = "BRANCH.ASSIGN";
    public static final String BRANCH_UNASSIGN    = "BRANCH.UNASSIGN";
    public static final String BRANCH_SET_DEFAULT = "BRANCH.SET_DEFAULT";

    // -- Company membership (V77) ---------------------------------------------
    public static final String USER_COMPANY_ASSIGN = "USER.COMPANY.ASSIGN";
    public static final String USER_COMPANY_REMOVE = "USER.COMPANY.REMOVE";

    // -- Authentication / lockout ---------------------------------------------
    public static final String LOGIN_SUCCESS = "LOGIN.SUCCESS";
    public static final String LOGIN_FAIL    = "LOGIN.FAIL";
    public static final String ACCOUNT_LOCKED = "ACCOUNT.LOCKED";
    /**
     * The user ended every one of their sessions ("sign out all devices", e.g. a lost phone):
     * all their refresh tokens were revoked. Detail carries how many were still active.
     */
    public static final String AUTH_SIGN_OUT_ALL = "AUTH.SIGN_OUT_ALL";

    // -- Manager step-up / supervisor override --------------------------------
    /**
     * A second, more privileged user authorised an action for the signed-in operator (supervisor
     * override at a till). Actor is the OPERATOR who asked; the target row is the authoriser, and
     * detail carries the permission code that was authorised.
     */
    public static final String AUTH_STEP_UP_SUCCESS = "AUTH.STEP_UP.SUCCESS";
    /**
     * A step-up attempt was refused (bad credentials, unavailable account, or the named user does
     * not hold the requested permission). Detail carries the attempted username and the reason.
     */
    public static final String AUTH_STEP_UP_FAIL    = "AUTH.STEP_UP.FAIL";

    // -- Root bypass (ADR-0004 D-9) -------------------------------------------
    public static final String ROOT_BYPASS = "ROOT.BYPASS";

    /**
     * A caller changed session scope with the {@code X-Branch-Uid} header (ADR-0062 P3-2).
     *
     * <p>Recorded because {@code ROOT.BYPASS} structurally cannot cover it. That row is written by
     * {@code ScopeGuard.assertCanActIn} only when the target company differs from the principal's -
     * but after a header switch the principal's company IS the target, so the comparison is false
     * and no row is ever written. The most powerful scope change in the product was the one leaving
     * no trace.
     */
    public static final String BRANCH_SWITCH = "BRANCH.SWITCH";

    /** A tenant was provisioned by the platform operator (ADR-0062 P5-2). */
    public static final String ORG_CREATE = "ORG.CREATE";
    /** The platform organisation was created and the operator moved into it (2026-11-07). */
    public static final String ORG_PLATFORM_CREATE = "ORG.PLATFORM.CREATE";

    /** A tenant was suspended - it can no longer log in (P5-3). */
    public static final String ORG_SUSPEND = "ORG.SUSPEND";

    /** A suspended tenant was restored (P5-3). */
    public static final String ORG_RESUME = "ORG.RESUME";

    /** The platform operator set or cleared a tenant's web UI brand colour (V118). */
    public static final String ORG_BRAND_COLOR = "ORG.BRAND_COLOR";

    /**
     * A tenant's data was exported in full (R-7). Written only after the archive was completely
     * produced; a purge is refused unless one exists AFTER the latest suspension.
     */
    public static final String ORG_EXPORT = "ORG.EXPORT";

    /**
     * A tenant's data was deleted on departure (R-8). Written in the same transaction as the
     * deletes. It records who, when, the organisation's uid and name, and per-table row counts, and
     * references nothing that the purge removed (the target id is a plain number, not a foreign
     * key; the actor is the platform operator).
     */
    public static final String ORG_PURGE = "ORG.PURGE";

    /** A tenant's subscription was assigned or its terms changed (ADR-0069). Before/after in detail. */
    public static final String ORG_SUBSCRIPTION_CHANGE = "ORG.SUBSCRIPTION.CHANGE";

    /** The platform operator recorded a subscription payment (ADR-0069 D-8). */
    public static final String ORG_SUBSCRIPTION_PAYMENT = "ORG.SUBSCRIPTION.PAYMENT";
    /** ADR-0075: the operator changed the subscription price list. */
    public static final String ORG_SUBSCRIPTION_PRICE_CHANGE = "ORG.SUBSCRIPTION.PRICE_CHANGE";
    /** ADR-0075: a subscription invoice was issued (by the operator or the nightly run). */
    public static final String ORG_SUBSCRIPTION_INVOICE_ISSUE = "ORG.SUBSCRIPTION.INVOICE_ISSUE";
    /** ADR-0075: an open subscription invoice was voided. */
    public static final String ORG_SUBSCRIPTION_INVOICE_VOID = "ORG.SUBSCRIPTION.INVOICE_VOID";
    /** ADR-0089: the operator changed the bank or mobile money details tenants pay into. */
    public static final String ORG_SUBSCRIPTION_PAYMENT_METHOD_CHANGE =
            "ORG.SUBSCRIPTION.PAYMENT_METHOD_CHANGE";
    /** ADR-0089: a payment on a one-off invoice was cancelled and no longer counts. */
    public static final String ORG_SUBSCRIPTION_SMS_BUNDLE_CHANGE =
            "ORG.SUBSCRIPTION.SMS_BUNDLE_CHANGE";
    public static final String ORG_SUBSCRIPTION_PAYMENT_CANCEL = "ORG.SUBSCRIPTION.PAYMENT_CANCEL";
    /** ADR-0089: a tenant's billing email was changed, by the operator or the tenant. */
    public static final String ORG_SUBSCRIPTION_BILLING_EMAIL_CHANGE =
            "ORG.SUBSCRIPTION.BILLING_EMAIL_CHANGE";
    /** ADR-0075: a tenant admin asked for an upgrade. */
    public static final String ORG_SUBSCRIPTION_UPGRADE_REQUEST = "ORG.SUBSCRIPTION.UPGRADE_REQUEST";
    /** ADR-0075: the operator closed an upgrade request. */
    public static final String ORG_SUBSCRIPTION_UPGRADE_HANDLE = "ORG.SUBSCRIPTION.UPGRADE_HANDLE";

    // -- Customer lifecycle (ADR-0006 D-12) -----------------------------------
    public static final String CUSTOMER_CREATE        = "CUSTOMER.CREATE";
    public static final String CUSTOMER_UPDATE        = "CUSTOMER.UPDATE";
    public static final String CUSTOMER_CREDIT_UPDATE = "CUSTOMER.CREDIT.UPDATE";
    public static final String CUSTOMER_ARCHIVE       = "CUSTOMER.ARCHIVE";
    public static final String CUSTOMER_RESTORE       = "CUSTOMER.RESTORE";
    public static final String CUSTOMER_BRANCH_ADD    = "CUSTOMER.BRANCH.ADD";
    public static final String CUSTOMER_BRANCH_REMOVE = "CUSTOMER.BRANCH.REMOVE";

    // -- Supplier lifecycle ---------------------------------------------------
    public static final String SUPPLIER_CREATE        = "SUPPLIER.CREATE";
    public static final String SUPPLIER_UPDATE        = "SUPPLIER.UPDATE";
    public static final String SUPPLIER_ARCHIVE       = "SUPPLIER.ARCHIVE";
    public static final String SUPPLIER_RESTORE       = "SUPPLIER.RESTORE";
    public static final String SUPPLIER_BRANCH_ADD    = "SUPPLIER.BRANCH.ADD";
    public static final String SUPPLIER_BRANCH_REMOVE = "SUPPLIER.BRANCH.REMOVE";

    // -- Agent lifecycle ------------------------------------------------------
    public static final String AGENT_CREATE        = "AGENT.CREATE";
    public static final String AGENT_UPDATE        = "AGENT.UPDATE";
    public static final String AGENT_ARCHIVE       = "AGENT.ARCHIVE";
    public static final String AGENT_RESTORE       = "AGENT.RESTORE";
    public static final String AGENT_BRANCH_ADD    = "AGENT.BRANCH.ADD";
    public static final String AGENT_BRANCH_REMOVE = "AGENT.BRANCH.REMOVE";

    // -- OtherParty lifecycle -------------------------------------------------
    public static final String OTHERPARTY_CREATE        = "OTHERPARTY.CREATE";
    public static final String OTHERPARTY_UPDATE        = "OTHERPARTY.UPDATE";
    public static final String OTHERPARTY_ARCHIVE       = "OTHERPARTY.ARCHIVE";
    public static final String OTHERPARTY_RESTORE       = "OTHERPARTY.RESTORE";
    public static final String OTHERPARTY_BRANCH_ADD    = "OTHERPARTY.BRANCH.ADD";
    public static final String OTHERPARTY_BRANCH_REMOVE = "OTHERPARTY.BRANCH.REMOVE";

    // -- Product lifecycle (ADR-0007 D-13) ------------------------------------
    public static final String PRODUCT_CREATE           = "PRODUCT.CREATE";
    public static final String PRODUCT_UPDATE           = "PRODUCT.UPDATE";
    public static final String PRODUCT_ARCHIVE          = "PRODUCT.ARCHIVE";
    public static final String PRODUCT_RESTORE          = "PRODUCT.RESTORE";
    public static final String PRODUCT_ATTRIBUTE_CREATE = "PRODUCT.ATTRIBUTE.CREATE";
    public static final String PRODUCT_ATTRIBUTE_UPDATE = "PRODUCT.ATTRIBUTE.UPDATE";
    public static final String VARIANT_GROUP_CREATE     = "VARIANT_GROUP.CREATE";
    public static final String VARIANT_GROUP_UPDATE     = "VARIANT_GROUP.UPDATE";
    public static final String VARIANT_GROUP_LINK       = "VARIANT_GROUP.LINK";
    public static final String VARIANT_GROUP_UNLINK     = "VARIANT_GROUP.UNLINK";
    public static final String PRODUCT_BRANCH_ADD       = "PRODUCT.BRANCH.ADD";
    public static final String PRODUCT_BRANCH_REMOVE    = "PRODUCT.BRANCH.REMOVE";
    public static final String PRODUCT_BARCODE_ADD      = "PRODUCT.BARCODE.ADD";
    public static final String PRODUCT_BARCODE_REMOVE   = "PRODUCT.BARCODE.REMOVE";
    public static final String PRODUCT_BARCODE_SETPRIMARY = "PRODUCT.BARCODE.SETPRIMARY";
    public static final String PRODUCT_PRICE_SET        = "PRODUCT.PRICE.SET";
    public static final String PRODUCT_PRICE_REMOVE     = "PRODUCT.PRICE.REMOVE";
    /** Rule-based mass price change over a whole price list (bulk data operations). */
    public static final String PRICE_MASS_CHANGE        = "PRICE.MASS_CHANGE";
    public static final String PRODUCT_COMPONENT_ADD    = "PRODUCT.COMPONENT.ADD";
    public static final String PRODUCT_COMPONENT_UPDATE = "PRODUCT.COMPONENT.UPDATE";
    public static final String PRODUCT_COMPONENT_REMOVE = "PRODUCT.COMPONENT.REMOVE";

    // -- PriceList lifecycle --------------------------------------------------
    public static final String PRICELIST_CREATE         = "PRICELIST.CREATE";
    public static final String PRICELIST_UPDATE         = "PRICELIST.UPDATE";
    public static final String PRICELIST_ARCHIVE        = "PRICELIST.ARCHIVE";
    public static final String PRICELIST_RESTORE        = "PRICELIST.RESTORE";
    /** Which list the company's reports and pricing screens resolve to — worth an audit trail. */
    public static final String PRICELIST_SET_DEFAULT    = "PRICELIST.SET_DEFAULT";

    // -- UnitOfMeasure lifecycle (brief §AuditActions) ------------------------
    public static final String UOM_CREATE               = "UOM.CREATE";
    public static final String UOM_UPDATE               = "UOM.UPDATE";
    public static final String UOM_ARCHIVE              = "UOM.ARCHIVE";
    public static final String UOM_RESTORE              = "UOM.RESTORE";

    // -- Sales Invoice lifecycle (ADR-0008 D-13; target_type = plural table names) ------------
    public static final String SALES_INVOICE_CREATE          = "SALES.INVOICE.CREATE";
    public static final String SALES_INVOICE_UPDATE          = "SALES.INVOICE.UPDATE";
    public static final String SALES_INVOICE_LINE_ADD        = "SALES.INVOICE.LINE.ADD";
    public static final String SALES_INVOICE_LINE_UPDATE     = "SALES.INVOICE.LINE.UPDATE";
    public static final String SALES_INVOICE_LINE_REMOVE     = "SALES.INVOICE.LINE.REMOVE";
    public static final String SALES_INVOICE_LINE_OVERRIDE   = "SALES.INVOICE.LINE.OVERRIDE";
    public static final String SALES_INVOICE_FINALISE        = "SALES.INVOICE.FINALISE";
    public static final String SALES_INVOICE_PAYMENT_ADD     = "SALES.INVOICE.PAYMENT.ADD";
    public static final String SALES_INVOICE_PAYMENT_REMOVE  = "SALES.INVOICE.PAYMENT.REMOVE";
    public static final String SALES_INVOICE_VOID            = "SALES.INVOICE.VOID";
    /** SAL-13 / LSF-17: an abandoned DRAFT (no number, no postings) removed. */
    public static final String SALES_INVOICE_DRAFT_CANCEL    = "SALES.INVOICE.DRAFT.CANCEL";
    public static final String TAXRATE_CREATE                = "TAXRATE.CREATE";
    public static final String TAXRATE_UPDATE                = "TAXRATE.UPDATE";

    // -- Stock module (ADR-0010 D-12; target_type = plural table names) -------
    public static final String STOCK_ADJUST      = "STOCK.ADJUST";
    public static final String STOCK_BATCH_ASSIGN = "STOCK.BATCH.ASSIGN";
    public static final String STOCK_OPENING     = "STOCK.OPENING";
    public static final String STOCK_REORDER_SET = "STOCK.REORDER.SET";
    public static final String KITCHEN_BATCH_CREATE   = "KITCHEN.BATCH.CREATE";
    public static final String KITCHEN_BATCH_REVERSE  = "KITCHEN.BATCH.REVERSE";
    public static final String STOCK_WRITEOFF_CREATE  = "STOCK.WRITEOFF.CREATE";
    public static final String STOCK_WRITEOFF_UPDATE  = "STOCK.WRITEOFF.UPDATE";
    public static final String STOCK_WRITEOFF_SUBMIT  = "STOCK.WRITEOFF.SUBMIT";
    public static final String STOCK_WRITEOFF_CANCEL  = "STOCK.WRITEOFF.CANCEL";
    public static final String STOCK_WRITEOFF_APPROVE = "STOCK.WRITEOFF.APPROVE";
    public static final String STOCK_WRITEOFF_REJECT  = "STOCK.WRITEOFF.REJECT";
    public static final String STOCK_WRITEOFF_CLAIM   = "STOCK.WRITEOFF.CLAIM";

    // -- Purchases module (ADR-0011 D-13; target_type = plural table names) --
    public static final String PURCHASE_ORDER_CREATE      = "PURCHASE.ORDER.CREATE";
    public static final String PURCHASE_ORDER_UPDATE      = "PURCHASE.ORDER.UPDATE";
    public static final String PURCHASE_ORDER_LINE_ADD    = "PURCHASE.ORDER.LINE.ADD";
    public static final String PURCHASE_ORDER_LINE_UPDATE = "PURCHASE.ORDER.LINE.UPDATE";
    public static final String PURCHASE_ORDER_LINE_REMOVE = "PURCHASE.ORDER.LINE.REMOVE";
    public static final String PURCHASE_ORDER_PLACE       = "PURCHASE.ORDER.PLACE";
    public static final String PURCHASE_ORDER_CLOSE       = "PURCHASE.ORDER.CLOSE";
    public static final String PURCHASE_ORDER_VOID        = "PURCHASE.ORDER.VOID";
    public static final String PURCHASE_GR_CREATE         = "PURCHASE.GOODS_RECEIPT.CREATE";
    public static final String PURCHASE_GR_RECEIVE        = "PURCHASE.GOODS_RECEIPT.RECEIVE";
    public static final String PURCHASE_GR_VOID           = "PURCHASE.GOODS_RECEIPT.VOID";

    // -- GL module (ADR-0013 D-14; target_type = plural table names) ---------
    public static final String GL_ACCOUNT_CREATE     = "GL.ACCOUNT.CREATE";
    public static final String GL_ACCOUNT_UPDATE     = "GL.ACCOUNT.UPDATE";
    public static final String GL_ACCOUNT_DEACTIVATE = "GL.ACCOUNT.DEACTIVATE";
    public static final String GL_JOURNAL_POST       = "GL.JOURNAL.POST";
    public static final String GL_PERIOD_OPEN        = "GL.PERIOD.OPEN";
    public static final String GL_PERIOD_CLOSE       = "GL.PERIOD.CLOSE";
    /**
     * A period reopen was refused for want of a valid second person (G-32): none was given, the
     * step-up check refused them, or they were the user who closed the period. Written
     * independently, since the refusal rolls the reopen back.
     */
    public static final String GL_PERIOD_REOPEN_REFUSED = "GL.PERIOD.REOPEN_REFUSED";
    public static final String GL_CONFIG_SET         = "GL.CONFIG.SET";
    /**
     * An automatic (system) GL posting failed and was swallowed so the business document could
     * stand (ACC-02). The row IS the posting exception: target_type {@code gl_posting_exceptions},
     * target_uid a fresh ULID naming the exception, detail carrying what is needed to re-post.
     */
    public static final String GL_POSTING_FAILED     = "GL.POSTING.FAILED";
    /**
     * Closes a {@link #GL_POSTING_FAILED} exception (same target_uid). Appended, never an edit of
     * the FAILED row — audit_logs stays append-only.
     */
    public static final String GL_POSTING_RESOLVED   = "GL.POSTING.RESOLVED";
    /**
     * A FAILED outbox event was put back in the queue by a person (INT-G01). target_type
     * {@code domain_events}, target_uid the event's uid; detail keeps the attempt count it had,
     * which the requeue resets so the event gets a fresh retry budget.
     */
    public static final String OUTBOX_EVENT_REPLAYED = "OUTBOX.EVENT.REPLAYED";

    // -- AR module (ADR-0014 D-13; target_type = plural table names) ---------
    public static final String AR_OPENITEM_CREATE  = "AR.OPENITEM.CREATE";
    public static final String AR_RECEIPT_RECORD   = "AR.RECEIPT.RECORD";
    public static final String AR_RECEIPT_ALLOCATE = "AR.RECEIPT.ALLOCATE";
    /** A posted receipt was reversed by hand (ARC-04); detail carries the reason. */
    public static final String AR_RECEIPT_REVERSE  = "AR.RECEIPT.REVERSE";
    /** Customer credit (on-account receipt money or an unused credit note) paid back (ARC-11). */
    public static final String AR_REFUND           = "AR.REFUND";
    public static final String AR_WRITEOFF         = "AR.WRITEOFF";
    public static final String AR_CREDITNOTE_RAISE = "AR.CREDITNOTE.RAISE";
    public static final String AR_OPENING_SET      = "AR.OPENING.SET";
    public static final String SALES_CREDIT_OVERRIDE = "SALES.CREDIT.OVERRIDE";

    // -- Below-cost selling policy (V93; target_type = sales_invoices) -------
    /** A line at/below cost was let through by a supervisor override (APPROVE mode). */
    public static final String SALES_BELOW_COST_OVERRIDE = "SALES.BELOW_COST.OVERRIDE";
    /** A line at/below cost was let through WITHOUT a rejection (WARN mode, or cost unknown). */
    public static final String SALES_BELOW_COST_WARNING  = "SALES.BELOW_COST.WARNING";

    // -- Manager-authorised discount policy (K7; target_type = sales_invoice_lines) --
    /** An over-ceiling line discount was approved by a named manager (APPROVE mode). */
    public static final String SALES_DISCOUNT_OVERRIDE = "SALES.DISCOUNT.OVERRIDE";
    /** ADR-0083: a named manager allowed an expired batch to be sold. */
    public static final String SALES_EXPIRED_OVERRIDE = "SALES.EXPIRED.OVERRIDE";
    /** An over-ceiling line discount was allowed without approval (WARN mode). */
    public static final String SALES_DISCOUNT_WARNING  = "SALES.DISCOUNT.WARNING";

    // -- Routes module (ADR-0012 D-12; target_type = plural table names) ----
    public static final String ROUTE_CREATE            = "ROUTE.CREATE";
    public static final String ROUTE_UPDATE            = "ROUTE.UPDATE";
    public static final String ROUTE_ARCHIVE           = "ROUTE.ARCHIVE";
    public static final String ROUTE_RESTORE           = "ROUTE.RESTORE";
    public static final String ROUTE_CUSTOMER_ADD      = "ROUTE.CUSTOMER.ADD";
    public static final String ROUTE_CUSTOMER_REMOVE   = "ROUTE.CUSTOMER.REMOVE";
    public static final String ROUTE_AGENT_ADD         = "ROUTE.AGENT.ADD";
    public static final String ROUTE_AGENT_REMOVE      = "ROUTE.AGENT.REMOVE";
    public static final String ROUTE_AGENT_SETPRIMARY  = "ROUTE.AGENT.SETPRIMARY";
    public static final String ROUTE_AGENT_CLEARPRIMARY = "ROUTE.AGENT.CLEARPRIMARY";
    public static final String ROUTE_BRANCH_ADD        = "ROUTE.BRANCH.ADD";
    public static final String ROUTE_BRANCH_REMOVE     = "ROUTE.BRANCH.REMOVE";

    // ---- AP (ADR-0015 D-13) ----
    public static final String AP_BILL_ENTER       = "AP.BILL.ENTER";
    public static final String AP_BILL_MATCH       = "AP.BILL.MATCH";
    public static final String AP_BILL_POST        = "AP.BILL.POST";
    /** AP-01: an unposted (DRAFT / HELD) bill removed so it can be entered again correctly. */
    public static final String AP_BILL_DELETE      = "AP.BILL.DELETE";
    public static final String AP_PAYMENT_MAKE     = "AP.PAYMENT.MAKE";
    /** A posted supplier payment was reversed by hand (AP-03); detail carries the reason. */
    public static final String AP_PAYMENT_REVERSE  = "AP.PAYMENT.REVERSE";
    public static final String AP_DEBITNOTE_RAISE  = "AP.DEBITNOTE.RAISE";
    public static final String AP_OPENING_SET      = "AP.OPENING.SET";

    // ---- Cash & Bank (ADR-0016 D-13) ----
    public static final String CASH_ACCOUNT_CREATE     = "CASH.ACCOUNT.CREATE";
    public static final String CASH_ACCOUNT_UPDATE     = "CASH.ACCOUNT.UPDATE";
    public static final String CASH_TRANSFER_RECORD    = "CASH.TRANSFER.RECORD";
    public static final String CASH_DEPOSIT_RECORD     = "CASH.DEPOSIT.RECORD";
    public static final String CASH_ENTRY_RECORD       = "CASH.ENTRY.RECORD";
    public static final String CASH_SETTLEMENT_RECORD  = "CASH.SETTLEMENT.RECORD";
    /** G-14: the one-off back-fill of cash-book rows for sales re-posted before the cash book followed. */
    public static final String CASH_BOOK_CATCH_UP      = "CASH.BOOK.CATCH_UP";
    public static final String CHEQUE_REGISTER         = "CHEQUE.REGISTER";
    public static final String CHEQUE_CLEAR            = "CHEQUE.CLEAR";
    public static final String CHEQUE_CANCEL           = "CHEQUE.CANCEL";
    public static final String CASH_RECONCILE_OPEN     = "CASH.RECONCILE.OPEN";
    public static final String CASH_RECONCILE_MARK     = "CASH.RECONCILE.MARK";
    public static final String CASH_RECONCILE_COMPLETE = "CASH.RECONCILE.COMPLETE";

    // ---- Cash Count (ADR-0050 D-7 PR-A) ----
    public static final String CASH_COUNT_OPEN         = "CASH.COUNT.OPEN";
    public static final String CASH_COUNT_COUNT        = "CASH.COUNT.COUNT";
    public static final String CASH_COUNT_RECONCILE    = "CASH.COUNT.RECONCILE";

    // ---- Petty Cash (ADR-0050 D-7 PR-B) ----
    public static final String PETTY_CASH_FUND_CREATE  = "PETTY_CASH.FUND.CREATE";
    public static final String PETTY_CASH_FUND_UPDATE  = "PETTY_CASH.FUND.UPDATE";
    public static final String PETTY_CASH_DISBURSE     = "PETTY_CASH.DISBURSE";
    public static final String PETTY_CASH_REPLENISH    = "PETTY_CASH.REPLENISH";
    public static final String PETTY_CASH_ADJUST       = "PETTY_CASH.ADJUST";

    // ---- VAT / Tax module (ADR-0017 D-13) ----
    public static final String VAT_RETURN_PREPARE  = "VAT.RETURN.PREPARE";
    public static final String VAT_RETURN_FILE     = "VAT.RETURN.FILE";
    public static final String VAT_ADJUST          = "VAT.ADJUST";
    public static final String WHT_TYPE_MANAGE     = "WHT.TYPE.MANAGE";
    public static final String WHT_CAPTURE         = "WHT.CAPTURE";
    /** ACC-07: a tax liability paid to TRA from a cash/bank account. */
    public static final String VAT_RETURN_PAY      = "VAT.RETURN.PAY";
    public static final String WHT_REMIT           = "WHT.REMIT";

    // ---- Reporting module (ADR-0018 D-11) ----
    public static final String REPORT_EXPORT = "REPORT.EXPORT";

    // ---- Year-End Close (ADR-0019 D-12) ----
    // Both close and reopen emit this action; reopen distinguishes via detail("action","reopen").
    public static final String GL_YEAR_CLOSE = "GL.YEAR.CLOSE";

    // ---- Go-live onboarding imports (G-52) ----
    /** An opening trial balance imported — the one path that books control accounts directly. */
    public static final String GL_OPENING_TB_IMPORT = "GL.OPENING_TB.IMPORT";
    /** Fixed assets taken on at go-live with their accumulated depreciation (no GL posting). */
    public static final String FA_TAKE_ON = "FA.TAKE_ON";

    // ---- Sales Orders / Order-to-Cash (ADR-0021) ----
    public static final String QUOTATION_CREATE   = "SALES.QUOTE.CREATE";
    public static final String QUOTATION_SEND     = "SALES.QUOTE.SEND";
    public static final String QUOTATION_ACCEPT   = "SALES.QUOTE.ACCEPT";
    public static final String QUOTATION_REJECT   = "SALES.QUOTE.REJECT";
    public static final String SO_CREATE          = "SALES.ORDER.CREATE";
    public static final String SO_LINE_ADD        = "SALES.ORDER.LINE.ADD";
    public static final String SO_LINE_REMOVE     = "SALES.ORDER.LINE.REMOVE";
    public static final String SO_CONFIRM         = "SALES.ORDER.CONFIRM";
    public static final String SO_CANCEL          = "SALES.ORDER.CANCEL";
    public static final String SO_SET_AGENT       = "SALES.ORDER.SET_AGENT";
    public static final String SO_SUBMIT_FOR_APPROVAL = "SALES.ORDER.SUBMIT_FOR_APPROVAL";
    public static final String DELIVERY_CREATE    = "SALES.DELIVERY.CREATE";
    public static final String DELIVERY_INVOICE   = "SALES.DELIVERY.INVOICE";
    public static final String RETURN_CREATE      = "SALES.RETURN.CREATE";

    // ---- Approvals engine (ADR-0022) ----
    public static final String APPROVAL_POLICY_CREATE     = "APPROVAL.POLICY.CREATE";
    public static final String APPROVAL_POLICY_UPDATE     = "APPROVAL.POLICY.UPDATE";
    public static final String APPROVAL_POLICY_DEACTIVATE = "APPROVAL.POLICY.DEACTIVATE";
    public static final String APPROVAL_REQUEST_SUBMIT    = "APPROVAL.REQUEST.SUBMIT";
    public static final String APPROVAL_STEP_DECIDE       = "APPROVAL.STEP.DECIDE";
    public static final String APPROVAL_REQUEST_RECALL    = "APPROVAL.REQUEST.RECALL";
    public static final String APPROVAL_REQUEST_CANCEL    = "APPROVAL.REQUEST.CANCEL";
    // Payments and journals that wait for a second person (ADR-0084 B-1)
    public static final String PENDING_OPERATION_SUBMIT   = "PENDING.OPERATION.SUBMIT";
    public static final String PENDING_OPERATION_POST     = "PENDING.OPERATION.POST";
    public static final String PENDING_OPERATION_CANCEL   = "PENDING.OPERATION.CANCEL";
    // ---- Multi-level BOM (ADR-0026) ----
    public static final String BOM_CREATE          = "BOM.CREATE";
    public static final String BOM_UPDATE          = "BOM.UPDATE";
    public static final String BOM_ACTIVATE        = "BOM.ACTIVATE";
    public static final String BOM_SUPERSEDE       = "BOM.SUPERSEDE";
    public static final String BOM_ARCHIVE         = "BOM.ARCHIVE";
    public static final String BOM_COMPONENT_ADD   = "BOM.COMPONENT.ADD";
    public static final String BOM_COMPONENT_UPDATE = "BOM.COMPONENT.UPDATE";
    public static final String BOM_COMPONENT_REMOVE = "BOM.COMPONENT.REMOVE";
    public static final String BOM_PROMOTE_RECIPE  = "BOM.PROMOTE_RECIPE";
    // ---- Cost-centre / Accounting-dimension framework (ADR-0025) ----
    public static final String COSTING_DIMENSION_CREATE          = "COSTING.DIMENSION.CREATE";
    public static final String COSTING_VALUE_CREATE              = "COSTING.VALUE.CREATE";
    public static final String COSTING_VALUE_UPDATE              = "COSTING.VALUE.UPDATE";
    public static final String COSTING_VALUE_DEACTIVATE          = "COSTING.VALUE.DEACTIVATE";
    public static final String COSTING_DIMENSION_MANDATORY_SET   = "COSTING.DIMENSION.MANDATORY.SET";

    // --- inventory-depth (ADR-0028) ---
    public static final String STOCK_LOCATION_CREATE      = "STOCK.LOCATION.CREATE";
    public static final String STOCK_LOCATION_UPDATE      = "STOCK.LOCATION.UPDATE";
    public static final String STOCK_LOCATION_DEACTIVATE  = "STOCK.LOCATION.DEACTIVATE";
    public static final String STOCK_LOCATION_SET_DEFAULT = "STOCK.LOCATION.SET_DEFAULT";
    public static final String STOCK_TRANSFER_CREATE      = "STOCK.TRANSFER.CREATE";
    public static final String STOCK_TRANSFER_DISPATCH    = "STOCK.TRANSFER.DISPATCH";
    public static final String STOCK_TRANSFER_RECEIVE     = "STOCK.TRANSFER.RECEIVE";
    public static final String STOCK_TRANSFER_COMPLETE    = "STOCK.TRANSFER.COMPLETE";
    public static final String STOCK_TRANSFER_CANCEL      = "STOCK.TRANSFER.CANCEL";
    public static final String STOCK_COUNT_CREATE         = "STOCK.COUNT.CREATE";
    public static final String STOCK_COUNT_FREEZE         = "STOCK.COUNT.FREEZE";
    public static final String STOCK_COUNT_ENTER          = "STOCK.COUNT.ENTER";
    public static final String STOCK_COUNT_POST           = "STOCK.COUNT.POST";
    public static final String STOCK_COUNT_CANCEL         = "STOCK.COUNT.CANCEL";
    public static final String STOCK_COUNT_ADD_LINE       = "STOCK.COUNT.ADD_LINE";
    public static final String STOCK_BATCH_RECEIVE        = "STOCK.BATCH.RECEIVE";
    public static final String STOCK_SERIAL_RECEIVE       = "STOCK.SERIAL.RECEIVE";
    public static final String STOCK_SERIAL_ISSUE         = "STOCK.SERIAL.ISSUE";
    public static final String STOCK_SERIAL_RETURN        = "STOCK.SERIAL.RETURN";
    // ---- Fixed Assets (ADR-0030) ----
    public static final String FA_CATEGORY_CREATE    = "FA.CATEGORY.CREATE";
    public static final String FA_CATEGORY_UPDATE    = "FA.CATEGORY.UPDATE";
    public static final String FA_CATEGORY_ARCHIVE   = "FA.CATEGORY.ARCHIVE";
    public static final String FA_ASSET_REGISTER     = "FA.ASSET.REGISTER";
    public static final String FA_ASSET_UPDATE       = "FA.ASSET.UPDATE";
    public static final String FA_ASSET_IN_SERVICE   = "FA.ASSET.IN_SERVICE";
    public static final String FA_ASSET_TRANSFER     = "FA.ASSET.TRANSFER";
    public static final String FA_ASSET_DISPOSE      = "FA.ASSET.DISPOSE";
    public static final String FA_ASSET_WRITE_OFF    = "FA.ASSET.WRITE_OFF";
    public static final String FA_ASSET_REVALUE      = "FA.ASSET.REVALUE";
    public static final String FA_DEPRECIATION_RUN   = "FA.DEPRECIATION.RUN";
    // --- procurement-depth (ADR-0027) ---
    public static final String REQUISITION_CREATE   = "PURCHASE.REQUISITION.CREATE";
    public static final String REQUISITION_SUBMIT   = "PURCHASE.REQUISITION.SUBMIT";
    public static final String REQUISITION_APPROVE  = "PURCHASE.REQUISITION.APPROVE";
    public static final String REQUISITION_REJECT   = "PURCHASE.REQUISITION.REJECT";
    public static final String REQUISITION_CONVERT  = "PURCHASE.REQUISITION.CONVERT";
    public static final String REQUISITION_CANCEL   = "PURCHASE.REQUISITION.CANCEL";
    public static final String RFQ_CREATE           = "PURCHASE.RFQ.CREATE";
    public static final String RFQ_SEND             = "PURCHASE.RFQ.SEND";
    public static final String RFQ_AWARD            = "PURCHASE.RFQ.AWARD";
    public static final String RFQ_CANCEL           = "PURCHASE.RFQ.CANCEL";
    public static final String SUPPLIER_QUOTE_CAPTURE = "PURCHASE.QUOTE.CAPTURE";
    public static final String PO_APPROVE           = "PURCHASE.ORDER.APPROVE";
    public static final String PO_REJECT            = "PURCHASE.ORDER.REJECT";
    public static final String LANDED_COST_CREATE   = "PURCHASE.LANDEDCOST.CREATE";
    public static final String LANDED_COST_CONFIRM  = "PURCHASE.LANDEDCOST.CONFIRM";
    public static final String PURCHASE_RETURN_CREATE  = "PURCHASE.RETURN.CREATE";
    public static final String PURCHASE_RETURN_CONFIRM = "PURCHASE.RETURN.CONFIRM";
    public static final String PURCHASE_SETTINGS_UPDATE = "PURCHASE.SETTINGS.UPDATE";
    // ---- HR & Payroll (ADR-0032) ----
    public static final String HR_DEPARTMENT_CREATE    = "HR.DEPARTMENT.CREATE";
    public static final String HR_DEPARTMENT_UPDATE    = "HR.DEPARTMENT.UPDATE";
    public static final String HR_EMPLOYEE_CREATE      = "HR.EMPLOYEE.CREATE";
    public static final String HR_EMPLOYEE_UPDATE      = "HR.EMPLOYEE.UPDATE";
    public static final String HR_EMPLOYEE_ARCHIVE     = "HR.EMPLOYEE.ARCHIVE";
    public static final String HR_EMPLOYEE_NOK_ADD        = "HR.EMPLOYEE.NOK.ADD";
    public static final String HR_EMPLOYEE_NOK_UPDATE     = "HR.EMPLOYEE.NOK.UPDATE";
    public static final String HR_EMPLOYEE_NOK_DEACTIVATE = "HR.EMPLOYEE.NOK.DEACTIVATE";
    public static final String HR_CONTRACT_CREATE      = "HR.CONTRACT.CREATE";
    public static final String HR_CONTRACT_TERMINATE   = "HR.CONTRACT.TERMINATE";
    public static final String HR_PAYCOMPONENT_CREATE  = "HR.PAYCOMPONENT.CREATE";
    public static final String HR_PAYCOMPONENT_UPDATE  = "HR.PAYCOMPONENT.UPDATE";
    public static final String HR_LEAVE_TYPE_CREATE    = "HR.LEAVE.TYPE.CREATE";
    public static final String HR_LEAVE_TYPE_UPDATE    = "HR.LEAVE.TYPE.UPDATE";
    public static final String HR_LEAVE_REQUEST_SUBMIT = "HR.LEAVE.REQUEST.SUBMIT";
    public static final String HR_LEAVE_REQUEST_DECIDE = "HR.LEAVE.REQUEST.DECIDE";
    public static final String HR_LOAN_CREATE          = "HR.LOAN.CREATE";
    public static final String HR_LOAN_APPROVE         = "HR.LOAN.APPROVE";
    public static final String HR_STATUTORY_PAYE_CREATE  = "HR.STATUTORY.PAYE.CREATE";
    public static final String HR_STATUTORY_RATE_CREATE  = "HR.STATUTORY.RATE.CREATE";
    public static final String HR_PAYROLL_RUN_CREATE   = "HR.PAYROLL.RUN.CREATE";
    public static final String HR_PAYROLL_RUN_CALCULATE = "HR.PAYROLL.RUN.CALCULATE";
    public static final String HR_PAYROLL_RUN_APPROVE  = "HR.PAYROLL.RUN.APPROVE";
    public static final String HR_PAYROLL_RUN_POST     = "HR.PAYROLL.RUN.POST";
    public static final String HR_PAYROLL_RUN_DISBURSE = "HR.PAYROLL.RUN.DISBURSE";
    public static final String HR_PAYROLL_RUN_REVERSE  = "HR.PAYROLL.RUN.REVERSE";
    /** G-39: HR confirmed a leaver's final-pay lines (notice pay, leave encashment, severance). */
    public static final String HR_FINAL_PAY_CONFIRM    = "HR.FINAL_PAY.CONFIRM";
    /** ACC-07: PAYE / NSSF / WCF / SDL / HESLB paid to the authority from a cash/bank account. */
    public static final String HR_STATUTORY_PAY        = "HR.PAYROLL.STATUTORY.PAY";

    // --- crm (ADR-0031) ---
    public static final String CRM_LEAD_CREATE       = "CRM.LEAD.CREATE";
    public static final String CRM_LEAD_UPDATE       = "CRM.LEAD.UPDATE";
    public static final String CRM_LEAD_CONTACT      = "CRM.LEAD.CONTACT";
    public static final String CRM_LEAD_QUALIFY      = "CRM.LEAD.QUALIFY";
    public static final String CRM_LEAD_DISQUALIFY   = "CRM.LEAD.DISQUALIFY";
    public static final String CRM_OPPORTUNITY_CREATE        = "CRM.OPPORTUNITY.CREATE";
    public static final String CRM_OPPORTUNITY_UPDATE        = "CRM.OPPORTUNITY.UPDATE";
    public static final String CRM_OPPORTUNITY_LINE_ADD      = "CRM.OPPORTUNITY.LINE.ADD";
    public static final String CRM_OPPORTUNITY_STAGE_ADVANCE = "CRM.OPPORTUNITY.STAGE.ADVANCE";
    public static final String CRM_OPPORTUNITY_WIN           = "CRM.OPPORTUNITY.WIN";
    public static final String CRM_OPPORTUNITY_LOSE          = "CRM.OPPORTUNITY.LOSE";
    public static final String CRM_OPPORTUNITY_CONVERT       = "CRM.OPPORTUNITY.CONVERT";
    public static final String CRM_ACTIVITY_CREATE   = "CRM.ACTIVITY.CREATE";
    public static final String CRM_ACTIVITY_COMPLETE = "CRM.ACTIVITY.COMPLETE";
    public static final String CRM_STAGE_CREATE      = "CRM.STAGE.CREATE";
    public static final String CRM_STAGE_UPDATE      = "CRM.STAGE.UPDATE";
    public static final String CRM_STAGE_DEACTIVATE  = "CRM.STAGE.DEACTIVATE";

    // ---- Sales Depth (ADR-0029) ----
    // POS till
    public static final String POS_TILL_CREATE           = "POS.TILL.CREATE";
    public static final String POS_TILL_UPDATE           = "POS.TILL.UPDATE";
    public static final String POS_TILL_DEACTIVATE       = "POS.TILL.DEACTIVATE";
    public static final String POS_TILL_REACTIVATE       = "POS.TILL.REACTIVATE";
    public static final String POS_TENDER_ACCOUNT_SET    = "POS.TENDER_ACCOUNT.SET";
    public static final String POS_TENDER_ACCOUNT_CLEAR  = "POS.TENDER_ACCOUNT.CLEAR";
    // POS session lifecycle
    public static final String POS_SESSION_OPEN          = "POS.SESSION.OPEN";
    public static final String POS_SESSION_PAYOUT        = "POS.SESSION.PAYOUT";
    public static final String POS_SESSION_TOP_UP        = "POS.SESSION.TOP_UP";
    public static final String POS_SESSION_CLOSE         = "POS.SESSION.CLOSE";
    public static final String POS_SESSION_RECONCILE     = "POS.SESSION.RECONCILE";
    /**
     * An X-read (non-resetting shift summary) was printed, or refused.
     *
     * <p>Recorded on EVERY print, not only on manager-approved ones. An X-read shows a shift's takings
     * and expected drawer cash, so "who looked at the till figures, when, and on whose authority" is
     * itself the control — a trail that only fires on overrides cannot tell an approved read from one
     * nobody ever needed approval for. Detail carries the report, the outcome, the viewer, and the
     * approving manager when a step-up was involved.
     */
    public static final String POS_SESSION_XREAD         = "POS.SESSION.XREAD";
    /** A Z-read (final end-of-shift report) was printed, or refused. See {@link #POS_SESSION_XREAD}. */
    public static final String POS_SESSION_ZREAD         = "POS.SESSION.ZREAD";
    // POS sale / refund
    public static final String POS_SALE_RING             = "POS.SALE.RING";
    public static final String POS_SALE_FINALISE         = "POS.SALE.FINALISE";
    public static final String POS_SALE_REVERSE          = "POS.SALE.REVERSE";
    /** Some items of a POS sale were returned and refunded in cash from the till (ADR-0072). */
    public static final String POS_SALE_RETURN           = "POS.SALE.RETURN";
    /** A sale (or part of one) settled as COMPLIMENTARY, with who approved it (V110). */
    public static final String POS_SALE_COMPLIMENTARY    = "POS.SALE.COMPLIMENTARY";
    /** A waiter's POS PIN set or changed (V111); never the PIN itself. */
    public static final String USER_POS_PIN_SET          = "USER.POS_PIN.SET";
    /** A waiter's POS PIN removed by a manager. */
    public static final String USER_POS_PIN_CLEAR        = "USER.POS_PIN.CLEAR";
    public static final String POS_REFUND                = "POS.REFUND";
    // Offline POS (ADR-0068, V114)
    /** A till's offline period was recorded at sync (who switched, why). */
    public static final String POS_OFFLINE_SWITCH        = "POS.OFFLINE.SWITCH";
    /** A shift the till opened offline was created on the server at sync. */
    public static final String POS_OFFLINE_SESSION_OPEN  = "POS.OFFLINE.SESSION_OPEN";
    /** An offline sale was posted at sync, with any review flags. */
    public static final String POS_OFFLINE_SALE_SYNC     = "POS.OFFLINE.SALE_SYNC";
    /** An offline sale could not be posted and was held for a manager. */
    public static final String POS_OFFLINE_SALE_HELD     = "POS.OFFLINE.SALE_HELD";
    /** A manager acknowledged an item on the offline review list. */
    public static final String POS_OFFLINE_REVIEW_ACK    = "POS.OFFLINE.REVIEW_ACK";
    /** ADR-0076: a manager booked a held offline sale into its already-closed shift. */
    public static final String POS_OFFLINE_SALE_POST_LATE = "POS.OFFLINE.SALE_POST_LATE";
    /** ADR-0076: that sale's cash was moved out of the shift's cash over/short. */
    public static final String POS_OFFLINE_CASH_RECLASS  = "POS.OFFLINE.CASH_RECLASS";
    /** ADR-0076: a late sale was voided, so its cash reclass was reversed (a new posting). */
    public static final String POS_OFFLINE_CASH_RECLASS_REVERSED = "POS.OFFLINE.CASH_RECLASS_REV";
    // Pricing rules
    public static final String PRICING_TIER_CREATE       = "PRICING.TIER.CREATE";
    public static final String PRICING_TIER_UPDATE       = "PRICING.TIER.UPDATE";
    public static final String PRICING_TIER_DEACTIVATE   = "PRICING.TIER.DEACTIVATE";
    public static final String CUSTOMER_PRICE_CREATE     = "PRICING.CUSTOMER_PRICE.CREATE";
    public static final String CUSTOMER_PRICE_UPDATE     = "PRICING.CUSTOMER_PRICE.UPDATE";
    public static final String CUSTOMER_PRICE_DEACTIVATE = "PRICING.CUSTOMER_PRICE.DEACTIVATE";
    public static final String PROMOTION_CREATE          = "PRICING.PROMOTION.CREATE";
    public static final String PROMOTION_UPDATE          = "PRICING.PROMOTION.UPDATE";
    public static final String PROMOTION_DEACTIVATE      = "PRICING.PROMOTION.DEACTIVATE";
    // Drop-ship
    public static final String DROPSHIP_FLAG             = "DROPSHIP.FLAG";
    public static final String DROPSHIP_PO_RAISED        = "DROPSHIP.PO.RAISED";
    public static final String DROPSHIP_FULFILLED        = "DROPSHIP.FULFILLED";
    // Blanket orders
    public static final String BLANKET_ORDER_CREATE      = "BLANKET.ORDER.CREATE";
    public static final String BLANKET_ORDER_DRAW        = "BLANKET.ORDER.DRAW";
    public static final String BLANKET_ORDER_CANCEL      = "BLANKET.ORDER.CANCEL";
    public static final String BLANKET_ORDER_CALLOFF     = "BLANKET.ORDER.CALLOFF";
    public static final String BLANKET_ORDER_CLOSE       = "BLANKET.ORDER.CLOSE";
    // Standing orders
    public static final String STANDING_ORDER_CREATE     = "STANDING.ORDER.CREATE";
    public static final String STANDING_ORDER_PAUSE      = "STANDING.ORDER.PAUSE";
    public static final String STANDING_ORDER_RESUME     = "STANDING.ORDER.RESUME";
    public static final String STANDING_ORDER_CANCEL     = "STANDING.ORDER.CANCEL";
    public static final String STANDING_ORDER_GENERATE   = "STANDING.ORDER.GENERATE";
    public static final String STANDING_ORDER_GENERATED  = "STANDING.ORDER.GENERATED";

    // ---- Notifications (ADR-0024) ----
    public static final String NOTIFICATION_TYPE_TOGGLE = "NOTIFICATION.TYPE.TOGGLE";
    public static final String NOTIFICATION_TYPE_SETTINGS = "NOTIFICATION.TYPE.SETTINGS";
    public static final String NOTIFICATION_ACCOUNT_CREATE = "NOTIFICATION.ACCOUNT.CREATE";
    public static final String NOTIFICATION_ACCOUNT_CHANGE = "NOTIFICATION.ACCOUNT.CHANGE";
    public static final String NOTIFICATION_ACCOUNT_STATUS = "NOTIFICATION.ACCOUNT.STATUS";
    public static final String NOTIFICATION_ACCOUNT_TEST = "NOTIFICATION.ACCOUNT.TEST";
    public static final String NOTIFICATION_CHANNEL_CHANGE = "NOTIFICATION.CHANNEL.CHANGE";
    /** The platform operator stopped or resumed sending, for everyone or one tenant (V149). */
    public static final String NOTIFICATION_PLATFORM_STOP = "NOTIFICATION.PLATFORM.STOP";
    public static final String NOTIFICATION_PLATFORM_RESUME = "NOTIFICATION.PLATFORM.RESUME";
    public static final String NOTIFICATION_PLATFORM_LIMIT = "NOTIFICATION.PLATFORM.LIMIT";
    /** ADR-0090: the operator corrected a tenant's prepaid SMS balance. */
    public static final String NOTIFICATION_CREDIT_ADJUST = "NOTIFICATION.CREDIT.ADJUST";

    // --- projects / job-costing (ADR-0033) ---
    public static final String PROJECT_CREATE          = "PROJECT.CREATE";
    public static final String PROJECT_UPDATE          = "PROJECT.UPDATE";
    public static final String PROJECT_STATUS_CHANGE   = "PROJECT.STATUS.CHANGE";
    public static final String PROJECT_ARCHIVE         = "PROJECT.ARCHIVE";
    public static final String PROJECT_TASK_CREATE     = "PROJECT.TASK.CREATE";
    public static final String PROJECT_TASK_UPDATE     = "PROJECT.TASK.UPDATE";
    public static final String PROJECT_TASK_DEACTIVATE = "PROJECT.TASK.DEACTIVATE";
    public static final String PROJECT_TIMESHEET_RECORD = "PROJECT.TIMESHEET.RECORD";
    public static final String PROJECT_MATERIAL_ISSUE  = "PROJECT.MATERIAL.ISSUE";

    // ---- Budgeting & Management Accounting (ADR-0034) ----
    public static final String BUDGET_CREATE            = "BUDGET.CREATE";
    public static final String BUDGET_VERSION_CREATE    = "BUDGET.VERSION.CREATE";
    public static final String BUDGET_VERSION_SUBMIT    = "BUDGET.VERSION.SUBMIT";
    public static final String BUDGET_VERSION_RECALL    = "BUDGET.VERSION.RECALL";
    public static final String BUDGET_VERSION_APPROVE   = "BUDGET.VERSION.APPROVE";
    public static final String BUDGET_VERSION_REJECT    = "BUDGET.VERSION.REJECT";

    // ---- Manufacturing / Production (ADR-0035) ----
    public static final String WORKORDER_CREATE           = "WORKORDER.CREATE";
    public static final String WORKORDER_UPDATE           = "WORKORDER.UPDATE";
    public static final String WORKORDER_RELEASE          = "WORKORDER.RELEASE";
    public static final String WORKORDER_CANCEL           = "WORKORDER.CANCEL";
    public static final String WORKORDER_ISSUE_COMPONENTS = "WORKORDER.ISSUE_COMPONENTS";
    public static final String WORKORDER_APPLY_COST       = "WORKORDER.APPLY_COST";
    public static final String WORKORDER_COMPLETE         = "WORKORDER.COMPLETE";
    public static final String WORKORDER_CLOSE            = "WORKORDER.CLOSE";

    // ---- FX / Multi-currency (ADR-0036 D-10) ----
    /** Emitted when a currency exchange rate is created or corrected. */
    public static final String FX_RATE_SET             = "FX.RATE.SET";
    /** Emitted when a period-end FX revaluation run is posted. */
    public static final String FX_REVALUATION_RUN      = "FX.REVALUATION.RUN";

    // ---- PaymentTerms master (D-2, ADR-0040) ----
    public static final String PAYMENTTERMS_CREATE  = "PAYMENTTERMS.CREATE";
    public static final String PAYMENTTERMS_UPDATE  = "PAYMENTTERMS.UPDATE";
    public static final String PAYMENTTERMS_ARCHIVE = "PAYMENTTERMS.ARCHIVE";
    public static final String PAYMENTTERMS_RESTORE = "PAYMENTTERMS.RESTORE";

    // ---- SupplierBankAccount (D-4, ADR-0040) ----
    public static final String SUPPLIER_BANK_ACCOUNT_CREATE     = "SUPPLIER.BANK_ACCOUNT.CREATE";
    public static final String SUPPLIER_BANK_ACCOUNT_UPDATE     = "SUPPLIER.BANK_ACCOUNT.UPDATE";
    public static final String SUPPLIER_BANK_ACCOUNT_ARCHIVE    = "SUPPLIER.BANK_ACCOUNT.ARCHIVE";
    public static final String SUPPLIER_BANK_ACCOUNT_RESTORE    = "SUPPLIER.BANK_ACCOUNT.RESTORE";
    public static final String SUPPLIER_BANK_ACCOUNT_SET_DEFAULT = "SUPPLIER.BANK_ACCOUNT.SET_DEFAULT";

    // ---- Currency enablement (ADR-0039 D-9 / OQ-CCY-08) ----
    /**
     * Emitted when the company base currency is changed. Gated by admin permission;
     * only allowed when no GL journal_entries exist for the company (OQ-CCY-08).
     */
    public static final String COMPANY_BASE_CURRENCY_CHANGE = "COMPANY.BASE_CURRENCY.CHANGE";

    /**
     * Emitted when an admin re-provisions all company-scoped defaults for an existing company
     * (idempotent heal). Scoped to {@code COMPANY.MANAGE} on the target company.
     */
    public static final String COMPANY_PROVISION_DEFAULTS = "COMPANY.PROVISION_DEFAULTS";

    // ---- Party contacts & addresses (ADR-0040 D-3) ----
    public static final String CUSTOMER_CONTACT_ADD      = "CUSTOMER.CONTACT.ADD";
    public static final String CUSTOMER_CONTACT_UPDATE   = "CUSTOMER.CONTACT.UPDATE";
    public static final String CUSTOMER_CONTACT_DEACTIVATE = "CUSTOMER.CONTACT.DEACTIVATE";
    public static final String CUSTOMER_ADDRESS_ADD      = "CUSTOMER.ADDRESS.ADD";
    public static final String CUSTOMER_ADDRESS_UPDATE   = "CUSTOMER.ADDRESS.UPDATE";
    public static final String CUSTOMER_ADDRESS_DEACTIVATE = "CUSTOMER.ADDRESS.DEACTIVATE";
    public static final String SUPPLIER_CONTACT_ADD      = "SUPPLIER.CONTACT.ADD";
    public static final String SUPPLIER_CONTACT_UPDATE   = "SUPPLIER.CONTACT.UPDATE";
    public static final String SUPPLIER_CONTACT_DEACTIVATE = "SUPPLIER.CONTACT.DEACTIVATE";
    public static final String SUPPLIER_ADDRESS_ADD      = "SUPPLIER.ADDRESS.ADD";
    public static final String SUPPLIER_ADDRESS_UPDATE   = "SUPPLIER.ADDRESS.UPDATE";
    public static final String SUPPLIER_ADDRESS_DEACTIVATE = "SUPPLIER.ADDRESS.DEACTIVATE";

    // ---- Barcode Symbology Rules (ADR-0044 D-1a / BR-9) ----
    public static final String SYMBOLOGY_RULE_CREATE  = "SYMBOLOGY.RULE.CREATE";
    public static final String SYMBOLOGY_RULE_UPDATE  = "SYMBOLOGY.RULE.UPDATE";
    public static final String SYMBOLOGY_RULE_ARCHIVE = "SYMBOLOGY.RULE.ARCHIVE";

    // ---- EFD / Fiscal receipts (ADR-0049 D-6; target_type = fiscal_receipts) ----
    /** Emitted before the provider is called, on every issue/retry attempt. */
    public static final String FISCAL_RECEIPT_ISSUE_ATTEMPT = "FISCAL.RECEIPT.ISSUE_ATTEMPT";
    /** Emitted when the provider returns ISSUED. */
    public static final String FISCAL_RECEIPT_ISSUED        = "FISCAL.RECEIPT.ISSUED";
    /** Emitted when the provider returns FAILED or NOT_CONFIGURED. */
    public static final String FISCAL_RECEIPT_FAILED        = "FISCAL.RECEIPT.FAILED";

    // ---- Van-stock reconciliation (D-8, ADR-0051; target_type = van_reconciliations) ----
    public static final String VAN_RECON_CREATE    = "VAN_RECON.CREATE";
    public static final String VAN_RECON_ENTER     = "VAN_RECON.ENTER";
    public static final String VAN_RECON_RECONCILE = "VAN_RECON.RECONCILE";
    public static final String VAN_RECON_CANCEL    = "VAN_RECON.CANCEL";

    // ---- Restaurant orders (ADR-0065) ----
    public static final String RESTAURANT_TABLE_CREATE   = "RESTAURANT.TABLE.CREATE";
    public static final String RESTAURANT_TABLE_UPDATE   = "RESTAURANT.TABLE.UPDATE";
    public static final String PREP_STATION_CREATE       = "RESTAURANT.STATION.CREATE";
    public static final String PREP_STATION_UPDATE       = "RESTAURANT.STATION.UPDATE";
    public static final String PREP_ROUTING_REPLACE      = "RESTAURANT.ROUTING.REPLACE";
    /** One category's station set from the product form (till add-product, web Product Master). */
    public static final String PREP_ROUTING_SET          = "RESTAURANT.ROUTING.SET";
    public static final String RESTAURANT_ORDER_OPEN     = "RESTAURANT.ORDER.OPEN";
    public static final String RESTAURANT_ORDER_UPDATE   = "RESTAURANT.ORDER.UPDATE";
    public static final String RESTAURANT_ORDER_SEND     = "RESTAURANT.ORDER.SEND";
    /** A sent item was voided, or a void was refused for want of authority. */
    public static final String RESTAURANT_ORDER_VOID     = "RESTAURANT.ORDER.VOID";
    public static final String RESTAURANT_ORDER_BILL     = "RESTAURANT.ORDER.BILL";
    public static final String RESTAURANT_ORDER_PAY      = "RESTAURANT.ORDER.PAY";
    public static final String RESTAURANT_ORDER_CANCEL   = "RESTAURANT.ORDER.CANCEL";
    public static final String RESTAURANT_ORDER_SPLIT    = "RESTAURANT.ORDER.SPLIT";
    public static final String RESTAURANT_ORDER_MERGE    = "RESTAURANT.ORDER.MERGE";
    /** An order moved to another waiter, or a move refused for want of authority (ADR-0067). */
    public static final String RESTAURANT_ORDER_TRANSFER = "RESTAURANT.ORDER.TRANSFER";
    public static final String RESTAURANT_ORDER_FIRE     = "RESTAURANT.ORDER.FIRE";
    /** An unsent item was taken off an order (no approval needed; RST-G19 trace). */
    public static final String RESTAURANT_ORDER_LINE_REMOVE = "RESTAURANT.ORDER.LINE_REMOVE";
    /** An unsent item's quantity was cut (no approval needed; RST-G19 trace). */
    public static final String RESTAURANT_ORDER_LINE_REDUCE = "RESTAURANT.ORDER.LINE_REDUCE";
    // ADR-0085 part A
    public static final String RESTAURANT_SETTINGS_UPDATE = "RESTAURANT.SETTINGS.UPDATE";
    public static final String RESTAURANT_SERVICE_CHARGE_REMOVE = "RESTAURANT.SERVICE_CHARGE.REMOVE";
    public static final String RESTAURANT_SERVICE_CHARGE_RESTORE =
            "RESTAURANT.SERVICE_CHARGE.RESTORE";

    /** A tip taken for a waiter, and one cancelled (ADR-0085 A-5). */
    public static final String RESTAURANT_TIP_ADD  = "RESTAURANT.TIP.ADD";
    public static final String RESTAURANT_TIP_VOID = "RESTAURANT.TIP.VOID";
    /** An item marked sold out (or "only N left") for today, and put back (ADR-0085 A-1). */
    public static final String RESTAURANT_SOLD_OUT_SET   = "RESTAURANT.SOLD_OUT.SET";
    public static final String RESTAURANT_SOLD_OUT_CLEAR = "RESTAURANT.SOLD_OUT.CLEAR";
    public static final String RESTAURANT_KITCHEN_READY  = "RESTAURANT.KITCHEN.READY";
    public static final String RESTAURANT_KITCHEN_RECALL = "RESTAURANT.KITCHEN.RECALL";
    /** Table bookings (ADR-0085 C-1). */
    public static final String RESTAURANT_RESERVATION_CREATE  = "RESTAURANT.RESERVATION.CREATE";
    public static final String RESTAURANT_RESERVATION_UPDATE  = "RESTAURANT.RESERVATION.UPDATE";
    public static final String RESTAURANT_RESERVATION_SEAT    = "RESTAURANT.RESERVATION.SEAT";
    public static final String RESTAURANT_RESERVATION_CANCEL  = "RESTAURANT.RESERVATION.CANCEL";
    public static final String RESTAURANT_RESERVATION_NO_SHOW = "RESTAURANT.RESERVATION.NO_SHOW";
    /** Deposits on bookings (ADR-0085 C-2). */
    // Customer points and gift vouchers (ADR-0086)
    public static final String REWARDS_SETTINGS_SAVE     = "REWARDS.SETTINGS.SAVE";
    public static final String CUSTOMER_POINTS_ADJUST    = "CUSTOMER.POINTS.ADJUST";
    public static final String VOUCHER_SELL              = "VOUCHER.SELL";
    public static final String VOUCHER_CODE_REISSUE      = "VOUCHER.CODE_REISSUE";
    public static final String VOUCHER_CANCEL            = "VOUCHER.CANCEL";
    public static final String VOUCHER_FORFEIT           = "VOUCHER.FORFEIT";

    public static final String RESTAURANT_DEPOSIT_TAKE   = "RESTAURANT.DEPOSIT.TAKE";
    public static final String RESTAURANT_DEPOSIT_REFUND = "RESTAURANT.DEPOSIT.REFUND";
    public static final String RESTAURANT_DEPOSIT_KEEP   = "RESTAURANT.DEPOSIT.KEEP";
    /** Riders and deliveries (ADR-0085 C-3, C-4). */
    public static final String RESTAURANT_RIDER_CREATE       = "RESTAURANT.RIDER.CREATE";
    public static final String RESTAURANT_RIDER_UPDATE       = "RESTAURANT.RIDER.UPDATE";
    public static final String RESTAURANT_RIDER_SETTLE       = "RESTAURANT.RIDER.SETTLE";
    public static final String RESTAURANT_DELIVERY_UPDATE    = "RESTAURANT.DELIVERY.UPDATE";
    public static final String RESTAURANT_DELIVERY_OUT       = "RESTAURANT.DELIVERY.OUT";
    public static final String RESTAURANT_DELIVERY_DELIVERED = "RESTAURANT.DELIVERY.DELIVERED";
    public static final String RESTAURANT_DELIVERY_RETURNED  = "RESTAURANT.DELIVERY.RETURNED";
    public static final String MODIFIER_GROUP_CREATE     = "RESTAURANT.MODIFIER.CREATE";
    public static final String MODIFIER_GROUP_UPDATE     = "RESTAURANT.MODIFIER.UPDATE";

    /** Pharmacy (ADR-0087). Details never carry patient data. */
    public static final String PHARMACY_MEDICINE_CLASSIFY     = "PHARMACY.MEDICINE.CLASSIFY";
    public static final String PHARMACY_PATIENT_CREATE        = "PHARMACY.PATIENT.CREATE";
    public static final String PHARMACY_PATIENT_UPDATE        = "PHARMACY.PATIENT.UPDATE";
    public static final String PHARMACY_PATIENT_HISTORY_VIEW  = "PHARMACY.PATIENT.HISTORY_VIEW";
    public static final String PHARMACY_PRESCRIPTION_RECORD   = "PHARMACY.PRESCRIPTION.RECORD";
    public static final String PHARMACY_PRESCRIPTION_UPDATE   = "PHARMACY.PRESCRIPTION.UPDATE";
    public static final String PHARMACY_PRESCRIPTION_CANCEL   = "PHARMACY.PRESCRIPTION.CANCEL";
    public static final String PHARMACY_DISPENSE              = "PHARMACY.DISPENSE";
    public static final String PHARMACY_CONTROLLED_CHECK      = "PHARMACY.CONTROLLED.CHECK";
}
