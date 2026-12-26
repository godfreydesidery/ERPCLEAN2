package com.erp.modules.stock.service;

import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.stock.domain.dto.CreateStockTransferRequest;
import com.erp.modules.stock.domain.dto.ProductBatches;
import com.erp.modules.stock.domain.dto.StockTransferDto;
import com.erp.modules.stock.domain.dto.StockTransferLineDto;
import com.erp.modules.stock.domain.dto.TransferDispatchedPayload;
import com.erp.modules.stock.domain.dto.TransferReceivedPayload;
import com.erp.modules.stock.domain.dto.TransferSerialsRequest;
import com.erp.platform.common.domain.SerialNumbers;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.entity.StockTransfer;
import com.erp.modules.stock.domain.entity.StockTransferLine;
import com.erp.modules.stock.domain.entity.StockTransferLineSerial;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.domain.enums.StockTransferMode;
import com.erp.modules.stock.domain.enums.StockTransferStatus;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.modules.stock.repository.StockTransferLineRepository;
import com.erp.modules.stock.repository.StockTransferLineSerialRepository;
import com.erp.modules.stock.repository.StockTransferRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inter-location transfer service (ADR-0028 D-5).
 *
 * <p>Value-preserving (D-2 single avg → net-zero on 1300 → no GL).
 * INSTANT: both movements in the same TX.
 * IN_TRANSIT: dispatch publishes outbox event → handler posts TRANSFER_OUT; receive similarly.
 */
@Service
@Transactional
public class StockTransferServiceImpl implements StockTransferService {

    private static final int SCALE = 4;
    private static final RoundingMode RM = RoundingMode.HALF_UP;
    private static final String BASE_CURRENCY = "TZS";

    private final StockTransferRepository      transfers;
    private final StockTransferLineRepository  transferLines;
    private final StockOnHandRepository        onHands;
    private final StockPostingService          posting;
    private final InventoryValuationService    valuation;
    private final ProductService               productService;
    private final LocationResolver             locationResolver;
    private final WarehouseNumberGenerator     numberGenerator;
    private final OutboxPublisher              outbox;
    private final ScopeGuard                   scopeGuard;
    private final AuditService                 audit;
    private final BranchRepository             branches;
    private final StockLocationRepository      locations;
    /** ADR-0078: which IMEI / serial numbers travel, and where they are now. */
    private final StockTransferLineSerialRepository lineSerials;
    private final StockSerialService           serialService;
    private final BatchStockService            batchStock;

    public StockTransferServiceImpl(StockTransferRepository transfers,
                                     StockTransferLineRepository transferLines,
                                     StockOnHandRepository onHands,
                                     StockPostingService posting,
                                     InventoryValuationService valuation,
                                     ProductService productService,
                                     LocationResolver locationResolver,
                                     WarehouseNumberGenerator numberGenerator,
                                     OutboxPublisher outbox,
                                     ScopeGuard scopeGuard,
                                     AuditService audit,
                                     BranchRepository branches,
                                     StockLocationRepository locations,
                                     StockTransferLineSerialRepository lineSerials,
                                     StockSerialService serialService,
                                     BatchStockService batchStock) {
        this.batchStock       = batchStock;
        this.lineSerials      = lineSerials;
        this.serialService    = serialService;
        this.transfers        = transfers;
        this.transferLines    = transferLines;
        this.onHands          = onHands;
        this.posting          = posting;
        this.valuation        = valuation;
        this.productService   = productService;
        this.locationResolver = locationResolver;
        this.numberGenerator  = numberGenerator;
        this.outbox           = outbox;
        this.scopeGuard       = scopeGuard;
        this.audit            = audit;
        this.branches         = branches;
        this.locations        = locations;
    }

