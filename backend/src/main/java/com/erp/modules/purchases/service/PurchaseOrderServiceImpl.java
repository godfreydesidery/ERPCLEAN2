package com.erp.modules.purchases.service;

import com.erp.modules.approvals.domain.dto.ApprovalRequestDto;
import com.erp.modules.approvals.domain.enums.ApprovalRequestStatus;
import com.erp.modules.approvals.domain.enums.DecisionAction;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.domain.entity.Supplier;
import com.erp.modules.parties.repository.PaymentTermsRepository;
import com.erp.modules.parties.repository.SupplierRepository;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.ProductBulkPack;
import com.erp.modules.products.domain.entity.UnitOfMeasure;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.modules.purchases.domain.dto.AddPurchaseOrderLineRequest;
import com.erp.modules.purchases.domain.dto.ApprovePoRequest;
import com.erp.modules.purchases.domain.dto.CreatePurchaseOrderRequest;
import com.erp.modules.purchases.domain.dto.PurchaseOrderApprovalSnapshotDto;
import com.erp.modules.purchases.domain.dto.PurchaseOrderDto;
import com.erp.modules.purchases.domain.dto.PurchaseOrderLineDto;
import com.erp.modules.purchases.domain.dto.UpdatePurchaseOrderLineRequest;
import com.erp.modules.purchases.domain.dto.UpdatePurchaseOrderRequest;
import com.erp.modules.purchases.domain.dto.VoidPurchaseOrderRequest;
import com.erp.modules.purchases.domain.entity.GoodsReceipt;
import com.erp.modules.purchases.domain.entity.PurchaseOrder;
import com.erp.modules.purchases.domain.entity.PurchaseOrderLine;
import com.erp.modules.purchases.domain.entity.PurchaseRequisition;
import com.erp.modules.purchases.domain.entity.PurchaseRequisitionLine;
import com.erp.modules.purchases.domain.entity.SupplierQuote;
import com.erp.modules.purchases.domain.entity.SupplierQuoteLine;
import com.erp.modules.purchases.domain.enums.GoodsReceiptStatus;
import com.erp.modules.purchases.domain.enums.PoApprovalStatus;
import com.erp.modules.purchases.domain.enums.PurchaseOrderOrigin;
import com.erp.modules.purchases.domain.enums.PurchaseOrderStatus;
import com.erp.modules.purchases.repository.GoodsReceiptRepository;
import com.erp.modules.purchases.repository.PurchaseOrderLineRepository;
import com.erp.modules.purchases.repository.PurchaseOrderRepository;
import com.erp.modules.purchases.repository.PurchaseRequisitionLineRepository;
import com.erp.modules.purchases.repository.PurchaseRequisitionRepository;
import com.erp.modules.purchases.repository.SupplierQuoteLineRepository;
import com.erp.modules.purchases.repository.SupplierQuoteRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.money.CurrencyCode;
import com.erp.platform.common.repository.Lookups;
import com.erp.platform.security.MakerChecker;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Purchase Order lifecycle service (ADR-0011, FR-PURCH-01a/02a/04/05/06).
 *
 * <p>Security: {@code scopeGuard.assertCanActIn} on EVERY read path (brief §4a).
 * Cross-tenant refs (supplier, product, unit) resolved scoped to PO's company (F15).
 * Lines are immutable after ORDERED (BR-PURCH-05). ORDERED PO's lines are frozen.
 */
@Service
@Transactional
public class PurchaseOrderServiceImpl implements PurchaseOrderService {

    private final PurchaseOrderRepository     orders;
    private final PurchaseOrderLineRepository lines;
    private final GoodsReceiptRepository      receipts;
    private final SupplierRepository          suppliers;
    private final PaymentTermsRepository      paymentTermsRepo;
    private final ProductRepository           products;
    private final UnitOfMeasureRepository     units;
    private final ProductBulkPackRepository   bulkPacks;
    private final CompanyRepository           companies;
    private final PurchaseNumberGenerator     numberGen;
    private final PurchaseOrderTotalsCalculator totals;
    private final ScopeGuard                  scopeGuard;
    private final AuditService                audit;
    // procurement-depth additions (ADR-0027)
    private final PoApprovalGate              approvalGate;
    private final SupplierQuoteRepository     quotes;
    private final SupplierQuoteLineRepository quoteLines;
    // APPROVALS-047: branch uid resolution for approval engine submit
    private final BranchRepository            branches;
    // D-3: requisition Convert → PO (same module — direct repository access allowed)
    private final PurchaseRequisitionRepository     requisitions;
    private final PurchaseRequisitionLineRepository requisitionLines;

    private static final String ERR_PRODUCT_NOT_FOUND = "Product not found.";
    private static final String ERR_UNIT_NOT_FOUND    = "Unit not found.";

    public PurchaseOrderServiceImpl(PurchaseOrderRepository orders,
                                    PurchaseOrderLineRepository lines,
                                    GoodsReceiptRepository receipts,
                                    SupplierRepository suppliers,
                                    PaymentTermsRepository paymentTermsRepo,
                                    ProductRepository products,
                                    UnitOfMeasureRepository units,
                                    ProductBulkPackRepository bulkPacks,
                                    CompanyRepository companies,
                                    PurchaseNumberGenerator numberGen,
                                    PurchaseOrderTotalsCalculator totals,
                                    ScopeGuard scopeGuard,
                                    AuditService audit,
                                    PoApprovalGate approvalGate,
                                    SupplierQuoteRepository quotes,
                                    SupplierQuoteLineRepository quoteLines,
                                    BranchRepository branches,
                                    PurchaseRequisitionRepository requisitions,
                                    PurchaseRequisitionLineRepository requisitionLines) {
        this.orders       = orders;
        this.lines        = lines;
        this.receipts     = receipts;
        this.suppliers    = suppliers;
        this.paymentTermsRepo = paymentTermsRepo;
        this.products     = products;
        this.units        = units;
        this.bulkPacks    = bulkPacks;
        this.companies    = companies;
        this.numberGen    = numberGen;
        this.totals       = totals;
        this.scopeGuard   = scopeGuard;
        this.audit        = audit;
        this.approvalGate = approvalGate;
        this.quotes       = quotes;
        this.quoteLines   = quoteLines;
        this.branches     = branches;
        this.requisitions     = requisitions;
        this.requisitionLines = requisitionLines;
    }

    // -------------------------------------------------------------------------
    // Create
    // -------------------------------------------------------------------------

    @Override
    public PurchaseOrderDto create(CreatePurchaseOrderRequest req) {
        return createWithOrigin(req, PurchaseOrderOrigin.MANUAL);
    }

