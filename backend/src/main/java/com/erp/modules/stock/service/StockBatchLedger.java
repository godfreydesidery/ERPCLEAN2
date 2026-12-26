package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.BatchChoice;
import com.erp.modules.stock.domain.dto.BatchShare;
import com.erp.modules.stock.domain.entity.StockBatch;
import com.erp.modules.stock.domain.entity.StockBatchEntry;
import com.erp.modules.stock.domain.entity.StockMovement;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.repository.StockBatchEntryRepository;
import com.erp.modules.stock.repository.StockBatchEntryRepository.NetByLot;
import com.erp.modules.stock.repository.StockBatchRepository;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.time.CompanyCalendar;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves batches along with stock (ADR-0083). {@link StockPostingServiceImpl} calls this for every
 * movement, so no way of moving stock can forget its batches, and
 * {@code sum(batches) + stock with no batch = on hand} holds by construction.
 *
 * <p>Going out, in this order: the batch the caller names; the batches the document planned (the sale
 * line, transfer line or supplier return); what the document itself holds at that location (goods in
 * transit); then {@link BatchAllocator}. Coming in: the named batch, else the batches the document, or
 * the sale being returned, took out; else stock with no batch.
 *
 * <p>Goods receipts and their voids name their batches themselves, from the receipt lines
 * ({@link StockBatchService}), so they are left alone here.
 */
@Component
public class StockBatchLedger {

    private static final Set<String> TRANSFERS = Set.of(
            MovementType.TRANSFER_IN.name(), MovementType.TRANSFER_OUT.name());
    private static final Set<String> NOT_TRANSFERS = java.util.Arrays.stream(MovementType.values())
            .map(Enum::name).filter(t -> !TRANSFERS.contains(t))
            .collect(java.util.stream.Collectors.toUnmodifiableSet());
    private static final Set<String> ALL = java.util.Arrays.stream(MovementType.values())
            .map(Enum::name).collect(java.util.stream.Collectors.toUnmodifiableSet());

    private final StockBatchRepository batches;
    private final StockBatchEntryRepository entries;
    private final BatchPlanQuery plans;
    private final CompanyCalendar calendar;

    public StockBatchLedger(StockBatchRepository batches, StockBatchEntryRepository entries,
                            BatchPlanQuery plans, CompanyCalendar calendar) {
        this.batches = batches;
        this.entries = entries;
        this.plans = plans;
        this.calendar = calendar;
    }

    /**
     * @param onHandBefore the location's quantity before this movement
     * @param choice       the batch to use, or null to follow the rules above
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void onMovement(StockMovement m, BigDecimal onHandBefore, BatchChoice choice) {
        if (m.getQuantity().signum() < 0) {
            if (m.getMovementType() != MovementType.GOODS_RECEIPT_REVERSAL) {
                takeOut(m, onHandBefore, choice);
            }
        } else if (choice != null) {
            if (choice.lotNumber() == null) {
                return;
            }
            putInto(m, choice.lotNumber(), choice.manufactureDate(), choice.expiryDate(),
                    m.getQuantity());
        } else if (m.getMovementType() != MovementType.GOODS_RECEIPT
                && m.getSourceDocumentUid() != null) {
            putBack(m);
        }
    }

    /** Puts part of an incoming movement into a batch, creating the batch at the location if new. */
    @Transactional(propagation = Propagation.MANDATORY)
    public StockBatch putInto(StockMovement m, String lotNumber, LocalDate manufactureDate,
                              LocalDate expiryDate, BigDecimal qty) {
        StockBatch batch = findOrCreate(m.getCompanyId(), m.getBranchId(), m.getLocationId(),
                m.getProductId(), lotNumber, manufactureDate, expiryDate, m.getCreatedBy());
        change(batch, m, qty);
        return batch;
    }

    StockBatch findOrCreate(Long companyId, Long branchId, Long locationId, Long productId,
                            String lotNumber, LocalDate manufactureDate, LocalDate expiryDate,
                            Long actorId) {
        return batches.findByCompanyIdAndBranchIdAndLocationIdAndProductIdAndLotNumber(
                        companyId, branchId, locationId, productId, lotNumber)
                .orElseGet(() -> batches.saveAndFlush(new StockBatch(companyId, branchId, locationId,
                        productId, lotNumber, manufactureDate, expiryDate, actorId)));
    }

