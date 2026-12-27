package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.StockBatchDto;
import com.erp.modules.stock.domain.entity.StockBatch;
import com.erp.modules.stock.domain.entity.StockBatchEntry;
import com.erp.modules.stock.domain.entity.StockMovement;
import com.erp.modules.stock.repository.StockBatchEntryRepository;
import com.erp.modules.stock.repository.StockBatchRepository;
import com.erp.modules.stock.repository.StockMovementRepository;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.BranchReadScope;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lot/batch tracking service (ADR-0028 D-7, BR-INVD-10).
 *
 * <p>Stock going out takes from batches in {@link StockBatchLedger}, called by the posting service.
 * Voiding a receipt may take a batch below zero when part of it was already sold.
 */
@Service
@Transactional
public class StockBatchServiceImpl implements StockBatchService {

    private static final Logger log = LoggerFactory.getLogger(StockBatchServiceImpl.class);

    private final StockBatchRepository batches;
    private final ScopeGuard           scopeGuard;
    private final StockBatchEntryRepository entries;
    private final StockMovementRepository movements;
    private final CompanyCalendar calendar;
    private final BranchReadGuard branchGuard;

    public StockBatchServiceImpl(StockBatchRepository batches,
                                  ScopeGuard scopeGuard,
                                  CompanyCalendar calendar,
                                  BranchReadGuard branchGuard,
                                  StockBatchEntryRepository entries,
                                  StockMovementRepository movements) {
        this.entries = entries;
        this.movements = movements;
        this.branchGuard = branchGuard;
        this.batches    = batches;
        this.scopeGuard = scopeGuard;
        this.calendar   = calendar;
    }

    // -------------------------------------------------------------------------
    // receiveQty
    // -------------------------------------------------------------------------

    @Override
    public StockBatchDto receiveQty(Long companyId, Long branchId, Long locationId, Long productId,
                                     String lotNumber, LocalDate manufactureDate, LocalDate expiryDate,
                                     BigDecimal qty, Long actorId, String movementUid) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Batch receipt qty must be > 0; got: " + qty);
        }

        StockBatch batch = batches.findByCompanyIdAndBranchIdAndLocationIdAndProductIdAndLotNumber(
                        companyId, branchId, locationId, productId, lotNumber)
                .orElse(null);

        if (batch == null) {
            batch = new StockBatch(companyId, branchId, locationId, productId,
                    lotNumber, manufactureDate, expiryDate, actorId);
            batches.save(batch);
        }

        batch.applyDelta(qty, actorId);
        batches.save(batch);
        recordEntry(batch, movementUid, qty, actorId);

        log.debug("StockBatch receiveQty: lot={} product={} qty=+{} → newQtyOnHand={}",
                lotNumber, productId, qty, batch.getQtyOnHand());

        return toDto(batch);
    }

    // -------------------------------------------------------------------------
    // reverseReceiptQty (D-2 — Goods Receipt void symmetry)
    // -------------------------------------------------------------------------

    @Override
    public StockBatchDto reverseReceiptQty(Long companyId, Long branchId, Long locationId,
                                            Long productId, String lotNumber, BigDecimal qty,
                                            Long actorId, String movementUid) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Batch reversal qty must be > 0; got: " + qty);
        }

        StockBatch batch = batches.findByCompanyIdAndBranchIdAndLocationIdAndProductIdAndLotNumber(
                        companyId, branchId, locationId, productId, lotNumber)
                .orElse(null);

        if (batch == null) {
            log.warn("StockBatch reverseReceiptQty: no batch found for lot='{}' product={} " +
                            "location={} company={} — skipping (no create, no delete)",
                    lotNumber, productId, locationId, companyId);
            return null;
        }

        batch.applyDelta(qty.negate(), actorId);
        batches.save(batch);
        recordEntry(batch, movementUid, qty.negate(), actorId);

        log.debug("StockBatch reverseReceiptQty: lot={} product={} qty=-{} → newQtyOnHand={}",
                lotNumber, productId, qty, batch.getQtyOnHand());

        return toDto(batch);
    }

    /** ADR-0083: ties the change to its stock movement, for lot trace and for returns. */
    private void recordEntry(StockBatch batch, String movementUid, BigDecimal delta, Long actorId) {
        if (movementUid == null) {
            return;   // a posting exception listed before ADR-0083 carries no movement
        }
        StockMovement movement = movements.findByUid(movementUid).orElseThrow(
                () -> NotFoundException.of("StockMovement", movementUid));
        entries.save(StockBatchEntry.moved(batch, movement.getId(), delta, actorId));
    }

    // -------------------------------------------------------------------------
    // reads
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public StockBatchDto getByUid(String uid) {
        RequestContext.Principal principal = RequestContext.get();
        StockBatch b = batches.findByUid(uid)
                .orElseThrow(() -> NotFoundException.of("StockBatch", uid));
        scopeGuard.assertCanActIn(principal, b.getCompanyId());
        return toDto(b);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<StockBatchDto> listAtLocation(Long companyId, Long locationId, Long productId,
                                               Pageable pageable) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        // Use the FEFO finder (already filters by companyId+locationId+productId+qty>0)
        // For "all" (including zero-qty), a simple JPA query is sufficient.
        // findForFefoConsume returns qty>0 rows only — good enough for on-hand batch listing.
        List<StockBatch> all = batches.findForFefoConsume(companyId, locationId, productId);
        // manual pagination (list is typically small per location-product)
        int total = all.size();
        int from  = (int) Math.min(pageable.getOffset(), total);
        int to    = (int) Math.min(pageable.getOffset() + pageable.getPageSize(), total);
        List<StockBatchDto> page = all.subList(from, to).stream().map(this::toDto).toList();
        return new PageImpl<>(page, pageable, total);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<StockBatchDto> listExpiring(Long companyId, LocalDate horizon, Pageable pageable) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        // Branch read restriction: a branch-limited caller sees only their assigned branches.
        BranchReadScope scope = branchGuard.readScope(principal, companyId, null);
        if (scope.everyBranchOfCompany()) {
            return batches.findExpiring(companyId, horizon, pageable).map(this::toDto);
        }
        if (scope.branchIds().isEmpty()) {
            return Page.empty(pageable);
        }
        return batches.findExpiringInBranches(companyId, horizon, scope.branchIds(), pageable)
                .map(this::toDto);
    }

    // -------------------------------------------------------------------------
    // Mapping
    // -------------------------------------------------------------------------

    private StockBatchDto toDto(StockBatch b) {
        boolean expired = b.getExpiryDate() != null &&
                b.getExpiryDate().isBefore(calendar.today(b.getCompanyId()));
        return new StockBatchDto(
                b.getId(), b.getUid(),
                b.getCompanyId(), b.getBranchId(), b.getLocationId(), b.getProductId(),
                b.getLotNumber(), b.getManufactureDate(), b.getExpiryDate(),
                b.getQtyOnHand(), expired);
    }
}