    @Override
    public PurchaseOrderDto createWithOrigin(CreatePurchaseOrderRequest req,
                                              PurchaseOrderOrigin origin) {
        Long companyId = resolveCompanyId(req.companyUid());
        RequestContext.Principal ctx = RequestContext.get();
        scopeGuard.assertCanActIn(ctx, companyId);

        Long branchId = branchIdFromContext(ctx);

        // Resolve supplier scoped to this company (F15, BR-PURCH-02)
        Supplier supplier = resolveSupplier(companyId, req.supplierUid());

        PurchaseOrder po = new PurchaseOrder(
                companyId, branchId, supplier.getId(),
                supplier.getCode(), supplier.getDisplayName(),
                req.currency(), actorId());
        // V96 (K3): provenance is stamped here, at construction, so the row is never briefly
        // mislabelled and no second UPDATE is needed. MANUAL is the entity default.
        if (origin == PurchaseOrderOrigin.DIRECT_RECEIPT) {
            po.markSynthesisedByDirectReceipt();
        }
        po.setNotes(req.notes());
        if (req.expectedDate() != null) {
            po.setExpectedDate(req.expectedDate());
        }

        // ADR-0041 D1 — resolve payment terms: request uid > supplier default. Stored at create.
        po.setPaymentTermsId(resolvePaymentTermsId(req.paymentTermsUid(), supplier));

        PurchaseOrder saved = orders.save(po);

        // Add any inline lines if provided
        if (req.lines() != null && !req.lines().isEmpty()) {
            for (AddPurchaseOrderLineRequest lineReq : req.lines()) {
                addLineInternal(saved, lineReq);
            }
            recomputeTotals(saved);
        }

        audit.record(AuditEvent.of(AuditActions.PURCHASE_ORDER_CREATE, "purchase_orders",
                        saved.getId(), saved.getUid())
                .detail(Map.of(
                        "supplierUid", req.supplierUid(),
                        "currency", req.currency(),
                        "origin", saved.getOrigin().name())));

        return toDto(saved);
    }

    // -------------------------------------------------------------------------
    // Read paths
    // -------------------------------------------------------------------------

    @Override
    @Transactional
    public PurchaseOrderDto getByUid(String uid) {
        PurchaseOrder po = requireOrder(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());
        // Lazy "poll on read": pull the live decision from the approval engine so a PO approved
        // (or rejected) via the generic Approvals inbox shows up on the very next detail read
        // instead of staying PENDING forever (see reconcileApprovalStatus).
        reconcileApprovalStatus(po);
        return toDto(po);
    }

    /**
     * {@inheritDoc}
     *
     * <p>One query, no engine poll, no write — see the interface for why the AP bill list must not
     * reach these two facts through {@link #getByUid(String)}. Deliberately NOT wired into
     * {@code placeOrder} or the AP payment gate: those act on the decision and so must see a
     * reconciled status, not a stored one.
     */
    @Override
    @Transactional(readOnly = true)
    public Map<String, PurchaseOrderApprovalSnapshotDto> findApprovalSnapshots(
            Collection<String> uids) {
        if (uids == null || uids.isEmpty()) {
            return Map.of();
        }
        Set<String> distinct = uids.stream()
                .filter(u -> u != null && !u.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (distinct.isEmpty()) {
            return Map.of();
        }
        RequestContext.Principal ctx = RequestContext.get();
        Map<String, PurchaseOrderApprovalSnapshotDto> byUid = new LinkedHashMap<>();
        for (PurchaseOrderApprovalSnapshotDto snapshot
                : orders.findApprovalSnapshotsByUidIn(distinct)) {
            // Tenancy scoped from the LOADED row, never from a caller parameter. Out-of-scope rows
            // are dropped rather than refused: this feeds a listing, and one stray reference must
            // not take the whole page down.
            if (scopeGuard.canActIn(ctx, snapshot.companyId())) {
                byUid.put(snapshot.uid(), snapshot);
            }
        }
        return byUid;
    }

    /**
     * {@inheritDoc}
     *
     * <p>V96 (K3): the default list is the BUYER's list — orders a person raised. The orders
     * synthesised to anchor a direct goods receipt are book-keeping artefacts (already fully
     * received, nothing to action) and would otherwise swamp the screen one-per-delivery, so they
     * are filtered out of both the browse and the search path unless the caller opts in.
     * {@code origin} is NOT NULL with a MANUAL default, so every order that predates V96 still
     * appears exactly as before.
     */
    @Override
    @Transactional(readOnly = true)
    public Page<PurchaseOrderDto> list(Long companyId, String q, boolean includeDirectReceipts,
                                        Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Collection<PurchaseOrderOrigin> origins = includeDirectReceipts
                ? EnumSet.allOf(PurchaseOrderOrigin.class)
                : EnumSet.of(PurchaseOrderOrigin.MANUAL);
        if (q != null && !q.isBlank()) {
            return orders.search(companyId, q, origins, pageable).map(this::toDto);
        }
        return orders.findByCompanyIdAndOriginIn(companyId, origins, pageable).map(this::toDto);
    }

    /**
     * {@inheritDoc}
     *
     * <p>PUR-11: the PO list's Status filter and the receive screen's PO picker (ORDERED +
     * PARTIALLY_RECEIVED in ONE call) both land here. No statuses = the unfiltered list above.
     */
    @Override
    @Transactional(readOnly = true)
    public Page<PurchaseOrderDto> list(Long companyId, String q, boolean includeDirectReceipts,
                                        Collection<PurchaseOrderStatus> statuses, Pageable pageable) {
        if (statuses == null || statuses.isEmpty()) {
            return list(companyId, q, includeDirectReceipts, pageable);
        }
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Collection<PurchaseOrderOrigin> origins = includeDirectReceipts
                ? EnumSet.allOf(PurchaseOrderOrigin.class)
                : EnumSet.of(PurchaseOrderOrigin.MANUAL);
        String term = q != null && !q.isBlank() ? q.trim() : null;
        return orders.searchByStatus(companyId, term, origins, statuses, pageable).map(this::toDto);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseOrderLineDto> listLines(String purchaseOrderUid) {
        PurchaseOrder po = requireOrder(purchaseOrderUid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());
        return lines.findByPurchaseOrderIdOrderByLineNo(po.getId())
                .stream().map(PurchaseOrderLineDto::from).toList();
    }

    // -------------------------------------------------------------------------
    // Update header
    // -------------------------------------------------------------------------

    @Override
    public PurchaseOrderDto update(String uid, UpdatePurchaseOrderRequest req) {
        PurchaseOrder po = requireOrder(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());
        assertDraft(po, "update");

        if (req.supplierUid() != null && !req.supplierUid().isBlank()) {
            Supplier supplier = resolveSupplier(po.getCompanyId(), req.supplierUid());
            boolean supplierChanged = !Objects.equals(supplier.getId(), po.getSupplierId())
                    || !Objects.equals(supplier.getCode(), po.getSupplierCode());
            if (supplierChanged) {
                assertNotUnderApproval(po);   // B-01: notes / expected date stay editable
            }
            // A DRAFT PO is freely editable, supplier included (ADR-0011 D-6). The FK and the
            // code/name snapshot must move together: changing only the snapshot left the order
            // pointing at the old supplier (receipts, bills and AP read supplier_id).
            po.setSupplierId(supplier.getId());
            po.setSupplierCode(supplier.getCode());
            po.setSupplierName(supplier.getDisplayName());
            if (supplierChanged) {
                // Payment terms follow the new supplier (owner, 2026-12-23): the old supplier's
                // terms must not ride along. Null here is backfilled from the supplier at place.
                po.setPaymentTermsId(supplier.getPaymentTermsId());
            }
        }
        if (req.notes() != null) {
            po.setNotes(req.notes());
        }
        if (req.expectedDate() != null) {
            po.setExpectedDate(req.expectedDate());
        }
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.PURCHASE_ORDER_UPDATE, "purchase_orders",
                po.getId(), po.getUid()).detail(Map.of("action", "header update")));
        return toDto(po);
    }