    @Override
    public StockTransferDto create(CreateStockTransferRequest request) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, principal.companyId());

        StockLocation srcLoc = locationResolver.resolveLocation(
                request.sourceLocationUid(), principal.companyId());
        StockLocation dstLoc = locationResolver.resolveLocation(
                request.destLocationUid(), principal.companyId());

        if (srcLoc.getId().equals(dstLoc.getId())) {
            throw new IllegalArgumentException("Source and destination locations must be different.");
        }
        // STK-23: the in-transit location is filled and emptied only by dispatch and receive.
        // Moving stock into or out of it by hand corrupts every transfer still on the road.
        if (locationResolver.isInTransitLocation(srcLoc) || locationResolver.isInTransitLocation(dstLoc)) {
            throw new IllegalArgumentException(
                    "The in-transit location can't be chosen on a transfer. Pick a store or warehouse.");
        }

        // STK-26: validate every line BEFORE a number is consumed or anything is saved. A service
        // (non-stock) item would create phantom on-hand rows; the same product on two lines is
        // almost always a typo and makes the printed note and the receipt hard to check.
        java.util.Set<String> seen = new java.util.HashSet<>();
        java.util.Set<String> withoutLot = new java.util.HashSet<>();
        java.util.Set<String> lotted = new java.util.HashSet<>();
        for (CreateStockTransferRequest.LineRequest lineReq : request.lines()) {
            ProductDto p = productService.getByUid(lineReq.productUid());
            if (!p.stockable()) {
                throw new IllegalArgumentException(
                        p.name() + " is not a stock item, so it can't be transferred.");
            }
            // One product may take two lines only to send two named batches (ADR-0083).
            String lot = lotOf(lineReq.lotNumber());
            if (lot != null && !p.lotTracked()) {
                throw new IllegalArgumentException(
                        p.name() + " is not tracked by batch. Remove the batch number.");
            }
            boolean repeated = lot == null ? !withoutLot.add(p.uid()) || lotted.contains(p.uid())
                    : !seen.add(p.uid() + '\n' + lot) || withoutLot.contains(p.uid());
            if (lot != null) {
                lotted.add(p.uid());
            }
            if (repeated) {
                throw new IllegalArgumentException(
                        p.name() + " appears on more than one line. Combine them into one line.");
            }
        }

        String number = numberGenerator.nextTransfer(principal.companyId());
        String mode   = request.transferMode() != null ? request.transferMode().toUpperCase() : "IN_TRANSIT";

        StockTransfer transfer = new StockTransfer(
                principal.companyId(), number, mode,
                srcLoc.getBranchId(), srcLoc.getId(),
                dstLoc.getBranchId(), dstLoc.getId(),
                request.transferDate(), request.notes(), principal.userId());
        transfers.save(transfer);

        short lineNo = 0;
        for (CreateStockTransferRequest.LineRequest lineReq : request.lines()) {
            lineNo++;
            ProductDto product = productService.getByUid(lineReq.productUid());

            // Kilimanjaro 2026-09-12 #5. Both of these were left null at create, and nothing has
            // ever written them since (the columns are updatable=false). The consequence reached
            // the storekeeper: the Unit column on the transfer and on its printed document was
            // permanently blank, and the Value column rendered a confident 0.00 — telling whoever
            // read it that the goods being moved were worth nothing.
            //
            // unitId stays null on purpose. It is not display state: it is carried into the
            // dispatch payload and onto the stock movement, whose quantity is qtyTransferredBase.
            // Naming the PACK unit there while the quantity is in base units would describe the
            // movement wrongly, and ProductDto exposes no numeric id for the base unit (ids are
            // internal, uids cross). The NAME is what the document shows, and that is what is
            // stored. (Kilimanjaro 2026-09-13.)
            Uom uom = resolveUnit(product, lineReq.unitUid());
            BigDecimal qtyBase = lineReq.qty().multiply(uom.factorToBase());

            // Value is the cost of what actually moves, so it is priced off the BASE quantity:
            // avg_cost is held per base unit, and multiplying it by "2 cartons" instead of the
            // 24 pieces those cartons contain would understate the line twelvefold.
            BigDecimal avgCost = resolveAvgCost(principal.companyId(), product.id());
            BigDecimal lineValue = avgCost != null
                    ? avgCost.multiply(qtyBase).setScale(SCALE, RM)
                    : null;   // never costed — null, not zero (the same rule as every other screen)

            StockTransferLine line = new StockTransferLine(
                    transfer.getId(), principal.companyId(), lineNo,
                    product.id(), product.code(), product.name(),
                    null, uom.name(),
                    lineReq.qty(), qtyBase,
                    lineValue, BASE_CURRENCY, principal.userId());
            // V116: the user's own figure, per ONE of the line's unit. Reference only — stored and
            // printed, never read by dispatch/receive/completeInstant, which keep pricing off the
            // company moving average (ADR-0028 D-2/D-5). Same 4 dp HALF_UP as every amount here.
            if (lineReq.enteredUnitCost() != null) {
                line.setEnteredUnitCost(lineReq.enteredUnitCost().setScale(SCALE, RM));
            }
            line.setLotNumber(lotOf(lineReq.lotNumber()));
            transferLines.save(line);
        }

        audit.record(AuditEvent.of(AuditActions.STOCK_TRANSFER_CREATE, "stock_transfers",
                        transfer.getId(), transfer.getUid())
                .detail(Map.of("number", number, "mode", mode)));

        return toDto(transfer, transferLines.findByStockTransferIdOrderByLineNoAsc(transfer.getId()));
    }

    @Override
    public StockTransferDto completeInstant(String transferUid) {
        return completeInstant(transferUid, null);
    }

    @Override
    public StockTransferDto completeInstant(String transferUid, TransferSerialsRequest serials) {
        RequestContext.Principal principal = RequestContext.get();
        StockTransfer transfer = findAndAssertScope(transferUid, principal);

        if (transfer.getStatus() != StockTransferStatus.DRAFT) {
            throw new IllegalStateException("This transfer is not in DRAFT status.");
        }
        if (transfer.getTransferMode() != StockTransferMode.INSTANT) {
            throw new IllegalStateException("This transfer is not an INSTANT transfer.");
        }
        // STK-05: an instant transfer is the source branch sending its own stock.
        assertActingFromBranch(principal, transfer.getSourceBranchId(), "complete");

        List<StockTransferLine> lines = transferLines
                .findByStockTransferIdOrderByLineNoAsc(transfer.getId());

        // --- Guard: on-hand / allowNegative check at source before any movement ---
        // allowNegative is a location-level flag (ADR-0028 D-7).
        // The source location was validated on create; look up the flag by PK (scope already trusted).
        boolean srcAllowNegative = locationResolver.isAllowNegative(transfer.getSourceLocationId());

        for (StockTransferLine line : lines) {
            if (!srcAllowNegative) {
                StockOnHand srcSoh = onHands.findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        principal.companyId(), transfer.getSourceBranchId(),
                        transfer.getSourceLocationId(), line.getProductId())
                        .orElse(null);
                BigDecimal available = srcSoh != null ? srcSoh.availableQty() : BigDecimal.ZERO;
                if (available.compareTo(line.getQtyTransferredBase()) < 0) {
                    throw new ConflictException(
                            "Insufficient stock at source location: available="
                            + available.toPlainString()
                            + ", requested=" + line.getQtyTransferredBase().toPlainString()
                            + ". The source location does not allow negative stock.");
                }
            }
        }

        assertBatchesInStock(transfer, lines);
        Instant now = Instant.now();

        for (StockTransferLine line : lines) {
            BigDecimal avgCost = resolveAvgCost(
                    principal.companyId(), line.getProductId());
            BigDecimal value = avgCost != null
                    ? avgCost.multiply(line.getQtyTransferredBase()).setScale(SCALE, RM)
                    : BigDecimal.ZERO;

            // TRANSFER_OUT at source
            posting.post(principal.companyId(), transfer.getSourceBranchId(),
                    transfer.getSourceLocationId(), line.getProductId(),
                    line.getQtyTransferredBase().negate(), MovementType.TRANSFER_OUT,
                    null, "STOCK_TRANSFER", transfer.getUid(),
                    null, null, now, principal.userId(),
                    avgCost, value.negate());

            // TRANSFER_IN at dest
            posting.post(principal.companyId(), transfer.getDestBranchId(),
                    transfer.getDestLocationId(), line.getProductId(),
                    line.getQtyTransferredBase(), MovementType.TRANSFER_IN,
                    null, "STOCK_TRANSFER", transfer.getUid(),
                    null, null, now, principal.userId(),
                    avgCost, value);

            // Move on_hand_value with the units so valuation stays correct (issue #12).
            valuation.transferCost(
                    principal.companyId(),
                    transfer.getSourceBranchId(), transfer.getSourceLocationId(),
                    transfer.getDestBranchId(),   transfer.getDestLocationId(),
                    line.getProductId(), line.getQtyTransferredBase());
        }

        moveTrackedUnits(transfer, lines, serials, transfer.getDestBranchId(),
                transfer.getDestLocationId(), now, principal.userId());

        transfer.complete(principal.userId());
        transfers.save(transfer);

        audit.record(AuditEvent.of(AuditActions.STOCK_TRANSFER_COMPLETE, "stock_transfers",
                transfer.getId(), transfer.getUid()).detail(Map.of()));
        return toDto(transfer, lines);
    }

    @Override
    public StockTransferDto dispatch(String transferUid) {
        return dispatch(transferUid, null);
    }

    @Override
    public StockTransferDto dispatch(String transferUid, TransferSerialsRequest serials) {
        RequestContext.Principal principal = RequestContext.get();
        StockTransfer transfer = findAndAssertScope(transferUid, principal);

        if (transfer.getStatus() != StockTransferStatus.DRAFT) {
            throw new IllegalStateException("This transfer is not in DRAFT status.");
        }
        if (transfer.getTransferMode() != StockTransferMode.IN_TRANSIT) {
            throw new IllegalStateException("This transfer is not an IN_TRANSIT transfer.");
        }
        // STK-05 (owner ruling 2026-10-10): only the source branch dispatches its own stock.
        assertActingFromBranch(principal, transfer.getSourceBranchId(), "dispatch");

        List<StockTransferLine> lines = transferLines
                .findByStockTransferIdOrderByLineNoAsc(transfer.getId());

        // --- Guard: on-hand / allowNegative check at source before dispatch ---
        boolean srcAllowNegative = locationResolver.isAllowNegative(transfer.getSourceLocationId());
        if (!srcAllowNegative) {
            for (StockTransferLine line : lines) {
                StockOnHand srcSoh = onHands.findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        principal.companyId(), transfer.getSourceBranchId(),
                        transfer.getSourceLocationId(), line.getProductId())
                        .orElse(null);
                BigDecimal available = srcSoh != null ? srcSoh.availableQty() : BigDecimal.ZERO;
                if (available.compareTo(line.getQtyTransferredBase()) < 0) {
                    throw new ConflictException(
                            "Insufficient stock at source location: available="
                            + available.toPlainString()
                            + ", requested=" + line.getQtyTransferredBase().toPlainString()
                            + ". The source location does not allow negative stock.");
                }
            }
        }

        assertBatchesInStock(transfer, lines);

        Long inTransitLocId = locationResolver.inTransitLocationId(
                principal.companyId(), transfer.getDestBranchId());

        // ADR-0078: the named units leave the sending branch now, in this transaction, so it can no
        // longer sell them; quantity and value follow through the outbox as before.
        moveTrackedUnits(transfer, lines, serials, transfer.getDestBranchId(), inTransitLocId, null,
                principal.userId());

        transfer.dispatch(principal.userId());
        transfers.save(transfer);

        // Build payload for the outbox event — capture avg cost at dispatch time so the
        // handler can move cost value atomically with the qty movement.
        List<TransferDispatchedPayload.LineItem> lineItems = lines.stream()
                .map(l -> {
                    BigDecimal avg = resolveAvgCost(principal.companyId(), l.getProductId());
                    BigDecimal val = avg != null
                            ? avg.multiply(l.getQtyTransferredBase()).setScale(SCALE, RM)
                            : BigDecimal.ZERO;
                    return new TransferDispatchedPayload.LineItem(
                            l.getProductId(), null, l.getUnitId(),
                            l.getQtyTransferredBase(), avg, val);
                }).toList();

        TransferDispatchedPayload payload = new TransferDispatchedPayload(
                transfer.getUid(), principal.companyId(),
                transfer.getSourceBranchId(), transfer.getSourceLocationId(),
                inTransitLocId, transfer.getDispatchedAt(), lineItems);

        outbox.publish(DomainEventType.STOCK_TRANSFER_DISPATCHED,
                DomainEventType.AGG_STOCK_TRANSFER,
                transfer.getId(), transfer.getUid(),
                principal.companyId(), transfer.getSourceBranchId(),
                payload);

        audit.record(AuditEvent.of(AuditActions.STOCK_TRANSFER_DISPATCH, "stock_transfers",
                transfer.getId(), transfer.getUid()).detail(Map.of()));
        return toDto(transfer, lines);
    }

    @Override
    public StockTransferDto receive(String transferUid) {
        RequestContext.Principal principal = RequestContext.get();
        StockTransfer transfer = findAndAssertScope(transferUid, principal);

        if (transfer.getStatus() != StockTransferStatus.DISPATCHED) {
            throw new IllegalStateException("This transfer is not in DISPATCHED status.");
        }
        // STK-05 (owner ruling 2026-10-10): receipt is the destination branch confirming the goods
        // arrived. A sender who could also "receive" made that confirmation prove nothing.
        assertActingFromBranch(principal, transfer.getDestBranchId(), "receive");

        transfer.receive(principal.userId());
        transfers.save(transfer);

        List<StockTransferLine> lines = transferLines
                .findByStockTransferIdOrderByLineNoAsc(transfer.getId());
        List<TransferDispatchedPayload.LineItem> lineItems = lines.stream()
                .map(l -> {
                    BigDecimal avg = resolveAvgCost(principal.companyId(), l.getProductId());
                    BigDecimal val = avg != null
                            ? avg.multiply(l.getQtyTransferredBase()).setScale(SCALE, RM)
                            : BigDecimal.ZERO;
                    return new TransferDispatchedPayload.LineItem(
                            l.getProductId(), null, l.getUnitId(),
                            l.getQtyTransferredBase(), avg, val);
                }).toList();

        Long inTransitLocId = locationResolver.inTransitLocationId(
                principal.companyId(), transfer.getDestBranchId());

        receiveTrackedUnits(transfer, lines, inTransitLocId, principal.userId());

        TransferReceivedPayload payload = new TransferReceivedPayload(
                transfer.getUid(), principal.companyId(),
                transfer.getDestBranchId(), transfer.getDestLocationId(),
                inTransitLocId, transfer.getReceivedAt(), lineItems);

        outbox.publish(DomainEventType.STOCK_TRANSFER_RECEIVED,
                DomainEventType.AGG_STOCK_TRANSFER,
                transfer.getId(), transfer.getUid(),
                principal.companyId(), transfer.getDestBranchId(),
                payload);

        audit.record(AuditEvent.of(AuditActions.STOCK_TRANSFER_RECEIVE, "stock_transfers",
                transfer.getId(), transfer.getUid()).detail(Map.of()));
        return toDto(transfer, lines);
    }

    @Override
    public StockTransferDto cancel(String transferUid) {
        RequestContext.Principal principal = RequestContext.get();
        StockTransfer transfer = findAndAssertScope(transferUid, principal);

        if (transfer.getStatus() != StockTransferStatus.DRAFT) {
            throw new IllegalStateException("Only DRAFT transfers can be cancelled.");
        }
        transfer.cancel(principal.userId());
        transfers.save(transfer);

        audit.record(AuditEvent.of(AuditActions.STOCK_TRANSFER_CANCEL, "stock_transfers",
                transfer.getId(), transfer.getUid()).detail(Map.of()));
        return toDto(transfer, transferLines.findByStockTransferIdOrderByLineNoAsc(transfer.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public StockTransferDto getByUid(String transferUid) {
        RequestContext.Principal principal = RequestContext.get();
        StockTransfer transfer = findAndAssertScope(transferUid, principal);
        return toDto(transfer, transferLines.findByStockTransferIdOrderByLineNoAsc(transfer.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<StockTransferDto> list(Pageable pageable) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, principal.companyId());
        return transfers.findByCompanyId(principal.companyId(), pageable)
                .map(t -> toDto(t, List.of()));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<StockTransferDto> list(String status, String direction, java.time.LocalDate fromDate,
                                       java.time.LocalDate toDate, String q, Pageable pageable) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, principal.companyId());

        StockTransferStatus st = null;
        if (status != null && !status.isBlank()) {
            try {
                st = StockTransferStatus.valueOf(status.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Unknown transfer status filter.");
            }
        }
        Long branchId = principal.branchId();
        String dir = direction == null ? "" : direction.trim().toUpperCase(java.util.Locale.ROOT);
        Long dest   = "INCOMING".equals(dir) ? branchId : null;
        Long source = "OUTGOING".equals(dir) ? branchId : null;
        Long any    = "BRANCH".equals(dir)   ? branchId : null;
        String numberLike = q == null || q.isBlank()
                ? null
                : "%" + q.trim().toLowerCase(java.util.Locale.ROOT)
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return transfers.search(principal.companyId(), st, dest, source, any,
                        fromDate, toDate, numberLike, pageable)
                .map(t -> toDto(t, List.of()));
    }

    // -------------------------------------------------------------------------
    // Tracked units (ADR-0078)
    // -------------------------------------------------------------------------

    /**
     * Moves the units named for each line of a serial-tracked product out of the source location and
     * records them on the line. A tracked line needs exactly one number per unit; numbers on any
     * other line are refused rather than silently dropped. A transfer of untracked items only does
     * nothing here.
     *
     * @param receivedAt null when the units stay in transit (dispatch); the time for an instant one
     */
    private void moveTrackedUnits(StockTransfer transfer, List<StockTransferLine> lines,
                                  TransferSerialsRequest request, Long toBranchId,
                                  Long toLocationId, Instant receivedAt, Long actorId) {
        for (StockTransferLine line : lines) {
            List<String> numbers = request == null ? List.of()
                    : SerialNumbers.clean(request.forLine(line.getUid()));
            if (!isSerialTracked(line.getProductId())) {
                if (!numbers.isEmpty()) {
                    throw new IllegalArgumentException(line.getProductName()
                            + " is not tracked by IMEI / serial number. Remove the numbers.");
                }
                continue;
            }
            SerialNumbers.requireOnePerUnit(line.getProductName(), line.getQtyTransferredBase(),
                    numbers);
            serialService.moveUnits(transfer.getCompanyId(), line.getProductId(),
                    line.getProductName(), numbers, transfer.getSourceLocationId(), toBranchId,
                    toLocationId, actorId);
            for (String number : numbers) {
                StockTransferLineSerial unit = new StockTransferLineSerial(
                        transfer.getCompanyId(), line.getId(), number, actorId);
                if (receivedAt != null) {
                    unit.markReceived(receivedAt, actorId);
                }
                lineSerials.save(unit);
            }
        }
    }

    /** The units on the road arrive at the destination; lines sent without numbers have none. */
    private void receiveTrackedUnits(StockTransfer transfer, List<StockTransferLine> lines,
                                     Long inTransitLocId, Long actorId) {
        Map<Long, List<StockTransferLineSerial>> byLine = serialsByLine(transfer, lines);
        Instant now = Instant.now();
        for (StockTransferLine line : lines) {
            List<StockTransferLineSerial> onTheRoad = byLine
                    .getOrDefault(line.getId(), List.of()).stream()
                    .filter(u -> u.getReceivedAt() == null).toList();
            if (onTheRoad.isEmpty()) {
                continue;
            }
            serialService.moveUnits(transfer.getCompanyId(), line.getProductId(),
                    line.getProductName(),
                    onTheRoad.stream().map(StockTransferLineSerial::getSerialNumber).toList(),
                    inTransitLocId, transfer.getDestBranchId(), transfer.getDestLocationId(), actorId);
            onTheRoad.forEach(u -> u.markReceived(now, actorId));
            lineSerials.saveAll(onTheRoad);
        }
    }

    private Map<Long, List<StockTransferLineSerial>> serialsByLine(StockTransfer transfer,
                                                                   List<StockTransferLine> lines) {
        if (lines.isEmpty()) {
            return Map.of();
        }
        return lineSerials.findByCompanyIdAndStockTransferLineIdInOrderByIdAsc(
                        transfer.getCompanyId(), lines.stream().map(StockTransferLine::getId).toList())
                .stream().collect(java.util.stream.Collectors.groupingBy(
                        StockTransferLineSerial::getStockTransferLineId));
    }

    private boolean isSerialTracked(Long productId) {
        ProductDto product = productService.getById(productId);
        return product != null && product.serialTracked();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /**
     * STK-05 (owner ruling 2026-10-10): dispatch/complete must be done from the SOURCE branch and
     * receive from the DESTINATION branch. The active branch comes from the request context, which
     * the JWT filter has already verified against the caller's {@code user_branch} assignments
     * (X-Branch-Uid). Root is exempt (and audited as always).
     */
    private void assertActingFromBranch(RequestContext.Principal principal, Long requiredBranchId,
                                        String action) {
        if (principal == null || principal.root()) {
            return;
        }
        if (requiredBranchId != null && requiredBranchId.equals(principal.branchId())) {
            return;
        }
        String branchName = requiredBranchId == null ? null : branches
                .findByIdAndCompany_Id(requiredBranchId, principal.companyId())
                .map(Branch::getName).orElse(null);
        throw new ForbiddenException("Switch to "
                + (branchName != null ? branchName : "the transfer's branch")
                + " to " + action + " this transfer.");
    }

    private StockTransfer findAndAssertScope(String uid, RequestContext.Principal principal) {
        StockTransfer t = transfers.findByUid(uid)
                .orElseThrow(() -> NotFoundException.of("StockTransfer", uid));
        scopeGuard.assertCanActIn(principal, t.getCompanyId());
        return t;
    }

    /** The unit a line is counted in, and how many base units one of them is. */
    private record Uom(String name, BigDecimal factorToBase) {}

    /**
     * Resolves the unit a transfer line is counted in.
     *
     * <p>Null means the product's base unit — what every transfer raised before this existed meant
     * implicitly, so nothing changes for a caller that does not send one. Otherwise the uid must
     * name the base unit or one of the product's configured bulk packs.
     *
     * <p>An unrecognised unit is REFUSED, never defaulted to the base unit. Defaulting would accept
     * "2 cartons" and move 2 pieces, and nobody would find out until a count came up short. Same
     * rule as {@code SalesInvoiceServiceImpl.computeQtyInBase}, which this deliberately mirrors.
     */
    private Uom resolveUnit(ProductDto product, String unitUid) {
        if (unitUid == null || unitUid.isBlank() || unitUid.equals(product.baseUnitUid())) {
            return new Uom(product.baseUnitName(), BigDecimal.ONE);
        }
        return productService.listBulkPacks(product.uid()).stream()
                .filter(bp -> unitUid.equals(bp.unitUid()))
                .findFirst()
                .map(bp -> new Uom(bp.unitName(), bp.factorToBase()))
                .orElseThrow(() -> new IllegalArgumentException(
                        "That unit cannot be used for " + product.name()
                        + ". Choose the item's own unit or one of its pack sizes."));
    }

    /**
     * Cost of one of whatever the line is counted in — {@code value / qty}, so a line of cartons
     * gets the price of a carton. Null (not zero) when the line was never costed or the quantity is
     * zero: both are unknowns, and a 0.00 in a price column reads as "we got these for nothing".
     */
    private static BigDecimal unitCostOf(StockTransferLine l) {
        BigDecimal value = l.getValueAmount();
        BigDecimal qty   = l.getQtyTransferred();
        if (value == null || qty == null || qty.signum() == 0) {
            return null;
        }
        return value.divide(qty, SCALE, RM);
    }

    /**
     * The entered (reference) value of the line — {@code enteredUnitCost x qty}, in the line's own
     * unit, so it is comparable with {@link #unitCostOf}'s system figure. Null when no cost was
     * entered: "not entered" is not "free".
     */
    private static BigDecimal enteredValueOf(StockTransferLine l) {
        BigDecimal cost = l.getEnteredUnitCost();
        BigDecimal qty  = l.getQtyTransferred();
        if (cost == null || qty == null) {
            return null;
        }
        return cost.multiply(qty).setScale(SCALE, RM);
    }

    private BigDecimal resolveAvgCost(Long companyId, Long productId) {
        // The company-product avg_cost is the same across all location rows (D-2).
        // Find any on-hand row for this product in this company to get the running average.
        return onHands.findByCompanyIdAndProductId(companyId, productId)
                .stream()
                .filter(soh -> soh.getAvgCost() != null)
                .findFirst()
                .map(StockOnHand::getAvgCost)
                .orElse(null);
    }

    private static String lotOf(String lotNumber) {
        return lotNumber == null || lotNumber.isBlank() ? null : lotNumber.trim();
    }

    /** Refuses to send more of a named batch than the source location holds (ADR-0083). */
    private void assertBatchesInStock(StockTransfer transfer, List<StockTransferLine> lines) {
        List<StockTransferLine> named = lines.stream().filter(l -> l.getLotNumber() != null).toList();
        if (named.isEmpty()) {
            return;
        }
        Map<Long, ProductBatches> here = batchStock.batchesOf(transfer.getCompanyId(),
                transfer.getSourceBranchId(), transfer.getSourceLocationId(),
                named.stream().map(StockTransferLine::getProductId).distinct().toList());
        for (StockTransferLine l : named) {
            ProductBatches b = here.get(l.getProductId());
            BigDecimal qty = b == null ? BigDecimal.ZERO : b.lots().stream()
                    .filter(x -> x.lotNumber().equals(l.getLotNumber()))
                    .map(ProductBatches.Lot::qty).findFirst().orElse(BigDecimal.ZERO);
            if (qty.compareTo(l.getQtyTransferredBase()) < 0) {
                throw new ConflictException("Batch " + l.getLotNumber() + " of " + l.getProductName()
                        + " has only " + qty.stripTrailingZeros().toPlainString()
                        + " in stock at the source location.");
            }
        }
    }

    /**
     * Resolves source/dest branch and location names at read time (mirrors
     * SalesOrderServiceImpl.buildDto's customer/branch enrichment). Defensive: a missing branch or
     * location row (should not happen) degrades to null names rather than failing the read.
     */
    private StockTransferDto toDto(StockTransfer t, List<StockTransferLine> lines) {
        Map<Long, List<StockTransferLineSerial>> units = serialsByLine(t, lines);
        // Only a transfer still to be sent needs to know which lines ask for numbers.
        boolean draft = t.getStatus() == StockTransferStatus.DRAFT;
        List<StockTransferLineDto> lineDtos = lines.stream()
                .map(l -> new StockTransferLineDto(
                        l.getId(), l.getUid(), l.getLineNo(),
                        l.getProductId(), l.getProductCode(), l.getProductName(),
                        l.getUnitName(), l.getQtyTransferred(), l.getQtyTransferredBase(),
                        unitCostOf(l), l.getValueAmount(), l.getCurrency(),
                        l.getEnteredUnitCost(), enteredValueOf(l),
                        units.containsKey(l.getId()) || (draft && isSerialTracked(l.getProductId())),
                        units.getOrDefault(l.getId(), List.of()).stream()
                                .map(StockTransferLineSerial::getSerialNumber).toList(),
                        l.getLotNumber()))
                .toList();

        Branch srcBranch = branches.findById(t.getSourceBranchId()).orElse(null);
        Branch dstBranch = branches.findById(t.getDestBranchId()).orElse(null);
        String sourceLocationName = locations.findById(t.getSourceLocationId())
                .map(StockLocation::getName).orElse(null);
        String destLocationName = locations.findById(t.getDestLocationId())
                .map(StockLocation::getName).orElse(null);

        return new StockTransferDto(
                t.getId(), t.getUid(), t.getCompanyId(), t.getTransferNumber(),
                t.getStatus(), t.getTransferMode(),
                t.getSourceBranchId(),
                srcBranch != null ? srcBranch.getName() : null,
                srcBranch != null ? srcBranch.getCode() : null,
                t.getSourceLocationId(), sourceLocationName,
                t.getDestBranchId(),
                dstBranch != null ? dstBranch.getName() : null,
                dstBranch != null ? dstBranch.getCode() : null,
                t.getDestLocationId(), destLocationName,
                t.getTransferDate(), t.getExpectedArrivalDate(),
                t.getDispatchedAt(), t.getDispatchedBy(),
                t.getReceivedAt(), t.getReceivedBy(),
                t.getNotes(), lineDtos,
                srcBranch != null ? srcBranch.getUid() : null,
                dstBranch != null ? dstBranch.getUid() : null);
    }
}