    private void takeOut(StockMovement m, BigDecimal onHandBefore, BatchChoice choice) {
        List<StockBatch> here = batches.lockAllAt(m.getCompanyId(), m.getLocationId(),
                m.getProductId());
        BigDecimal need = m.getQuantity().negate();
        if (BatchChoice.NO_BATCH.equals(choice)) {
            BigDecimal loose = onHandBefore.subtract(here.stream().map(StockBatch::getQtyOnHand)
                    .reduce(BigDecimal.ZERO, BigDecimal::add));
            if (loose.compareTo(need) < 0) {
                throw new ConflictException("Only " + loose.max(BigDecimal.ZERO).stripTrailingZeros()
                        .toPlainString() + " in stock at this location has no batch. Choose a batch.");
            }
            return;
        }
        if (choice != null) {
            StockBatch chosen = here.stream()
                    .filter(b -> b.getLotNumber().equals(choice.lotNumber())).findFirst().orElse(null);
            if (chosen == null || chosen.getQtyOnHand().compareTo(need) < 0) {
                throw new ConflictException("Batch " + choice.lotNumber() + " has only "
                        + (chosen == null ? BigDecimal.ZERO
                                : chosen.getQtyOnHand().max(BigDecimal.ZERO)
                                        .stripTrailingZeros()).toPlainString()
                        + " in stock at this location.");
            }
            change(chosen, m, need.negate());
            return;
        }
        if (here.isEmpty()) {
            return;   // nothing here is kept by batch, which is every product of most companies
        }

        BigDecimal batched = here.stream().map(StockBatch::getQtyOnHand)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, StockBatch> byLot = new LinkedHashMap<>();
        here.forEach(b -> byLot.put(b.getLotNumber(), b));
        Map<String, BigDecimal> take = new LinkedHashMap<>();
        for (Map.Entry<String, BigDecimal> want : wanted(m).entrySet()) {
            StockBatch b = byLot.get(want.getKey());
            if (b != null) {
                need = need.subtract(reserve(take, b, want.getValue().min(need)));
            }
        }
        if (need.signum() > 0) {
            List<BatchAllocator.Lot> lots = new ArrayList<>();
            for (StockBatch b : here) {
                lots.add(new BatchAllocator.Lot(b.getLotNumber(), b.getExpiryDate(), b.getQtyOnHand()
                        .subtract(take.getOrDefault(b.getLotNumber(), BigDecimal.ZERO))));
            }
            for (BatchShare s : BatchAllocator.allocate(lots, onHandBefore.subtract(batched), need,
                    calendar.today(m.getCompanyId()))) {
                if (s.lotNumber() != null) {
                    take.merge(s.lotNumber(), s.qty(), BigDecimal::add);
                }
            }
        }
        take.forEach((lot, qty) -> change(byLot.get(lot), m, qty.negate()));
    }

    /** Adds up to {@code qty} of a batch to the plan, never more than the batch holds. */
    private static BigDecimal reserve(Map<String, BigDecimal> take, StockBatch b, BigDecimal qty) {
        BigDecimal free = b.getQtyOnHand()
                .subtract(take.getOrDefault(b.getLotNumber(), BigDecimal.ZERO));
        BigDecimal got = qty.min(free);
        if (got.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        take.merge(b.getLotNumber(), got, BigDecimal::add);
        return got;
    }

    /** The batches this document asked for and has not taken yet, else the ones it holds here. */
    private Map<String, BigDecimal> wanted(StockMovement m) {
        Map<String, BigDecimal> want = new LinkedHashMap<>();
        if (m.getSourceDocumentUid() == null) {
            return want;
        }
        Map<String, BigDecimal> net = new LinkedHashMap<>();
        for (NetByLot n : entries.netByLot(m.getCompanyId(), List.of(m.getSourceDocumentUid()),
                m.getProductId(), ALL, m.getLocationId())) {
            net.put(n.getLotNumber(), n.getNet());
        }
        plans.plannedLots(m).forEach((lot, qty) -> {
            // Lines posted earlier for this document already used part of the plan.
            BigDecimal rest = qty.add(net.getOrDefault(lot, BigDecimal.ZERO).min(BigDecimal.ZERO));
            if (rest.signum() > 0) {
                want.put(lot, rest);
            }
        });
        if (want.isEmpty()) {
            net.forEach((lot, qty) -> {
                if (qty.signum() > 0) {
                    want.put(lot, qty);
                }
            });
        }
        return want;
    }

    private void putBack(StockMovement m) {
        boolean transfer = TRANSFERS.contains(m.getMovementType().name());
        List<String> documents = transfer ? List.of(m.getSourceDocumentUid())
                : plans.documentsBehind(m);
        BigDecimal left = m.getQuantity();
        for (NetByLot out : entries.netByLot(m.getCompanyId(), documents, m.getProductId(),
                transfer ? TRANSFERS : NOT_TRANSFERS, null)) {
            if (left.signum() <= 0) {
                return;
            }
            if (out.getNet().signum() >= 0) {
                continue;
            }
            BigDecimal back = left.min(out.getNet().negate());
            putInto(m, out.getLotNumber(), out.getManufactureDate(), out.getExpiryDate(), back);
            left = left.subtract(back);
        }
    }

    void change(StockBatch batch, StockMovement m, BigDecimal delta) {
        batch.applyDelta(delta, m.getCreatedBy());
        batches.save(batch);
        entries.save(StockBatchEntry.moved(batch, m.getId(), delta, m.getCreatedBy()));
    }
}