    // -------------------------------------------------------------------------
    // Lines
    // -------------------------------------------------------------------------

    @Override
    public PurchaseOrderLineDto addLine(String purchaseOrderUid, AddPurchaseOrderLineRequest req) {
        PurchaseOrder po = requireOrder(purchaseOrderUid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());
        assertDraft(po, "add a line to");
        assertNotUnderApproval(po);

        PurchaseOrderLine saved = addLineInternal(po, req);
        recomputeTotals(po);

        audit.record(AuditEvent.of(AuditActions.PURCHASE_ORDER_LINE_ADD, "purchase_order_lines",
                        po.getId(), po.getUid())
                .detail(Map.of(
                        "productUid", req.productUid(),
                        "orderedQty", req.orderedQty().toPlainString(),
                        "unitCost", req.unitCostAmount().toPlainString())));
        return PurchaseOrderLineDto.from(saved);
    }

    @Override
    public PurchaseOrderLineDto updateLine(String purchaseOrderUid, String lineUid,
                                           UpdatePurchaseOrderLineRequest req) {
        PurchaseOrder po = requireOrder(purchaseOrderUid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());
        assertDraft(po, "update a line on");

        PurchaseOrderLine line = requireLine(lineUid, po.getId());
        if (!sameAmount(line.getOrderedQty(), req.orderedQty())
                || !sameAmount(line.getUnitCostAmount(), req.unitCostAmount())) {
            assertNotUnderApproval(po);
        }
        assertPositiveQty(req.orderedQty());
        assertCostValid(req.unitCostAmount(), req.note());

        // Recompute base qty for the new ordered qty (unit doesn't change on update)
        UnitOfMeasure unit = units.findById(line.getUnitId())
                .orElseThrow(() -> new NotFoundException(ERR_UNIT_NOT_FOUND));
        Product product = products.findById(line.getProductId())
                .orElseThrow(() -> new NotFoundException(ERR_PRODUCT_NOT_FOUND));
        BigDecimal qtyInBase = computeQtyInBase(product, unit, req.orderedQty());
        BigDecimal lineTotal = req.unitCostAmount().multiply(req.orderedQty());

        line.setOrderedQty(req.orderedQty());
        line.setOrderedQtyInBase(qtyInBase);
        line.setUnitCostAmount(req.unitCostAmount());
        line.setLineTotalAmount(lineTotal);
        line.setUpdatedAt(Instant.now());
        line.setUpdatedBy(actorId());

        recomputeTotals(po);

        audit.record(AuditEvent.of(AuditActions.PURCHASE_ORDER_LINE_UPDATE, "purchase_order_lines",
                po.getId(), po.getUid())
                .detail(Map.of("lineUid", lineUid, "orderedQty", req.orderedQty().toPlainString())));
        return PurchaseOrderLineDto.from(line);
    }

    @Override
    public void removeLine(String purchaseOrderUid, String lineUid) {
        PurchaseOrder po = requireOrder(purchaseOrderUid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());
        assertDraft(po, "remove a line from");
        assertNotUnderApproval(po);

        PurchaseOrderLine line = requireLine(lineUid, po.getId());
        lines.delete(line);
        recomputeTotals(po);

        audit.record(AuditEvent.of(AuditActions.PURCHASE_ORDER_LINE_REMOVE, "purchase_order_lines",
                po.getId(), po.getUid()).detail(Map.of("lineUid", lineUid)));
    }

    // -------------------------------------------------------------------------
    // Lifecycle transitions
    // -------------------------------------------------------------------------

