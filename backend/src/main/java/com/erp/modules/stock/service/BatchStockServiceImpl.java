package com.erp.modules.stock.service;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.stock.domain.dto.AssignBatchRequest;
import com.erp.modules.stock.domain.dto.BatchShare;
import com.erp.modules.stock.domain.dto.ProductBatches;
import com.erp.modules.stock.domain.dto.StockBatchDto;
import com.erp.modules.stock.domain.entity.StockBatch;
import com.erp.modules.stock.domain.entity.StockBatchEntry;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.repository.StockBatchEntryRepository;
import com.erp.modules.stock.repository.StockBatchRepository;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link BatchStockService}. */
@Service
@Transactional
public class BatchStockServiceImpl implements BatchStockService {

    private final StockBatchRepository batches;
    private final StockBatchEntryRepository entries;
    private final StockOnHandRepository onHands;
    private final StockLocationRepository locations;
    private final LocationResolver locationResolver;
    private final StockBatchLedger ledger;
    private final StockBatchService batchService;
    private final ProductService products;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;
    private final NamedParameterJdbcTemplate jdbc;

    public BatchStockServiceImpl(StockBatchRepository batches, StockBatchEntryRepository entries,
                                 StockOnHandRepository onHands, StockLocationRepository locations,
                                 LocationResolver locationResolver, StockBatchLedger ledger,
                                 StockBatchService batchService, ProductService products,
                                 ScopeGuard scopeGuard, AuditService audit,
                                 NamedParameterJdbcTemplate jdbc) {
        this.batches = batches;
        this.entries = entries;
        this.onHands = onHands;
        this.locations = locations;
        this.locationResolver = locationResolver;
        this.ledger = ledger;
        this.batchService = batchService;
        this.products = products;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ProductBatches> batchesOf(Long companyId, Long branchId, Long locationId,
                                               Collection<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        MapSqlParameterSource args = new MapSqlParameterSource("company", companyId)
                .addValue("branch", branchId).addValue("location", locationId)
                .addValue("products", productIds);
        Map<Long, List<ProductBatches.Lot>> lots = new LinkedHashMap<>();
        Map<Long, BigDecimal> unbatched = new LinkedHashMap<>();
        jdbc.query("""
                SELECT b.product_id, b.uid, b.lot_number, b.expiry_date, b.qty_on_hand,
                       COALESCE((SELECT h.quantity FROM stock_on_hand h
                                  WHERE h.company_id = b.company_id AND h.branch_id = b.branch_id
                                    AND h.location_id = b.location_id
                                    AND h.product_id = b.product_id), 0) AS on_hand
                  FROM stock_batches b
                  JOIN stock_locations l ON l.id = b.location_id
                 WHERE b.company_id = :company AND b.branch_id = :branch
                   AND b.product_id IN (:products)
                   AND ((CAST(:location AS bigint) IS NULL AND l.is_default) OR l.id = :location)
                 ORDER BY b.expiry_date NULLS LAST, b.id
                """, args, rs -> {
            Long product = rs.getLong("product_id");
            BigDecimal qty = rs.getBigDecimal("qty_on_hand");
            unbatched.putIfAbsent(product, rs.getBigDecimal("on_hand"));
            unbatched.merge(product, qty.negate(), BigDecimal::add);
            List<ProductBatches.Lot> list = lots.computeIfAbsent(product, k -> new ArrayList<>());
            if (qty.signum() > 0) {
                list.add(new ProductBatches.Lot(rs.getString("uid"), rs.getString("lot_number"),
                        rs.getObject("expiry_date", LocalDate.class), qty));
            }
        });
        Map<Long, ProductBatches> out = new LinkedHashMap<>();
        lots.forEach((product, list) -> out.put(product,
                new ProductBatches(list, unbatched.get(product))));
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal onHandAt(Long companyId, Long branchId, Long locationId, Long productId) {
        Long at = locationId != null ? locationId
                : locationResolver.defaultLocationId(companyId, branchId);
        return onHands.findByCompanyIdAndBranchIdAndLocationIdAndProductId(companyId, branchId, at,
                productId).map(StockOnHand::getQuantity).orElse(BigDecimal.ZERO);
    }

    @Override
    public List<BatchShare> plan(ProductBatches stock, BigDecimal qty, LocalDate today) {
        return BatchAllocator.allocate(stock.lots().stream()
                .map(l -> new BatchAllocator.Lot(l.lotNumber(), l.expiryDate(), l.qty())).toList(),
                stock.unbatched(), qty, today);
    }

    @Override
    public StockBatchDto assign(AssignBatchRequest request) {
        RequestContext.Principal who = RequestContext.get();
        ProductDto product = products.getByUid(request.productUid());
        scopeGuard.assertCanActIn(who, product.companyId());
        StockBatchService.lotProblem(request.lotNumber()).ifPresent(problem -> {
            throw new IllegalArgumentException(problem);
        });
        if (request.quantity() == null || request.quantity().signum() <= 0) {
            throw new IllegalArgumentException("Enter a quantity above zero.");
        }
        if (product.serialTracked()) {
            throw new IllegalArgumentException(product.name()
                    + " is tracked by IMEI / serial number, not by batch.");
        }
        Long branchId = who.branchId();
        Long locationId = locationIdOf(product.companyId(), branchId, request.locationUid());

        // The batch rows first, as a stock movement locks them, so an issue cannot slip in between.
        BigDecimal batched = batches.lockAllAt(product.companyId(), locationId, product.id()).stream()
                .map(StockBatch::getQtyOnHand).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal free = onHands.findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        product.companyId(), branchId, locationId, product.id())
                .map(StockOnHand::getQuantity).orElse(BigDecimal.ZERO).subtract(batched);
        if (free.compareTo(request.quantity()) < 0) {
            throw new ConflictException("Only " + free.max(BigDecimal.ZERO).stripTrailingZeros()
                    .toPlainString() + " of " + product.name() + " has no batch at this location.");
        }
        StockBatch batch = ledger.findOrCreate(product.companyId(), branchId, locationId, product.id(),
                request.lotNumber().trim(), request.manufactureDate(), request.expiryDate(),
                who.userId());
        if (request.expiryDate() != null
                && !Objects.equals(batch.getExpiryDate(), request.expiryDate())) {
            throw new ConflictException("Batch " + batch.getLotNumber()
                    + " is already in stock with another expiry date.");
        }
        batch.applyDelta(request.quantity(), who.userId());
        batches.save(batch);
        entries.save(StockBatchEntry.assigned(batch, request.quantity(), request.note(),
                who.userId()));
        audit.record(AuditEvent.of(AuditActions.STOCK_BATCH_ASSIGN, "stock_batches", batch.getId(),
                batch.getUid()).detail(Map.of("productUid", product.uid(),
                "lotNumber", batch.getLotNumber(), "quantity", request.quantity().toPlainString())));
        return batchService.getByUid(batch.getUid());
    }

    private Long locationIdOf(Long companyId, Long branchId, String locationUid) {
        if (locationUid == null || locationUid.isBlank()) {
            return locationResolver.defaultLocationId(companyId, branchId);
        }
        return locations.findByUid(locationUid)
                .filter(l -> l.getCompanyId().equals(companyId) && l.getBranchId().equals(branchId))
                .map(StockLocation::getId)
                .orElseThrow(() -> new NotFoundException("Stock location not found."));
    }
}
