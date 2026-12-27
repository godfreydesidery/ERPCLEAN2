package com.erp.modules.gl.domain.enums;

/**
 * Which automatic poster a swallowed GL posting failure came from (ACC-02). The kind decides how a
 * "Re-post" re-invokes that same poster: each kind is owned by exactly one
 * {@code GlPostingRetryHandler} (GL owns the sales/draft/reversal kinds, Stock owns the inventory
 * kinds).
 */
public enum GlPostingFailureKind {
    /** GLPostingSafeInvoker#postSaleInNewTx — DR Cash/AR, CR Revenue, CR VAT. */
    SALE,
    /** GLPostingSafeInvoker#postSaleReturnInNewTx — POS item return: Dr Revenue, Dr VAT, Cr Cash. */
    SALE_RETURN,
    /** GLPostingSafeInvoker#postInNewTx — a fully built draft from any module. */
    JOURNAL_DRAFT,
    /** GLPostingSafeInvoker#postReversalInNewTx — reversal of a known journal entry. */
    REVERSAL,
    /** SaleVoidingHandler — the void arrived but the sale itself had never reached the GL. */
    SALE_VOID,
    /** InventoryGlPoster#postReceiptInNewTx — DR Inventory, CR GRNI. */
    STOCK_RECEIPT,
    /** InventoryGlPoster#postFoodWasteInNewTx (ADR-0085) — DR Food waste, CR Inventory. */
    FOOD_WASTE,
    /** InventoryGlPoster#postCogsInNewTx — DR COGS, CR Inventory. */
    SALE_COGS,
    /**
     * InventoryGlPoster#flagUncostedIssue (G-11) - stock left with no average cost, so no cost of
     * sales was booked. Its own kind (not SALE_COGS) so it is listed next to a failed COGS journal
     * of the same invoice instead of being swallowed by the recorder's one-per-kind-and-source
     * de-dup.
     */
    UNCOSTED_ISSUE,
    /**
     * InventoryGlPoster#flagUnvaluedIncrease (G-11 / INT-G20) - an opening balance or an
     * adjustment increase landed with no value because the product had no cost; quantity moved,
     * Inventory was not debited. Re-posting values it at the cost the product has by then.
     */
    UNVALUED_INCREASE,
    /**
     * GoodsReceiptStockHandler (G-12) - the lot (batch) or serial row of a goods receipt could not
     * be written. The receipt's stock and ledger stand; re-posting repeats just that write.
     */
    TRACKING_WRITE,
    /** InventoryGlPoster#postCogsForProjectInNewTx — project-tagged COGS. */
    PROJECT_COGS,
    /** InventoryGlPoster#postReceiptReversalInNewTx — DR GRNI, CR Inventory. */
    STOCK_RECEIPT_REVERSAL,
    /** InventoryGlPoster#postSaleReversalInNewTx — DR Inventory, CR COGS. */
    SALE_COGS_REVERSAL,
    /** InventoryGlPoster#postLandedCostInNewTx. */
    LANDED_COST,
    /** InventoryGlPoster#postPurchaseReturnInNewTx. */
    PURCHASE_RETURN
}