    @Override
    public PurchaseOrderDto placeOrder(String uid) {
        PurchaseOrder po = requireOrder(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());
        assertDraft(po, "place");

        List<PurchaseOrderLine> lineList = lines.findByPurchaseOrderIdOrderByLineNo(po.getId());
        if (lineList.isEmpty()) {
            throw new IllegalStateException(
                    "Cannot place an order with no lines. Please add at least one line before placing.");
        }

        // Freeze totals
        totals.recompute(po, lineList);

        // Reconcile against the approval engine BEFORE gating: an approver may have decided via
        // the generic Approvals inbox, which writes only to the engine's own request row, not to
        // this PO. Without this, a PENDING PO stays blocked here forever even after approval.
        reconcileApprovalStatus(po);

        // Approval gate check (ADR-0027 D-6, FR-PROC-13): block DRAFT→ORDERED if over-threshold
        // and not yet approved.  requiresApproval() reads PurchaseSettings; returns false when gate
        // is disabled (the default for new companies — safe fallback).
        if (approvalGate.requiresApproval(po, null)
                && po.getApprovalStatus() != PoApprovalStatus.APPROVED) {
            throw new IllegalStateException(
                    "This purchase order requires approval before it can be placed. "
                            + "Please submit it for approval and wait until it is approved.");
        }

        // ADR-0041 D1 — backfill payment terms from the supplier default at place if not set at create.
        if (po.getPaymentTermsId() == null) {
            Supplier supplier = suppliers.findById(po.getSupplierId()).orElse(null);
            if (supplier != null && supplier.getPaymentTermsId() != null) {
                po.setPaymentTermsId(supplier.getPaymentTermsId());
            }
        }

        // Assign PO number (ADR-0011 D-6) — inside this TX
        String number = numberGen.nextPurchaseOrder(po.getCompanyId());
        po.setOrderNumber(number);
        po.setStatus(PurchaseOrderStatus.ORDERED);
        po.setOrderedAt(Instant.now());
        po.setOrderedBy(actorId());
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.PURCHASE_ORDER_PLACE, "purchase_orders",
                        po.getId(), po.getUid())
                .detail(Map.of(
                        "orderNumber", number,
                        "orderTotal", po.getOrderTotalAmount().toPlainString())));
        return toDto(po);
    }

    @Override
    public PurchaseOrderDto closeOrder(String uid) {
        PurchaseOrder po = requireOrder(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());
        if (po.getStatus() != PurchaseOrderStatus.ORDERED
                && po.getStatus() != PurchaseOrderStatus.PARTIALLY_RECEIVED
                && po.getStatus() != PurchaseOrderStatus.RECEIVED) {
            throw new IllegalStateException(
                    "Can only close an ORDERED, PARTIALLY_RECEIVED, or RECEIVED PO; "
                            + "current status: " + po.getStatus());
        }
        po.setStatus(PurchaseOrderStatus.CLOSED);
        po.setClosedAt(Instant.now());
        po.setClosedBy(actorId());
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.PURCHASE_ORDER_CLOSE, "purchase_orders",
                po.getId(), po.getUid()).detail(Map.of("orderNumber", po.getOrderNumber())));
        return toDto(po);
    }

    @Override
    public PurchaseOrderDto voidOrder(String uid, VoidPurchaseOrderRequest req) {
        PurchaseOrder po = requireOrder(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());

        // FLOW-PROCURE-TO-PAY-035 (a): null/blank reason must be rejected before any Map.of call
        if (req.reason() == null || req.reason().isBlank()) {
            throw new IllegalArgumentException("A reason is required to void a purchase order.");
        }

        if (po.getStatus() == PurchaseOrderStatus.RECEIVED
                || po.getStatus() == PurchaseOrderStatus.CLOSED) {
            // ADR-0011 D-6: RECEIVED and CLOSED POs cannot be voided
            throw new IllegalStateException(
                    "A purchase order in " + po.getStatus() + " status cannot be voided. "
                            + "If partially received, void all goods receipts first.");
        }
        if (po.getStatus() == PurchaseOrderStatus.VOID) {
            throw new IllegalStateException("PO is already VOID.");
        }

        // If non-DRAFT: check no non-void GRs exist (service guard, ADR-0011 D-6)
        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            List<GoodsReceipt> nonVoidGrs = receipts.findByPurchaseOrderId(po.getId())
                    .stream()
                    .filter(gr -> gr.getStatus() != GoodsReceiptStatus.VOID)
                    .toList();
            if (!nonVoidGrs.isEmpty()) {
                // ADR-0011 D-6: all goods receipts must be voided before the PO can be voided
                throw new IllegalStateException(
                        "Cannot void a PO that has non-void goods receipts. "
                                + "Please void all goods receipts first.");
            }
        }

        // FLOW-PROCURE-TO-PAY-035 (b): chk_purchase_order_number_when_ordered requires
        // order_number IS NOT NULL for any status != DRAFT.  A DRAFT has no number yet, so
        // assign one before changing the status to VOID.
        if (po.getStatus() == PurchaseOrderStatus.DRAFT && po.getOrderNumber() == null) {
            po.setOrderNumber(numberGen.nextPurchaseOrder(po.getCompanyId()));
        }

        po.setStatus(PurchaseOrderStatus.VOID);
        po.setVoidedAt(Instant.now());
        po.setVoidedBy(actorId());
        po.setVoidReason(req.reason());
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());

        String number = po.getOrderNumber();   // never null here — assigned above if was DRAFT
        audit.record(AuditEvent.of(AuditActions.PURCHASE_ORDER_VOID, "purchase_orders",
                        po.getId(), po.getUid())
                .detail(Map.of("orderNumber", number, "voidReason", req.reason())));
        return toDto(po);
    }

    // -------------------------------------------------------------------------
    // Package-visible: PO status recompute (called by GoodsReceiptServiceImpl)
    // -------------------------------------------------------------------------

    /**
     * Recomputes the PO's ORDERED / PARTIALLY_RECEIVED / RECEIVED status from its lines'
     * maintained received_qty_in_base (ADR-0011 D-4). Called at the end of each GR receive/void,
     * in the same TX. Only transitions between those three states — does not touch CLOSED/VOID.
     */
    void recomputePoStatus(PurchaseOrder po) {
        if (po.getStatus() == PurchaseOrderStatus.CLOSED
                || po.getStatus() == PurchaseOrderStatus.VOID
                || po.getStatus() == PurchaseOrderStatus.DRAFT) {
            return; // no-op for terminal / DRAFT states
        }
        List<PurchaseOrderLine> lineList = lines.findByPurchaseOrderIdOrderByLineNo(po.getId());
        if (lineList.isEmpty()) {
            return;
        }

        long totalLines    = lineList.size();
        long fullyReceived = lineList.stream()
                .filter(l -> l.getReceivedQtyInBase().compareTo(l.getOrderedQtyInBase()) >= 0)
                .count();
        long anyReceived   = lineList.stream()
                .filter(l -> l.getReceivedQtyInBase().compareTo(BigDecimal.ZERO) > 0)
                .count();

        PurchaseOrderStatus newStatus;
        if (fullyReceived == totalLines) {
            newStatus = PurchaseOrderStatus.RECEIVED;
        } else if (anyReceived > 0) {
            newStatus = PurchaseOrderStatus.PARTIALLY_RECEIVED;
        } else {
            newStatus = PurchaseOrderStatus.ORDERED;
        }
        po.setStatus(newStatus);
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private PurchaseOrderLine addLineInternal(PurchaseOrder po, AddPurchaseOrderLineRequest req) {
        assertPositiveQty(req.orderedQty());
        assertCostValid(req.unitCostAmount(), req.note());

        Product product = resolveProduct(po.getCompanyId(), req.productUid());
        UnitOfMeasure unit = resolveUnit(po.getCompanyId(), req.unitUid());

        BigDecimal qtyInBase  = computeQtyInBase(product, unit, req.orderedQty());
        BigDecimal lineTotal  = req.unitCostAmount().multiply(req.orderedQty());
        short      nextLineNo = (short) (lines.findMaxLineNo(po.getId()) + 1);

        PurchaseOrderLine line = new PurchaseOrderLine(
                po, nextLineNo,
                product.getId(), product.getCode(), product.getName(),
                unit.getId(), unit.getName(),
                req.orderedQty(), qtyInBase,
                req.unitCostAmount(), lineTotal, actorId());
        return lines.save(line);
    }

    private PurchaseOrder requireOrder(String uid) {
        return Lookups.orNotFound(orders.findByUid(uid), "PurchaseOrder", uid);
    }

    private PurchaseOrderLine requireLine(String lineUid, Long purchaseOrderId) {
        return lines.findByUidAndPurchaseOrderId(lineUid, purchaseOrderId)
                .orElseThrow(() -> NotFoundException.of("Purchase order line", lineUid));
    }

    private Long resolveCompanyId(String companyUid) {
        return companies.findByUid(companyUid)
                .map(c -> c.getId())
                .orElseThrow(() -> new NotFoundException("Company not found."));
    }

    private Supplier resolveSupplier(Long companyId, String supplierUid) {
        Supplier s = suppliers.findByCompanyIdAndUid(companyId, supplierUid)
                .orElseThrow(() -> new NotFoundException("Supplier not found."));
        if (s.getStatus() == MasterStatus.ARCHIVED) {
            throw new IllegalArgumentException(
                    "Supplier is archived and cannot be selected.");
        }
        return s;
    }

    /**
     * ADR-0041 D1 — resolves the PaymentTerms id for a PO: the request uid takes priority, else the
     * supplier's default {@code payment_terms_id}. Returns null when neither resolves.
     */
    private Long resolvePaymentTermsId(String paymentTermsUid, Supplier supplier) {
        if (paymentTermsUid != null && !paymentTermsUid.isBlank()) {
            return paymentTermsRepo.findByUid(paymentTermsUid)
                    .map(pt -> pt.getId())
                    .orElseThrow(() -> new NotFoundException("Payment terms not found."));
        }
        return supplier != null ? supplier.getPaymentTermsId() : null;
    }

    private Product resolveProduct(Long companyId, String productUid) {
        Product p = products.findByCompanyIdAndUid(companyId, productUid)
                .orElseThrow(() -> new NotFoundException(ERR_PRODUCT_NOT_FOUND));
        if (p.getStatus() == MasterStatus.ARCHIVED) {
            throw new IllegalArgumentException(
                    "Product is archived and cannot be ordered.");
        }
        return p;
    }

    private UnitOfMeasure resolveUnit(Long companyId, String unitUid) {
        return units.findByCompanyIdAndUid(companyId, unitUid)
                .orElseThrow(() -> new NotFoundException("Unit of measure not found."));
    }

    private BigDecimal computeQtyInBase(Product product, UnitOfMeasure unit, BigDecimal qty) {
        // Base unit: 1:1 conversion.
        if (unit.getId().equals(product.getBaseUnit().getId())) {
            return qty;
        }
        // Bulk-pack unit: find the configured factor.
        Optional<ProductBulkPack> pack = bulkPacks.findByProductId(product.getId()).stream()
                .filter(bp -> bp.getUnit().getId().equals(unit.getId()))
                .findFirst();
        if (pack.isPresent()) {
            return qty.multiply(pack.get().getFactorToBase());
        }
        // Unit is neither the base nor a configured pack — reject it.
        throw new IllegalStateException(
                unit.getName() + " is not a valid unit for " + product.getName()
                        + ". Use the product's base unit or a configured pack unit.");
    }

    private void assertDraft(PurchaseOrder po, String operation) {
        // BR-PURCH-05: only DRAFT POs are mutable
        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new IllegalStateException(
                    "Cannot " + operation + " a purchase order in " + po.getStatus()
                            + " status. Only draft purchase orders can be modified.");
        }
    }

    /**
     * B-01: refuses a change to what an approver is reviewing, or has approved.
     *
     * <p>Editing an APPROVED draft used to leave it APPROVED, so a buyer could get a small order
     * approved, then raise its quantities, prices, lines or supplier and place it unreviewed. The
     * approval cannot simply be reset for a fresh review: the approvals engine keeps exactly one
     * request per document ({@code uq_approval_request_document}) and refuses to reopen a resolved
     * one (BR-APR-08 — "create a new version of the document"), which is also why
     * {@link #submitForApproval} answers a closed request with "raise a new purchase order".
     * So once an order is in the approval chain, its supplier and lines are frozen; notes and the
     * expected date stay editable. Companies that do not use PO approval are unaffected.
     */
    private void assertNotUnderApproval(PurchaseOrder po) {
        PoApprovalStatus status = po.getApprovalStatus();
        if (po.getApprovalRequestUid() == null
                || (status != PoApprovalStatus.PENDING && status != PoApprovalStatus.APPROVED)) {
            return;
        }
        // Approval switched off since: placing no longer checks it, so an edit cannot bypass it.
        if (approvalGate.evaluate(po).requirement()
                == PoApprovalGate.ApprovalRequirement.DISABLED_COMPANY_WIDE) {
            return;
        }
        if (status == PoApprovalStatus.APPROVED) {
            throw new IllegalStateException(
                    "This purchase order has already been approved, so its supplier, lines, "
                            + "quantities and prices can no longer be changed. To order something "
                            + "different, raise a new purchase order and submit it for approval.");
        }
        throw new IllegalStateException(
                "This purchase order is waiting for approval, so its supplier, lines, quantities "
                        + "and prices cannot be changed while it is reviewed. To change it, have "
                        + "the request rejected or recall it, then raise a new purchase order.");
    }

    private static boolean sameAmount(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private void assertPositiveQty(BigDecimal qty) {
        // FR-PURCH-04: ordered quantity must be positive
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Ordered quantity must be greater than zero.");
        }
    }

    private void assertCostValid(BigDecimal cost, String note) {
        // OQ-PURCH-04 / ADR-0011 D-5: cost must be non-negative; zero cost requires a note
        if (cost == null || cost.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Unit cost must be zero or greater.");
        }
        if (cost.compareTo(BigDecimal.ZERO) == 0
                && (note == null || note.isBlank())) {
            throw new IllegalArgumentException(
                    "A note or reason is required when the unit cost is zero.");
        }
    }

    private void recomputeTotals(PurchaseOrder po) {
        List<PurchaseOrderLine> lineList = lines.findByPurchaseOrderIdOrderByLineNo(po.getId());
        totals.recompute(po, lineList);
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());
    }

    private PurchaseOrderDto toDto(PurchaseOrder po) {
        List<PurchaseOrderLineDto> lineDtos = lines.findByPurchaseOrderIdOrderByLineNo(po.getId())
                .stream().map(PurchaseOrderLineDto::from).toList();
        return PurchaseOrderDto.from(po, lineDtos);
    }

    /**
     * Reconciles {@code po.approval_status} against the approval engine's live state (ADR-0027 D-6,
     * APPROVALS-047 follow-up).
     *
     * <p>A decision made in the generic Approvals inbox is written only to the engine's own
     * {@code approval_request} row — never back onto the PO — so without this, a PENDING PO stays
     * PENDING forever regardless of what the approver decided (dead-end: the web UI can never place
     * it again). This is the lazy "poll on read" seam {@link PoApprovalGate#queryState} and
     * {@link PoApprovalGate#fromEngineStatus} were built for but never wired up to.
     *
     * <p>No-op when the PO isn't PENDING, has no {@code approvalRequestUid} yet, or when the engine
     * state can't be read — this must never fail a read or block placement on its own account; the
     * stored status is simply left untouched and re-checked on the next call.
     */
    private void reconcileApprovalStatus(PurchaseOrder po) {
        if (po.getApprovalStatus() != PoApprovalStatus.PENDING || po.getApprovalRequestUid() == null) {
            return;
        }

        Optional<ApprovalRequestDto> state;
        try {
            state = approvalGate.queryState(po.getUid(), po.getCompanyId());
        } catch (RuntimeException ex) {
            return; // engine unavailable — leave the stored status untouched
        }
        if (state.isEmpty()) {
            return; // not (yet) known to the engine — leave the stored status untouched
        }

        ApprovalRequestStatus engineStatus = state.get().status();
        if (engineStatus != ApprovalRequestStatus.APPROVED
                && engineStatus != ApprovalRequestStatus.REJECTED) {
            return; // still in flight (or a terminal state we don't mirror, e.g. RECALLED/CANCELLED)
        }

        PoApprovalStatus resolved = PoApprovalGate.fromEngineStatus(engineStatus);
        po.setApprovalStatus(resolved);
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(
                        resolved == PoApprovalStatus.APPROVED ? AuditActions.PO_APPROVE : AuditActions.PO_REJECT,
                        "purchase_orders", po.getId(), po.getUid())
                .detail(Map.of(
                        "action", "reconciled_from_approval_engine",
                        "engineStatus", engineStatus.name())));
    }

    /**
     * Copies a verdict the approvals engine already reached onto the PO's mirror column, without
     * the audit row {@link #reconcileApprovalStatus} writes — nothing was decided here, the mirror
     * is merely being brought back in line with the request row that was always the truth.
     */
    private void mirrorEngineStatus(PurchaseOrder po, ApprovalRequestStatus engineStatus) {
        PoApprovalStatus resolved = PoApprovalGate.fromEngineStatus(engineStatus);
        if (po.getApprovalStatus() == resolved) {
            return;
        }
        po.setApprovalStatus(resolved);
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());
    }

    /**
     * Refuses a decision on an order that nobody was asked to review (UAT wave 1, finding b).
     *
     * <p>The live system let {@code /approve} stamp APPROVED on an order with no approval request
     * behind it at all, which is worse than having no badge: it back-dates a review that never
     * happened and the audit trail then testifies to it. A decision is only meaningful while the
     * order is actually awaiting one.
     *
     * @param verb what the caller is trying to do, for the message ("approved" / "rejected")
     */
    private void assertAwaitingApprovalDecision(PurchaseOrder po, String verb) {
        PoApprovalStatus status = po.getApprovalStatus();
        if (status == PoApprovalStatus.PENDING) {
            return;
        }
        if (status == PoApprovalStatus.APPROVED) {
            throw new IllegalStateException("This purchase order has already been approved.");
        }
        if (status == PoApprovalStatus.REJECTED) {
            throw new IllegalStateException("This purchase order has already been rejected.");
        }
        // NOT_REQUIRED, or null on a row raised before the approval seam existed.
        throw new IllegalStateException(
                "This purchase order is not awaiting approval, so it cannot be " + verb
                        + ". It must be submitted for approval first.");
    }

    /**
     * Explains a "this order does not need approval" verdict truthfully (UAT wave 1, finding c).
     *
     * <p>The single message this replaces claimed the order was below a threshold even when
     * approval was switched off entirely and no threshold had ever been set — two managers read it
     * as proof that a ceiling existed and were satisfied. Whether orders are reviewed, and above
     * what value, is the owner's configuration decision; all this can do is report it accurately.
     */
    private String approvalNotRequiredMessage(PoApprovalGate.Decision decision) {
        return switch (decision.requirement()) {
            case DISABLED_COMPANY_WIDE -> "Purchase order approval is switched off for this company, "
                    + "so no purchase order is reviewed before it is placed. You can place this order "
                    + "directly. An administrator can switch approval on, and set the value above "
                    + "which orders must be approved, under Purchase Settings.";
            case BELOW_THRESHOLD -> "This purchase order is below " + formatThreshold(decision)
                    + ", the value this company requires approval above, so it does not need "
                    + "approval. You can place it directly.";
            case EXEMPT_DIRECT_RECEIPT -> "This order records goods that were received without a "
                    + "purchase order. It is reviewed after the event from the approvals inbox, "
                    + "so it cannot be submitted for approval here.";
            case REQUIRED -> "";   // unreachable: the caller only asks when approval is not required
        };
    }

    private String formatThreshold(PoApprovalGate.Decision decision) {
        BigDecimal amount = decision.thresholdAmount();
        if (amount == null) {
            return "the approval limit set for this company";
        }
        String formatted = amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
        return decision.thresholdCurrency() != null
                ? decision.thresholdCurrency() + " " + formatted
                : formatted;
    }

    private Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }

    private Long branchIdFromContext(RequestContext.Principal ctx) {
        Long branchId = ctx != null ? ctx.branchId() : null;
        if (branchId == null) {
            throw new IllegalStateException("No active branch in context.");
        }
        return branchId;
    }

    // -------------------------------------------------------------------------
    // procurement-depth: approval fallback + createFromQuote (ADR-0027 D-3/D-6)
    // -------------------------------------------------------------------------

    /** The order's request in the approvals inbox; empty for an order that never had one. */
    private Optional<ApprovalRequestDto> openRequest(PurchaseOrder po) {
        Optional<ApprovalRequestDto> request = approvalGate.queryState(po.getUid(), po.getCompanyId());
        if (request.isPresent() && request.get().status().isWithdrawn()) {
            throw new IllegalStateException("The request to approve this purchase order was withdrawn. "
                    + "Raise a new purchase order and submit it for approval.");
        }
        return request;
    }

    @Override
    public PurchaseOrderDto approvePo(String uid, ApprovePoRequest req) {
        PurchaseOrder po = requireOrder(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());

        // A decision may already have been taken in the Approvals inbox, which writes only to the
        // engine's own request row — reconcile before judging, or a stale mirror lets the same
        // order be decided twice.
        reconcileApprovalStatus(po);
        assertAwaitingApprovalDecision(po, "approved");
        Optional<ApprovalRequestDto> request = openRequest(po);
        MakerChecker.requireSomeoneElse(RequestContext.get(),
                MakerChecker.isMe(RequestContext.get(),
                        request.map(ApprovalRequestDto::submittedBy).orElse(po.getCreatedBy())),
                "Someone else must approve this purchase order. You sent it for approval, so a second"
                        + " person has to check it.",
                audit, "purchase_orders", po.getId(), po.getUid(), "PO_APPROVE_OWN");
        if (request.isPresent()) {
            approvalGate.settle(po, DecisionAction.APPROVE, null);
        }

        po.setApprovalStatus(PoApprovalStatus.APPROVED);
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.PO_APPROVE, "purchase_orders",
                po.getId(), po.getUid())
                .detail(Map.of("orderNumber", po.getOrderNumber() != null ? po.getOrderNumber() : "(DRAFT)")));
        return toDto(po);
    }

    @Override
    public PurchaseOrderDto rejectPo(String uid, ApprovePoRequest req) {
        PurchaseOrder po = requireOrder(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());

        // Same gate as approve, for the same reason: a REJECTED badge on an order nobody was ever
        // asked to review is as false a record as an APPROVED one.
        reconcileApprovalStatus(po);
        assertAwaitingApprovalDecision(po, "rejected");

        String reason = req.reason();
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Rejection reason is required.");
        }
        if (openRequest(po).isPresent()) {
            approvalGate.settle(po, DecisionAction.REJECT, reason);
        }
        po.setApprovalStatus(PoApprovalStatus.REJECTED);
        po.setVoidReason(reason);   // reuse void_reason for the rejection note
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.PO_REJECT, "purchase_orders",
                po.getId(), po.getUid())
                .detail(Map.of("reason", reason)));
        return toDto(po);
    }

    /**
     * {@inheritDoc}
     *
     * <p><b>Idempotent, and decided from the engine — not from the mirror column.</b>
     * {@code purchase_orders.approval_status} is a copy the approvals engine never writes to, so
     * judging "already submitted?" from it answered the very same situation with 409 for one user
     * and 200 for another (UAT wave 1): whoever's copy happened to be stale fell through to the
     * engine, whose own contract is idempotent per document and quietly returned the existing
     * request. Reading the engine first makes the answer depend only on the facts, and re-pressing
     * Submit on an order that is already awaiting a decision now succeeds — the caller's intent is
     * already satisfied and nothing is created twice. This mirrors
     * {@code SalesOrderServiceImpl#submitForApproval} exactly.
     */
    @Override
    public PurchaseOrderDto submitForApproval(String uid) {
        PurchaseOrder po = requireOrder(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());
        assertDraft(po, "submit for approval");

        // State before policy: an order that is already in the approval chain must be told so,
        // whatever the settings say today (they may have been changed after it was submitted).
        Optional<ApprovalRequestDto> existing = approvalGate.queryState(po.getUid(), po.getCompanyId());
        if (existing.isPresent()) {
            ApprovalRequestStatus engineStatus = existing.get().status();
            if (!engineStatus.isTerminal()) {
                // Already awaiting a decision — no second request, no scolding the user.
                mirrorEngineStatus(po, engineStatus);
                return toDto(po);
            }
            if (engineStatus == ApprovalRequestStatus.APPROVED) {
                throw new IllegalStateException("This purchase order has already been approved.");
            }
            throw new IllegalStateException(
                    "The approval for this purchase order is closed and cannot be reopened. "
                            + "Raise a new purchase order to submit it for approval again.");
        }

        PoApprovalGate.Decision decision = approvalGate.evaluate(po);
        if (!decision.required()) {
            throw new IllegalStateException(approvalNotRequiredMessage(decision));
        }

        // Resolve branch uid for the engine's policy lookup
        String branchUid = branches.findById(po.getBranchId())
                .map(Branch::getUid)
                .orElseThrow(() -> new NotFoundException("Branch not found."));

        approvalGate.submit(po, branchUid);   // sets approval_status + approval_request_uid on po
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.PO_APPROVE, "purchase_orders",
                        po.getId(), po.getUid())
                .detail(Map.of("action", "submitted_for_approval",
                        "approvalRequestUid", po.getApprovalRequestUid() != null
                                ? po.getApprovalRequestUid() : "")));
        return toDto(po);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Runs inside the direct receipt's transaction, immediately after the goods have been
     * received, so the ratification request and the stock movement are committed together — the
     * spend can never land on the books without the review that covers it also existing.
     */
    @Override
    public PurchaseOrderDto requestDirectReceiptRatification(String uid) {
        PurchaseOrder po = requireOrder(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), po.getCompanyId());

        if (po.getOrigin() != PurchaseOrderOrigin.DIRECT_RECEIPT) {
            // Internal invariant, not a user path: the ratification flow is exclusively for the
            // orders synthesised by DirectGoodsReceiptService. A buyer's PO goes through
            // submitForApproval() BEFORE placement, which is the preventive control.
            throw new IllegalStateException("This order cannot be ratified.");
        }
        if (po.getApprovalRequestUid() != null) {
            return toDto(po);   // already raised — idempotent
        }

        // Company-scoped finder, not a bare findById: the branch is resolved WITHIN the company of
        // the already-loaded order, so a branch id belonging to another tenant can never resolve
        // (TenantScopingRulesTest — confused-deputy guard).
        String branchUid = branches.findByIdAndCompany_Id(po.getBranchId(), po.getCompanyId())
                .map(Branch::getUid)
                .orElseThrow(() -> new NotFoundException("Branch not found."));

        approvalGate.submitRatification(po, branchUid);   // sets approval_status + request uid
        po.setUpdatedAt(Instant.now());
        po.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.PO_APPROVE, "purchase_orders",
                        po.getId(), po.getUid())
                .detail(Map.of("action", "ratification_requested",
                        "origin", PurchaseOrderOrigin.DIRECT_RECEIPT.name(),
                        "approvalRequestUid", po.getApprovalRequestUid() != null
                                ? po.getApprovalRequestUid() : "")));
        return toDto(po);
    }

    @Override
    public PurchaseOrderDto createFromQuote(String quoteUid) {
        RequestContext.Principal ctx = RequestContext.get();

        SupplierQuote quote = quotes.findByUid(quoteUid)
                .orElseThrow(() -> new NotFoundException("Supplier quote not found."));
        scopeGuard.assertCanActIn(ctx, quote.getCompanyId());

        Supplier supplier = suppliers.findById(quote.getSupplierId())
                .orElseThrow(() -> new NotFoundException("Supplier not found for this quote."));

        Long branchId = branchIdFromContext(ctx);

        PurchaseOrder po = new PurchaseOrder(
                quote.getCompanyId(), branchId,
                supplier.getId(), supplier.getCode(), supplier.getDisplayName(),
                CurrencyCode.value(quote.getCurrency()), actorId());
        po.setSourceQuoteUid(quote.getUid());
        PurchaseOrder saved = orders.save(po);

        // Copy quote lines → PO lines at quoted prices
        List<SupplierQuoteLine> qlines = quoteLines.findBySupplierQuoteIdOrderByLineNo(quote.getId());
        for (SupplierQuoteLine ql : qlines) {
            Product product = products.findById(ql.getProductId())
                    .orElseThrow(() -> new NotFoundException(ERR_PRODUCT_NOT_FOUND));
            UnitOfMeasure unit = units.findById(ql.getUnitId())
                    .orElseThrow(() -> new NotFoundException(ERR_UNIT_NOT_FOUND));
            BigDecimal qtyInBase = computeQtyInBase(product, unit, ql.getQuotedQty());
            BigDecimal lineTotal = ql.getUnitPriceAmount().multiply(ql.getQuotedQty());
            short lineNo = (short) (lines.findMaxLineNo(saved.getId()) + 1);

            PurchaseOrderLine line = new PurchaseOrderLine(
                    saved, lineNo,
                    product.getId(), product.getCode(), product.getName(),
                    unit.getId(), unit.getName(),
                    ql.getQuotedQty(), qtyInBase,
                    ql.getUnitPriceAmount(), lineTotal, actorId());
            lines.save(line);
        }
        recomputeTotals(saved);

        audit.record(AuditEvent.of(AuditActions.PURCHASE_ORDER_CREATE, "purchase_orders",
                        saved.getId(), saved.getUid())
                .detail(Map.of("sourceQuoteUid", quoteUid, "currency", quote.getCurrency())));
        return toDto(saved);
    }

    // -------------------------------------------------------------------------
    // D-3: requisition Convert → PO (mirrors createFromQuote)
    // -------------------------------------------------------------------------

    @Override
    public PurchaseOrderDto createFromRequisition(String requisitionUid, String supplierUid,
                                                   String currency) {
        RequestContext.Principal ctx = RequestContext.get();

        PurchaseRequisition requisition = requisitions.findByUid(requisitionUid)
                .orElseThrow(() -> new NotFoundException("Purchase requisition not found."));
        scopeGuard.assertCanActIn(ctx, requisition.getCompanyId());

        // Supplier is NOT on the requisition — supplied by the caller (Convert request);
        // company-scoped resolution rejects ARCHIVED, same as the manual-create path.
        Supplier supplier = resolveSupplier(requisition.getCompanyId(), supplierUid);

        String resolvedCurrency = resolveCurrencyForConversion(requisition.getCompanyId(), currency);

        PurchaseOrder po = new PurchaseOrder(
                requisition.getCompanyId(), requisition.getBranchId(),
                supplier.getId(), supplier.getCode(), supplier.getDisplayName(),
                resolvedCurrency, actorId());
        po.setSourceRequisitionUid(requisition.getUid());
        PurchaseOrder saved = orders.save(po);

        // Copy requisition lines → PO lines (requestedQty → orderedQty, estimatedUnitCost → unitCost)
        List<PurchaseRequisitionLine> reqLines =
                requisitionLines.findByPurchaseRequisitionIdOrderByLineNo(requisition.getId());
        for (PurchaseRequisitionLine rl : reqLines) {
            // SECURITY: company-scoped resolution — never a bare findById (F15/TenantScopingRulesTest).
            Product product = products.findByCompanyIdAndId(requisition.getCompanyId(), rl.getProductId())
                    .orElseThrow(() -> new NotFoundException(ERR_PRODUCT_NOT_FOUND));
            UnitOfMeasure unit = units.findByCompanyIdAndId(requisition.getCompanyId(), rl.getUnitId())
                    .orElseThrow(() -> new NotFoundException(ERR_UNIT_NOT_FOUND));

            // null estimatedUnitCost → ZERO + an auto-note, satisfying assertCostValid's
            // zero-cost-needs-note rule (the note itself is not persisted — see AddPurchaseOrderLineRequest).
            BigDecimal unitCost = rl.getEstimatedUnitCost() != null
                    ? rl.getEstimatedUnitCost() : BigDecimal.ZERO;
            String costNote = rl.getEstimatedUnitCost() != null
                    ? null
                    : "Estimated cost not provided on the requisition line; defaulted to zero at conversion.";
            assertCostValid(unitCost, costNote);

            BigDecimal qtyInBase = computeQtyInBase(product, unit, rl.getRequestedQty());
            BigDecimal lineTotal = unitCost.multiply(rl.getRequestedQty());
            short lineNo = (short) (lines.findMaxLineNo(saved.getId()) + 1);

            PurchaseOrderLine line = new PurchaseOrderLine(
                    saved, lineNo,
                    product.getId(), product.getCode(), product.getName(),
                    unit.getId(), unit.getName(),
                    rl.getRequestedQty(), qtyInBase,
                    unitCost, lineTotal, actorId());
            PurchaseOrderLine savedLine = lines.save(line);

            // P2 traceability: link the requisition line to the PO line it produced.
            rl.setConvertedToPoLineUid(savedLine.getUid());
            rl.setUpdatedAt(Instant.now());
            rl.setUpdatedBy(actorId());
            requisitionLines.save(rl);
        }
        recomputeTotals(saved);

        audit.record(AuditEvent.of(AuditActions.PURCHASE_ORDER_CREATE, "purchase_orders",
                        saved.getId(), saved.getUid())
                .detail(Map.of("sourceRequisitionUid", requisitionUid, "currency", resolvedCurrency)));
        return toDto(saved);
    }

    /** Requested currency if present, else the company's base currency (D-3). */
    private String resolveCurrencyForConversion(Long companyId, String requestedCurrency) {
        if (requestedCurrency != null && !requestedCurrency.isBlank()) {
            return requestedCurrency;
        }
        return companies.findScopedById(companyId)
                .map(Company::getBaseCurrency)
                .orElse("TZS");
    }
}
