package com.erp.modules.stock.service;

import com.erp.modules.gl.domain.dto.GlPostingFailure;
import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDraft.LineDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.GlPostingFailureKind;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.gl.service.GlPostingFailureRecorder;
import com.erp.modules.stock.domain.enums.AdjustmentReason;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.NoTransactionException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * Builds and posts GL drafts for all inventory valuation legs (ADR-0020 D-4).
 *
 * <p><strong>FIX B (adversarial review) — GL config resolution inside REQUIRES_NEW:</strong>
 * Each event-driven post method ({@code postReceiptInNewTx}, {@code postCogsInNewTx},
 * {@code postReceiptReversalInNewTx}, {@code postSaleReversalInNewTx}) is itself annotated
 * {@code @Transactional(REQUIRES_NEW)} and performs {@code configResolver.resolve()} INSIDE
 * that boundary, followed immediately by the {@link GLPostingService#post} call, all wrapped in
 * a try/catch that returns {@code null} on any anomaly.
 *
 * <p>Why this matters: {@link GLConfigResolver} is {@code @Transactional(MANDATORY)} — if
 * resolution were called in the handler's outer TX and threw (missing/INACTIVE account), Spring's
 * TX interceptor would mark that outer TX rollback-only <em>before</em> the catch block ran,
 * silently rolling back the physical stock movement (quantity deduction / receipt). Moving the
 * resolve + build + post into one {@code REQUIRES_NEW} method means a GL-config failure rolls
 * back only that inner TX, leaving the handler's stock TX intact (the exact guarantee
 * {@link com.erp.modules.gl.service.GLPostingSafeInvoker} provides for the Sales module).
 *
 * <p>Human-act legs (opening valuation, adjustment) post via
 * {@link GLPostingService#post} directly — a missing config MUST fail the operator's command
 * (BR-INV-12). Those paths are NOT annotated REQUIRES_NEW.
 *
 * <p>All amounts are base currency, HALF_UP (BR-INV-11). Accounts resolved via
 * {@link GLConfigResolver#resolve} (throws on missing/inactive — BR-GL-10 / BR-INV-12).
 *
 * <p><strong>FOLLOW-001:</strong> all journal DESCRIPTION / line memo texts use human-readable
 * document numbers (GRN, invoice, delivery numbers) passed in by the caller. The {@code sourceRef}
 * arg still carries the uid (machine linkage, not displayed as text). Raw 26-char ULIDs are never
 * embedded in user-visible memo text.
 */
@Component
public class InventoryGlPoster {

    private static final Logger log = LoggerFactory.getLogger(InventoryGlPoster.class);

    private final GLPostingService  directPosting;
    private final GLConfigResolver  configResolver;
    /** ACC-02: makes each swallowed failure durable and re-postable. Null only in unit fixtures. */
    private final GlPostingFailureRecorder failures;

    @Autowired
    public InventoryGlPoster(GLPostingService directPosting,
                              GLConfigResolver configResolver,
                              GlPostingFailureRecorder failures) {
        this.directPosting  = directPosting;
        this.configResolver = configResolver;
        this.failures       = failures;
    }

    /** Unit-fixture form: no failure recording. */
    public InventoryGlPoster(GLPostingService directPosting,
                              GLConfigResolver configResolver) {
        this(directPosting, configResolver, null);
    }

    /**
     * INT-G02: roll this poster's own REQUIRES_NEW transaction back QUIETLY after swallowing a
     * failure. A {@code MANDATORY} collaborator that threw ({@code GLConfigResolver.resolve} on an
     * unmapped role, {@code GLPostingService.post} on a closed period) has already marked the
     * transaction rollback-only; committing it would then throw {@code UnexpectedRollbackException}
     * out of the proxy — into a stock handler with no catch, rolling back the stock movement and
     * the whole dispatch while the posting exception (recorded in its own transaction) survived. A
     * LOCAL rollback-only mark makes the commit a plain rollback, so the method really does return
     * null to its caller.
     */
    private static void rollBackQuietly() {
        try {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        } catch (NoTransactionException ex) {
            // called without the transactional proxy (unit fixtures) — nothing to roll back
        }
    }

    /**
     * Idempotency by source for the REQUIRES_NEW posters: the uid of the live journal already
     * posted for (company, source type, source ref), or null. These posters commit in their own
     * transaction, so when the outbox dispatch around them rolls back and the event is retried the
     * journal already exists - it is reported as the result and nothing is posted or recorded as an
     * exception. Not applied to the receipt/sale REVERSAL posters (they post under the same source
     * key as the original journal) nor the direct, non-swallowing posters.
     */
    private String existingJournalUid(Long companyId, JournalSourceType type, String ref) {
        String uid = directPosting.findLiveEntry(companyId, type, ref)
                .map(JournalEntryDto::uid).orElse(null);
        if (uid != null) {
            log.info("InventoryGlPoster: {} {} already has live journal {} - not posting again",
                    type, ref, uid);
        }
        return uid;
    }

    /** ACC-02: hand a swallowed failure to the recorder (which never throws). */
    private void recordFailure(GlPostingFailure failure, Exception ex) {
        if (failures != null) {
            failures.record(failure, ex);
        }
    }

    // -------------------------------------------------------------------------
    // (a) Goods receipt: DR INVENTORY / CR GRNI (event-driven, REQUIRES_NEW)
    //     FIX B: resolve + build + post all inside this REQUIRES_NEW boundary.
    // -------------------------------------------------------------------------

    /**
     * Post DR INVENTORY (1300) / CR GRNI (2150) for a goods receipt.
     * One journal per receipt, with one DR/CR leg pair per line (ADR-0020 D-4a).
     * REQUIRES_NEW — returns null on GL anomaly, never propagates to the handler TX.
     *
     * @param legs        per-line (lineUid, productCode, value) tuples
     * @param receiptUid  sourceRef (machine linkage — kept as uid per ADR)
     * @param receiptNumber human-readable document number for memo text (FOLLOW-001)
     * @param postingDate posting date
     * @param currency    base currency code
     * @param companyId   tenant
     * @param branchId    branch
     * @return posted JournalEntry uid, or null on anomaly
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String postReceiptInNewTx(Long companyId, Long branchId, LocalDate postingDate,
                                      String receiptUid, String receiptNumber, String currency,
                                      List<ReceiptLeg> legs) {
        String docLabel = receiptNumber != null ? receiptNumber : receiptUid;
        try {
            String existingUid = existingJournalUid(companyId, JournalSourceType.STOCK_RECEIPT, receiptUid);
            if (existingUid != null) {
                return existingUid;
            }
            ChartOfAccount inventoryAcct = configResolver.resolve(companyId, GlConfigKey.INVENTORY);
            ChartOfAccount grniAcct      = configResolver.resolve(companyId, GlConfigKey.GRNI);

            List<LineDraft> lines = new ArrayList<>();
            for (ReceiptLeg leg : legs) {
                // FOLLOW-001: human-readable memo only (product code + GRN number) — never a uid.
                // Mirrors the COGS leg format ("COGS <productCode> — <docLabel>").
                lines.add(new LineDraft(inventoryAcct.getId(),
                        leg.value(), BigDecimal.ZERO,
                        currency, "GR " + leg.productCode() + " — " + docLabel));
                lines.add(new LineDraft(grniAcct.getId(),
                        BigDecimal.ZERO, leg.value(),
                        currency, "GRNI " + leg.productCode() + " — " + docLabel));
            }

            JournalEntryDraft draft = new JournalEntryDraft(
                    companyId, branchId, postingDate,
                    "Goods receipt " + docLabel,
                    JournalSourceType.STOCK_RECEIPT, receiptUid,
                    null, null, lines);

            JournalEntryDto result = directPosting.post(draft);
            return result != null ? result.uid() : null;

        } catch (Exception ex) {
            rollBackQuietly();
            log.warn("InventoryGlPoster: receipt GL post failed for company={} receipt={} — {}",
                    companyId, docLabel, ex.getMessage());
            recordFailure(GlPostingFailure.of(GlPostingFailureKind.STOCK_RECEIPT, companyId,
                            branchId, JournalSourceType.STOCK_RECEIPT, receiptUid, receiptNumber,
                            postingDate)
                    .amount(legs.stream().map(ReceiptLeg::value)
                            .reduce(BigDecimal.ZERO, BigDecimal::add))
                    .arg("currency", currency)
                    .arg("legs", legs), ex);
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // (b) Sale COGS: DR COGS / CR INVENTORY (event-driven, REQUIRES_NEW)
    //     FIX B: resolve + build + post all inside this REQUIRES_NEW boundary.
    // -------------------------------------------------------------------------

    /**
     * Post DR COGS (5100) / CR INVENTORY (1300) for a sale.
     * One journal per SALE.FINALISED, one DR/CR leg pair per issued component (ADR-0020 D-4b).
     * REQUIRES_NEW — returns null on GL anomaly; never propagates.
     *
     * @param legs          per-component (productId, productCode, value) tuples
     * @param invoiceUid    sourceRef (machine linkage)
     * @param invoiceNumber human-readable invoice number for memo text (FOLLOW-001)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String postCogsInNewTx(Long companyId, Long branchId, LocalDate postingDate,
                                   String invoiceUid, String invoiceNumber, String currency,
                                   List<CogsLeg> legs) {
        if (legs.isEmpty()) return null;
        String docLabel = invoiceNumber != null ? invoiceNumber : invoiceUid;
        try {
            String existingUid = existingJournalUid(companyId, JournalSourceType.COGS, invoiceUid);
            if (existingUid != null) {
                return existingUid;
            }
            ChartOfAccount cogsAcct      = configResolver.resolve(companyId, GlConfigKey.COGS);
            ChartOfAccount inventoryAcct = configResolver.resolve(companyId, GlConfigKey.INVENTORY);

            List<LineDraft> lines = new ArrayList<>();
            for (CogsLeg leg : legs) {
                lines.add(new LineDraft(cogsAcct.getId(),
                        leg.value(), BigDecimal.ZERO,
                        currency, "COGS " + leg.productCode() + " — " + docLabel));
                lines.add(new LineDraft(inventoryAcct.getId(),
                        BigDecimal.ZERO, leg.value(),
                        currency, "Inventory out " + leg.productCode() + " — " + docLabel));
            }

            JournalEntryDraft draft = new JournalEntryDraft(
                    companyId, branchId, postingDate,
                    "COGS — sale " + docLabel,
                    JournalSourceType.COGS, invoiceUid,
                    null, null, lines);

            JournalEntryDto result = directPosting.post(draft);
            return result != null ? result.uid() : null;

        } catch (Exception ex) {
            rollBackQuietly();
            log.warn("InventoryGlPoster: COGS GL post failed for company={} invoice={} — {}",
                    companyId, docLabel, ex.getMessage());
            recordFailure(GlPostingFailure.of(GlPostingFailureKind.SALE_COGS, companyId,
                            branchId, JournalSourceType.COGS, invoiceUid, invoiceNumber,
                            postingDate)
                    .amount(legs.stream().map(CogsLeg::value)
                            .reduce(BigDecimal.ZERO, BigDecimal::add))
                    .arg("currency", currency)
                    .arg("legs", legs), ex);
            return null;
        }
    }

    /**
     * Source ref of the catch-up COGS journal for one product of a sale/delivery whose stock left
     * with no cost: {@code <documentUid>:UNC:<productId>} (26 + 5 + up to 19 chars, within the
     * VARCHAR(60) column). Distinct from the document's original COGS journal (source ref = the
     * bare uid) so the by-source idempotency guard on that journal does not swallow the catch-up,
     * and deterministic so a second catch-up for the same product of the same document is a no-op.
     */
    public static String uncostedCatchUpRef(String documentUid, Long productId) {
        return documentUid + ":UNC:" + productId;
    }

    /**
     * G-11 catch-up: DR COGS / CR Inventory for one product whose issue had no cost at the time,
     * now valued at its current average. Returns the existing live catch-up journal when one is
     * already posted for (document, product) - nothing is posted twice. REQUIRES_NEW; returns null
     * on a GL anomaly (never propagates), like {@link #postCogsInNewTx}.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String postUncostedCatchUpInNewTx(Long companyId, Long branchId, LocalDate postingDate,
                                              String documentUid, String documentNumber,
                                              String currency, CogsLeg leg, BigDecimal qty) {
        String docLabel = documentNumber != null ? documentNumber : documentUid;
        String ref = uncostedCatchUpRef(documentUid, leg.productId());
        try {
            String existingUid = existingJournalUid(companyId, JournalSourceType.COGS, ref);
            if (existingUid != null) {
                return existingUid;
            }
            ChartOfAccount cogsAcct      = configResolver.resolve(companyId, GlConfigKey.COGS);
            ChartOfAccount inventoryAcct = configResolver.resolve(companyId, GlConfigKey.INVENTORY);
            List<LineDraft> lines = List.of(
                    new LineDraft(cogsAcct.getId(), leg.value(), BigDecimal.ZERO, currency,
                            "COGS " + leg.productCode() + " (cost set later) — " + docLabel),
                    new LineDraft(inventoryAcct.getId(), BigDecimal.ZERO, leg.value(), currency,
                            "Inventory out " + leg.productCode() + " (cost set later) — "
                                    + docLabel));
            // Description ends in the document number so the journal list shows the document ref.
            JournalEntryDto result = directPosting.post(new JournalEntryDraft(
                    companyId, branchId, postingDate, "COGS — sale " + docLabel,
                    JournalSourceType.COGS, ref, null, null, lines));
            return result != null ? result.uid() : null;
        } catch (Exception ex) {
            rollBackQuietly();
            log.warn("InventoryGlPoster: catch-up COGS post failed for company={} document={} "
                    + "product={} — {}", companyId, docLabel, leg.productCode(), ex.getMessage());
            recordFailure(GlPostingFailure.of(GlPostingFailureKind.UNCOSTED_ISSUE, companyId, branchId,
                            JournalSourceType.COGS, documentUid, documentNumber, postingDate)
                    .amount(leg.value())
                    .arg("currency", currency)
                    .arg("legs", List.of())
                    .arg("uncosted", List.of(new UncostedLeg(leg.productId(), leg.productCode(),
                            qty))), ex);
            return null;
        }
    }

    /**
     * Value of the live catch-up COGS journal for (document, product), or zero when none was
     * posted. Used by the void path to restore the stock value the catch-up lowered.
     */
    public BigDecimal liveCatchUpValue(Long companyId, String documentUid, Long productId) {
        return directPosting.findLiveEntry(companyId, JournalSourceType.COGS,
                        uncostedCatchUpRef(documentUid, productId))
                .map(JournalEntryDto::totalDebit).orElse(BigDecimal.ZERO);
    }

    /**
     * G-11: lists a sale/delivery whose stock left with no average cost, so no cost of sales was
     * posted for those quantities. The business document stands; the case appears on the GL
     * Posting Exceptions list as a {@code SALE_COGS} exception naming the document and the
     * products. Re-posting it (once a cost exists) books the missing COGS — see
     * {@code InventoryGlRetryHandler}. Never throws (the recorder swallows its own failures).
     *
     * @param sourceRef  invoice / delivery uid
     * @param docNumber  human-readable document number (nullable)
     */
    public void flagUncostedIssue(Long companyId, Long branchId, LocalDate postingDate,
                                  String sourceRef, String docNumber, String currency,
                                  List<UncostedLeg> uncosted) {
        if (uncosted == null || uncosted.isEmpty()) {
            return;
        }
        String names = uncosted.stream().map(UncostedLeg::productCode)
                .distinct().collect(java.util.stream.Collectors.joining(", "));
        String docLabel = docNumber != null ? docNumber : sourceRef;
        log.warn("InventoryGlPoster: no average cost for {} on {} — COGS not posted, flagged "
                + "as a posting exception", names, docLabel);
        recordFailure(GlPostingFailure.of(GlPostingFailureKind.UNCOSTED_ISSUE, companyId, branchId,
                        JournalSourceType.COGS, sourceRef, docNumber, postingDate)
                .arg("currency", currency)
                .arg("legs", List.of())
                .arg("uncosted", uncosted),
                new IllegalStateException("No cost of sales was posted for " + names
                        + " on " + docLabel + " because the product had no cost when it was "
                        + "sold. Set the product's cost or receive stock with a cost, then "
                        + "re-post to book the missing cost of sales."));
    }

    /**
     * G-11 / INT-G20: lists a stock increase that carries no value - an opening balance entered
     * without the opening-valuation permission or for a product with no cost, or an adjustment
     * increase while the product has no average cost. The quantity stands (the user is not
     * blocked); the case appears on GL Posting Exceptions as an {@code UNVALUED_INCREASE}
     * exception, and re-posting it once the product has a cost books DR Inventory at that cost.
     * Never throws.
     *
     * @param opening    true for an opening balance (source = the on-hand row), false for an
     *                   adjustment (source = the movement)
     * @param qty        the quantity that arrived, in base units
     */
    public void flagUnvaluedIncrease(Long companyId, Long branchId, LocalDate postingDate,
                                     boolean opening, String stockOnHandUid, String movementUid,
                                     Long productId, String productCode, BigDecimal qty,
                                     String currency) {
        if (qty == null || qty.signum() <= 0) {
            return;
        }
        String what = opening ? "opening balance" : "stock increase";
        String code = productCode != null ? productCode : "the product";
        log.warn("InventoryGlPoster: {} of {} has no cost - quantity {} left unvalued, flagged as "
                + "a posting exception", what, code, qty);
        recordFailure(GlPostingFailure.of(GlPostingFailureKind.UNVALUED_INCREASE, companyId,
                        branchId,
                        opening ? JournalSourceType.OPENING_INVENTORY
                                : JournalSourceType.STOCK_ADJUSTMENT,
                        opening ? stockOnHandUid : movementUid, productCode, postingDate)
                .arg("currency", currency)
                .arg("opening", opening)
                .arg("stockOnHandUid", stockOnHandUid)
                .arg("movementUid", movementUid)
                .arg("productId", productId)
                .arg("productCode", productCode)
                .arg("qty", qty),
                new IllegalStateException("The " + what + " of " + qty.stripTrailingZeros()
                        .toPlainString() + " for " + code + " was recorded without a value "
                        + "because the product has no cost, so stock value and the ledger are "
                        + "understated. Set the product's cost or receive stock with a cost, "
                        + "then re-post to value it."));
    }

    /**
     * G-12: lists a lot / serial write of a goods receipt that failed. The receipt's stock and
     * journal stand. {@code args} carries what {@code InventoryGlRetryHandler} needs to repeat
     * the one write ("type" = BATCH or SERIAL). Never throws.
     */
    public void flagTrackingWriteFailure(Long companyId, Long branchId, LocalDate postingDate,
                                         String receiptUid, String receiptNumber,
                                         Map<String, Object> args, Throwable cause) {
        GlPostingFailure failure = GlPostingFailure.of(GlPostingFailureKind.TRACKING_WRITE,
                companyId, branchId, null, receiptUid, receiptNumber, postingDate);
        for (Map.Entry<String, Object> e : args.entrySet()) {
            failure = failure.arg(e.getKey(), e.getValue());
        }
        String what = "SERIAL".equals(args.get("type")) ? "serial number " + args.get("serialNumber")
                : "lot " + args.get("lotNumber");
        // Generic on purpose: the underlying error text stays in the server log.
        log.warn("InventoryGlPoster: {} of receipt {} not recorded - {}", what, receiptUid,
                cause != null ? cause.getMessage() : "unknown");
        if (args.get("op") != null) {
            // ADR-0078: a unit named on a sale, void or return.
            recordFailure(failure, new IllegalStateException("The document "
                    + (receiptNumber != null ? receiptNumber + " " : "") + "was posted but its "
                    + what + " could not be updated in stock. Re-post to try again."));
            return;
        }
        recordFailure(failure, new IllegalStateException("The goods receipt "
                + (receiptNumber != null ? receiptNumber + " " : "") + "was posted but its "
                + what + " could not be recorded. Re-post to try again."));
    }

    // -------------------------------------------------------------------------
    // (c) Project material issue COGS: DR COGS (project-tagged) / CR INVENTORY
    //     (ADR-0033 D-5, REQUIRES_NEW)
    // -------------------------------------------------------------------------

    /**
     * Post DR COGS (5100, tagged with project) / CR INVENTORY (1300) for a project material issue.
     * Reuses the existing COGS / INVENTORY gl_config keys (ADR-0033 D-8 — no new GL config keys).
     * REQUIRES_NEW — returns null on GL anomaly; never propagates to caller TX.
     *
     * @param legs          per-line (productId, productCode, value, projectCostType) tuples
     * @param issueRef      issue document uid (sourceRef — machine linkage)
     * @param issueNumber   human-readable issue number for memo text (FOLLOW-001; nullable)
     * @param projectId     FK to projects(id) — stamped on the COGS leg
     * @param projectTaskId FK to project_tasks(id) — stamped on the COGS leg (nullable)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String postCogsForProjectInNewTx(Long companyId, Long branchId, LocalDate postingDate,
                                             String issueRef, String issueNumber, String currency,
                                             Long projectId, Long projectTaskId,
                                             List<ProjectCogsLeg> legs) {
        if (legs.isEmpty()) return null;
        String docLabel = issueNumber != null ? issueNumber : issueRef;
        try {
            String existingUid = existingJournalUid(companyId, JournalSourceType.COGS, issueRef);
            if (existingUid != null) {
                return existingUid;
            }
            ChartOfAccount cogsAcct      = configResolver.resolve(companyId, GlConfigKey.COGS);
            ChartOfAccount inventoryAcct = configResolver.resolve(companyId, GlConfigKey.INVENTORY);

            List<LineDraft> lines = new ArrayList<>();
            for (ProjectCogsLeg leg : legs) {
                // COGS leg: project-tagged (ADR-0033 D-1 — project_id / project_task_id scalars)
                lines.add(new LineDraft(cogsAcct.getId(),
                        leg.value(), BigDecimal.ZERO,
                        currency, "Project COGS " + leg.productCode() + " — " + docLabel,
                        null, null, null, null,
                        projectId, projectTaskId, leg.projectCostType()));
                // Inventory CR leg: untagged (balance-sheet leg, ADR-0025 D-6 pattern)
                lines.add(new LineDraft(inventoryAcct.getId(),
                        BigDecimal.ZERO, leg.value(),
                        currency, "Inventory out " + leg.productCode() + " — " + docLabel));
            }

            JournalEntryDraft draft = new JournalEntryDraft(
                    companyId, branchId, postingDate,
                    "Project material issue — " + docLabel,
                    JournalSourceType.COGS, issueRef,
                    null, null, lines);

            JournalEntryDto result = directPosting.post(draft);
            return result != null ? result.uid() : null;

        } catch (Exception ex) {
            rollBackQuietly();
            log.warn("InventoryGlPoster: project COGS GL post failed for company={} issue={} — {}",
                    companyId, docLabel, ex.getMessage());
            recordFailure(GlPostingFailure.of(GlPostingFailureKind.PROJECT_COGS, companyId,
                            branchId, JournalSourceType.COGS, issueRef, issueNumber, postingDate)
                    .amount(legs.stream().map(ProjectCogsLeg::value)
                            .reduce(BigDecimal.ZERO, BigDecimal::add))
                    .arg("currency", currency)
                    .arg("projectId", projectId)
                    .arg("projectTaskId", projectTaskId)
                    .arg("legs", legs), ex);
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // (d) Receipt reversal: DR GRNI / CR INVENTORY (event-driven, REQUIRES_NEW)
    //     FIX B: resolve + build + post all inside this REQUIRES_NEW boundary.
    // -------------------------------------------------------------------------

    /**
     * Post DR GRNI (2150) / CR INVENTORY (1300) for a receipt reversal at original cost.
     * (ADR-0020 D-5). REQUIRES_NEW — returns null on anomaly; never propagates.
     *
     * @param receiptUid    sourceRef (machine linkage)
     * @param receiptNumber human-readable GRN number for memo text (FOLLOW-001)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String postReceiptReversalInNewTx(Long companyId, Long branchId, LocalDate postingDate,
                                              String receiptUid, String receiptNumber,
                                              String currency,
                                              BigDecimal totalOriginalValue) {
        String docLabel = receiptNumber != null ? receiptNumber : receiptUid;
        try {
            ChartOfAccount grniAcct      = configResolver.resolve(companyId, GlConfigKey.GRNI);
            ChartOfAccount inventoryAcct = configResolver.resolve(companyId, GlConfigKey.INVENTORY);

            List<LineDraft> lines = List.of(
                    new LineDraft(grniAcct.getId(),
                            totalOriginalValue, BigDecimal.ZERO,
                            currency, "GR reversal GRNI — " + docLabel),
                    new LineDraft(inventoryAcct.getId(),
                            BigDecimal.ZERO, totalOriginalValue,
                            currency, "GR reversal Inventory — " + docLabel)
            );

            JournalEntryDraft draft = new JournalEntryDraft(
                    companyId, branchId, postingDate,
                    "GR reversal " + docLabel,
                    JournalSourceType.STOCK_RECEIPT, receiptUid,
                    null, null, lines);

            JournalEntryDto result = directPosting.post(draft);
            return result != null ? result.uid() : null;

        } catch (Exception ex) {
            rollBackQuietly();
            log.warn("InventoryGlPoster: receipt reversal GL post failed for company={} receipt={} — {}",
                    companyId, docLabel, ex.getMessage());
            recordFailure(GlPostingFailure.of(GlPostingFailureKind.STOCK_RECEIPT_REVERSAL,
                            companyId, branchId, JournalSourceType.STOCK_RECEIPT, receiptUid,
                            receiptNumber, postingDate)
                    .amount(totalOriginalValue)
                    .arg("currency", currency)
                    .arg("value", totalOriginalValue), ex);
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // (d) Sale reversal (COGS reversal): DR INVENTORY / CR COGS (event-driven, REQUIRES_NEW)
    //     FIX B: resolve + build + post all inside this REQUIRES_NEW boundary.
    // -------------------------------------------------------------------------

    /**
     * Post DR INVENTORY (1300) / CR COGS (5100) for a sale void at original cost.
     * (ADR-0020 D-5). REQUIRES_NEW — returns null on anomaly; never propagates.
     *
     * @param invoiceUid    sourceRef (machine linkage)
     * @param invoiceNumber human-readable invoice number for memo text (FOLLOW-001)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String postSaleReversalInNewTx(Long companyId, Long branchId, LocalDate postingDate,
                                           String invoiceUid, String invoiceNumber,
                                           String currency,
                                           BigDecimal totalOriginalValue) {
        String docLabel = invoiceNumber != null ? invoiceNumber : invoiceUid;
        try {
            ChartOfAccount inventoryAcct = configResolver.resolve(companyId, GlConfigKey.INVENTORY);
            ChartOfAccount cogsAcct      = configResolver.resolve(companyId, GlConfigKey.COGS);

            List<LineDraft> lines = List.of(
                    new LineDraft(inventoryAcct.getId(),
                            totalOriginalValue, BigDecimal.ZERO,
                            currency, "Sale reversal Inventory — " + docLabel),
                    new LineDraft(cogsAcct.getId(),
                            BigDecimal.ZERO, totalOriginalValue,
                            currency, "Sale reversal COGS — " + docLabel)
            );

            JournalEntryDraft draft = new JournalEntryDraft(
                    companyId, branchId, postingDate,
                    "COGS reversal — void " + docLabel,
                    JournalSourceType.COGS, invoiceUid,
                    null, null, lines);

            JournalEntryDto result = directPosting.post(draft);
            return result != null ? result.uid() : null;

        } catch (Exception ex) {
            rollBackQuietly();
            log.warn("InventoryGlPoster: sale reversal GL post failed for company={} invoice={} — {}",
                    companyId, docLabel, ex.getMessage());
            recordFailure(GlPostingFailure.of(GlPostingFailureKind.SALE_COGS_REVERSAL,
                            companyId, branchId, JournalSourceType.COGS, invoiceUid,
                            invoiceNumber, postingDate)
                    .amount(totalOriginalValue)
                    .arg("currency", currency)
                    .arg("value", totalOriginalValue), ex);
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // (e) Opening valuation: DR INVENTORY / CR OPENING_BALANCE_EQUITY (direct, operator TX)
    // -------------------------------------------------------------------------

    /**
     * Post DR INVENTORY (1300) / CR OPENING_BALANCE_EQUITY (3100) for opening valuation.
     * Direct post — a missing config MUST fail the operator's command (BR-INV-12).
     *
     * <p>FOLLOW-001: the opening valuation has no human document number; the on-hand uid is a
     * stable machine reference for the stock_on_hand record and is kept as the sourceRef.
     * The memo text uses the uid as a system identifier (opening valuation is an admin-only
     * operation not surfaced on the /admin/gl/journals user view in normal workflow).
     */
    public JournalEntryDto postOpeningValuationDirect(Long companyId, Long branchId,
                                                       LocalDate postingDate,
                                                       String stockOnHandUid, String currency,
                                                       BigDecimal openingValue, Long postedBy) {
        ChartOfAccount inventoryAcct = configResolver.resolve(companyId, GlConfigKey.INVENTORY);
        ChartOfAccount obeAcct       = configResolver.resolve(companyId, GlConfigKey.OPENING_BALANCE_EQUITY);

        List<LineDraft> lines = List.of(
                new LineDraft(inventoryAcct.getId(),
                        openingValue, BigDecimal.ZERO,
                        currency, "Opening inventory — " + stockOnHandUid),
                new LineDraft(obeAcct.getId(),
                        BigDecimal.ZERO, openingValue,
                        currency, "Opening balance equity — " + stockOnHandUid)
        );

        JournalEntryDraft draft = new JournalEntryDraft(
                companyId, branchId, postingDate,
                "Opening inventory valuation — " + stockOnHandUid,
                JournalSourceType.OPENING_INVENTORY, stockOnHandUid,
                null, postedBy, lines);

        return directPosting.post(draft);
    }

    // -------------------------------------------------------------------------
    // (f) Adjustment revaluation: DR STOCK_ADJUSTMENT / CR INVENTORY or reverse (direct)
    // -------------------------------------------------------------------------

    /**
     * Post DR STOCK_ADJUSTMENT (5160) / CR INVENTORY (1300) for an adjustment decrease,
     * or DR INVENTORY / CR STOCK_ADJUSTMENT for an increase. Opening stock is not a gain, so its
     * other side is OPENING_BALANCE_EQUITY (ADR-0084 C-1).
     * Direct post — a missing config MUST fail the operator's command (BR-INV-12).
     *
     * @param cmd bundles the adjustment-specific posting parameters to keep the method under
     *            the 7-param limit.
     */
    public JournalEntryDto postAdjustmentDirect(Long companyId, Long branchId,
                                                 LocalDate postingDate,
                                                 AdjustmentPostCmd cmd) {
        ChartOfAccount inventoryAcct   = configResolver.resolve(companyId, GlConfigKey.INVENTORY);
        boolean opening = AdjustmentReason.OPENING_STOCK.name().equals(cmd.reasonCode());
        ChartOfAccount adjustmentAcct  = configResolver.resolve(companyId,
                adjustmentKey(cmd.reasonCode()));

        // FOLLOW-001: build a human-readable memo; never embed the raw ULID (movementUid).
        // Use productCode + reasonCode as the descriptor — always available from the caller.
        String memoDescriptor = buildAdjustmentDescriptor(cmd);

        // ADR-0025 D-6: only the P&L-relevant leg (STOCK_ADJUSTMENT expense) carries the
        // dimension tag; the balance-sheet INVENTORY control leg posts untagged (D-6 decision).
        List<LineDraft> lines;
        if (cmd.decrease()) {
            // DR STOCK_ADJUSTMENT (expense — tagged) / CR INVENTORY (BS — untagged)
            lines = List.of(
                    new LineDraft(adjustmentAcct.getId(),
                            cmd.value(), BigDecimal.ZERO,
                            cmd.currency(), "Stock adjustment — " + memoDescriptor,
                            cmd.costCentreValueId(), cmd.departmentValueId(), null, null),
                    new LineDraft(inventoryAcct.getId(),
                            BigDecimal.ZERO, cmd.value(),
                            cmd.currency(), "Inventory adjustment — " + memoDescriptor)
            );
        } else {
            // DR INVENTORY (BS — untagged) / CR STOCK_ADJUSTMENT (expense — tagged)
            lines = List.of(
                    new LineDraft(inventoryAcct.getId(),
                            cmd.value(), BigDecimal.ZERO,
                            cmd.currency(), "Inventory adjustment — " + memoDescriptor),
                    opening
                            ? new LineDraft(adjustmentAcct.getId(),
                                    BigDecimal.ZERO, cmd.value(),
                                    cmd.currency(), "Opening balance equity — " + memoDescriptor)
                            : new LineDraft(adjustmentAcct.getId(),
                                    BigDecimal.ZERO, cmd.value(),
                                    cmd.currency(), "Stock adjustment — " + memoDescriptor,
                                    cmd.costCentreValueId(), cmd.departmentValueId(), null, null)
            );
        }

        JournalEntryDraft draft = new JournalEntryDraft(
                companyId, branchId, postingDate,
                "Stock adjustment " + memoDescriptor,
                JournalSourceType.STOCK_ADJUSTMENT, cmd.sourceRef(),
                null, cmd.postedBy(), lines);

        return directPosting.post(draft);
    }

    /** Setter-injected so hand-built posters keep compiling. */
    private com.erp.modules.gl.service.RestaurantGlAccounts restaurantAccounts;

    @Autowired(required = false)
    void setRestaurantAccounts(com.erp.modules.gl.service.RestaurantGlAccounts restaurantAccounts) {
        this.restaurantAccounts = restaurantAccounts;
    }

    /**
     * Post DR FOOD_WASTE / CR INVENTORY for food voided after it was made (ADR-0085 B-2), one pair
     * per ingredient. REQUIRES_NEW: the void has already happened, so a failure is recorded as a
     * posting exception and null is returned.
     *
     * @param eventUid    source ref; one journal per void
     * @param orderNumber the restaurant order, for the memo
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String postFoodWasteInNewTx(Long companyId, Long branchId, LocalDate postingDate,
                                       String eventUid, String orderNumber, String currency,
                                       List<CogsLeg> legs) {
        if (legs.isEmpty()) return null;
        String docLabel = orderNumber != null ? orderNumber : "restaurant order";
        try {
            String existingUid = existingJournalUid(companyId, JournalSourceType.STOCK_ADJUSTMENT,
                    eventUid);
            if (existingUid != null) {
                return existingUid;
            }
            if (restaurantAccounts != null) {
                // False is not acted on here: resolve then fails with the reason and is recorded.
                restaurantAccounts.ensure(companyId, GlConfigKey.FOOD_WASTE);
            }
            ChartOfAccount wasteAcct     = configResolver.resolve(companyId, GlConfigKey.FOOD_WASTE);
            ChartOfAccount inventoryAcct = configResolver.resolve(companyId, GlConfigKey.INVENTORY);

            List<LineDraft> lines = new ArrayList<>();
            for (CogsLeg leg : legs) {
                lines.add(new LineDraft(wasteAcct.getId(), leg.value(), BigDecimal.ZERO,
                        currency, "Food waste " + leg.productCode() + " — " + docLabel));
                lines.add(new LineDraft(inventoryAcct.getId(), BigDecimal.ZERO, leg.value(),
                        currency, "Inventory out " + leg.productCode() + " — " + docLabel));
            }
            JournalEntryDto result = directPosting.post(new JournalEntryDraft(
                    companyId, branchId, postingDate, "Food waste — voided on " + docLabel,
                    JournalSourceType.STOCK_ADJUSTMENT, eventUid, null, null, lines));
            return result != null ? result.uid() : null;
        } catch (Exception ex) {
            rollBackQuietly();
            log.warn("InventoryGlPoster: food waste GL post failed for company={} order={} — {}",
                    companyId, docLabel, ex.getMessage());
            recordFailure(GlPostingFailure.of(GlPostingFailureKind.FOOD_WASTE, companyId, branchId,
                            JournalSourceType.STOCK_ADJUSTMENT, eventUid, orderNumber, postingDate)
                    .amount(legs.stream().map(CogsLeg::value).reduce(BigDecimal.ZERO, BigDecimal::add))
                    .arg("currency", currency)
                    .arg("legs", legs), ex);
            return null;
        }
    }

    /** The other side of a stock adjustment: kitchen waste and staff meals have their own accounts. */
    private static GlConfigKey adjustmentKey(String reasonCode) {
        if (AdjustmentReason.OPENING_STOCK.name().equals(reasonCode)) {
            return GlConfigKey.OPENING_BALANCE_EQUITY;
        }
        if (AdjustmentReason.WASTE.name().equals(reasonCode)) {
            return GlConfigKey.FOOD_WASTE;
        }
        if (AdjustmentReason.STAFF_MEAL.name().equals(reasonCode)) {
            return GlConfigKey.STAFF_MEALS;
        }
        return GlConfigKey.STOCK_ADJUSTMENT;
    }

    /** Build human-readable descriptor for the adjustment GL memo (FOLLOW-001). */
    private static String buildAdjustmentDescriptor(AdjustmentPostCmd cmd) {
        String base = cmd.productCode() != null ? cmd.productCode() : "UNKNOWN";
        if (cmd.reasonCode() != null && !cmd.reasonCode().isBlank()) {
            return base + "/" + cmd.reasonCode();
        }
        return base;
    }

    // -------------------------------------------------------------------------
    // (g) Landed cost: DR INVENTORY / CR LANDED_COST_CLEARING (event-driven, REQUIRES_NEW)
    //     ADR-0027 D-5 / D-9. GRNI-bridge pattern reused for LANDED_COST_CLEARING (2160).
    // -------------------------------------------------------------------------

    /**
     * Post DR INVENTORY (1300) / CR LANDED_COST_CLEARING (2160) for the total landed-cost amount.
     * One journal per landed cost confirm. REQUIRES_NEW — returns null on anomaly; never propagates.
     *
     * @param landedCostUid    sourceRef (machine linkage — landed_cost.uid)
     * @param landedCostNumber human-readable LC number for memo text (FOLLOW-001)
     * @param totalAmount      sum of all charge allocations
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String postLandedCostInNewTx(Long companyId, Long branchId, LocalDate postingDate,
                                         String landedCostUid, String landedCostNumber,
                                         String currency,
                                         BigDecimal totalAmount) {
        String docLabel = landedCostNumber != null ? landedCostNumber : landedCostUid;
        try {
            String existingUid = existingJournalUid(companyId, JournalSourceType.LANDED_COST, landedCostUid);
            if (existingUid != null) {
                return existingUid;
            }
            ChartOfAccount inventoryAcct     = configResolver.resolve(companyId, GlConfigKey.INVENTORY);
            ChartOfAccount landedClearAcct   = configResolver.resolve(companyId, GlConfigKey.LANDED_COST_CLEARING);

            List<LineDraft> lines = List.of(
                    new LineDraft(inventoryAcct.getId(),
                            totalAmount, BigDecimal.ZERO,
                            currency, "Landed cost — " + docLabel),
                    new LineDraft(landedClearAcct.getId(),
                            BigDecimal.ZERO, totalAmount,
                            currency, "Landed cost clearing — " + docLabel)
            );

            JournalEntryDraft draft = new JournalEntryDraft(
                    companyId, branchId, postingDate,
                    "Landed cost " + docLabel,
                    JournalSourceType.LANDED_COST, landedCostUid,
                    null, null, lines);

            JournalEntryDto result = directPosting.post(draft);
            return result != null ? result.uid() : null;

        } catch (Exception ex) {
            rollBackQuietly();
            log.warn("InventoryGlPoster: landed cost GL post failed for company={} landedCost={} — {}",
                    companyId, docLabel, ex.getMessage());
            recordFailure(GlPostingFailure.of(GlPostingFailureKind.LANDED_COST, companyId,
                            branchId, JournalSourceType.LANDED_COST, landedCostUid,
                            landedCostNumber, postingDate)
                    .amount(totalAmount)
                    .arg("currency", currency)
                    .arg("value", totalAmount), ex);
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // (h) Purchase return: DR GRNI / CR INVENTORY (event-driven, REQUIRES_NEW)
    //     ADR-0027 D-7. Symmetric reverse of receipt: stock goes back to supplier.
    // -------------------------------------------------------------------------

    /**
     * Post DR GRNI (2150) / CR INVENTORY (1300) for a purchase return at original receipt cost.
     * One journal per confirmed purchase return. REQUIRES_NEW — returns null on anomaly; never propagates.
     *
     * @param returnUid        sourceRef (machine linkage — purchase_return.uid)
     * @param returnNumber     human-readable return number for memo text (FOLLOW-001)
     * @param totalReturnValue total value being returned (sum of line_value_amount from return lines)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String postPurchaseReturnInNewTx(Long companyId, Long branchId, LocalDate postingDate,
                                             String returnUid, String returnNumber,
                                             String currency,
                                             BigDecimal totalReturnValue) {
        String docLabel = returnNumber != null ? returnNumber : returnUid;
        try {
            String existingUid = existingJournalUid(companyId, JournalSourceType.PURCHASE_RETURN, returnUid);
            if (existingUid != null) {
                return existingUid;
            }
            ChartOfAccount grniAcct      = configResolver.resolve(companyId, GlConfigKey.GRNI);
            ChartOfAccount inventoryAcct = configResolver.resolve(companyId, GlConfigKey.INVENTORY);

            List<LineDraft> lines = List.of(
                    new LineDraft(grniAcct.getId(),
                            totalReturnValue, BigDecimal.ZERO,
                            currency, "Purchase return GRNI — " + docLabel),
                    new LineDraft(inventoryAcct.getId(),
                            BigDecimal.ZERO, totalReturnValue,
                            currency, "Purchase return Inventory — " + docLabel)
            );

            JournalEntryDraft draft = new JournalEntryDraft(
                    companyId, branchId, postingDate,
                    "Purchase return " + docLabel,
                    JournalSourceType.PURCHASE_RETURN, returnUid,
                    null, null, lines);

            JournalEntryDto result = directPosting.post(draft);
            return result != null ? result.uid() : null;

        } catch (Exception ex) {
            rollBackQuietly();
            log.warn("InventoryGlPoster: purchase return GL post failed for company={} return={} — {}",
                    companyId, docLabel, ex.getMessage());
            recordFailure(GlPostingFailure.of(GlPostingFailureKind.PURCHASE_RETURN, companyId,
                            branchId, JournalSourceType.PURCHASE_RETURN, returnUid, returnNumber,
                            postingDate)
                    .amount(totalReturnValue)
                    .arg("currency", currency)
                    .arg("value", totalReturnValue), ex);
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // Value-object legs / commands
    // -------------------------------------------------------------------------

    /** Per receipt-line GL leg data. */
    public record ReceiptLeg(String grLineUid, String productCode, BigDecimal value) {}

    /** Per sale-component GL leg data. */
    public record CogsLeg(Long productId, String productCode, BigDecimal value) {}

    /** A sold/issued quantity that had no average cost, so no COGS leg could be built (G-11). */
    public record UncostedLeg(Long productId, String productCode, BigDecimal qty) {}

    /** Per project-issue GL leg data (ADR-0033 D-5). */
    public record ProjectCogsLeg(Long productId, String productCode, BigDecimal value,
                                 String projectCostType) {}

    /**
     * Parameters for {@link #postAdjustmentDirect} — bundles the adjustment-specific
     * fields so the method stays under the 7-parameter Sonar limit (java:S107).
     *
     * <p>ADR-0025 D-6: {@code costCentreValueId} and {@code departmentValueId} are optional
     * dimension tag ids for the expense leg (already resolved by the caller via
     * {@code DimensionResolver}). Null = untagged (NFR-CC-01).
     *
     * <p>FOLLOW-001: {@code productCode} and {@code reasonCode} are used for human-readable memo
     * text; {@code sourceRef} is the machine uid for sourceRef linkage (never shown in memo text).
     * The legacy 5-arg constructor defaults productCode, reasonCode, and sourceRef to null for
     * backward compatibility (existing callers are migrated to the named constructor).
     */
    public record AdjustmentPostCmd(
            /** Machine reference for JournalEntry.sourceRef — uid, never shown in memo text. */
            String sourceRef,
            String currency,
            BigDecimal value,
            boolean decrease,
            Long postedBy,
            Long costCentreValueId,
            Long departmentValueId,
            /** Human-readable product code for memo text (e.g. "RICE-5KG"). FOLLOW-001. */
            String productCode,
            /** Reason code for memo text (e.g. "DAMAGE", "COUNT_CORRECTION"). FOLLOW-001. */
            String reasonCode
    ) {
        /** Convenience 7-arg constructor — dimension-tagged, no productCode/reasonCode. */
        public AdjustmentPostCmd(String sourceRef, String currency,
                                 BigDecimal value, boolean decrease, Long postedBy,
                                 Long costCentreValueId, Long departmentValueId) {
            this(sourceRef, currency, value, decrease, postedBy,
                    costCentreValueId, departmentValueId, null, null);
        }

        /** Convenience 5-arg constructor — backward compat, no dimensions / no memo info. */
        public AdjustmentPostCmd(String sourceRef, String currency,
                                 BigDecimal value, boolean decrease, Long postedBy) {
            this(sourceRef, currency, value, decrease, postedBy, null, null, null, null);
        }

        /**
         * Legacy alias: old callers used field name {@code movementUid} for the sourceRef.
         * @deprecated Use {@link #sourceRef()} — kept for zero-risk migration; will be removed.
         */
        @Deprecated
        public String movementUid() { return sourceRef; }
    }
}
