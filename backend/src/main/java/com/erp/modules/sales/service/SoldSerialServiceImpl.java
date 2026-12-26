package com.erp.modules.sales.service;

import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.sales.domain.dto.SaleVoidedPayload;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.modules.sales.domain.dto.SoldSerialDto;
import com.erp.modules.sales.domain.entity.DeliveryLine;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import com.erp.modules.sales.domain.entity.SoldSerial;
import com.erp.modules.sales.domain.enums.DocumentOrigin;
import com.erp.modules.sales.repository.SoldSerialRepository;
import com.erp.modules.stock.domain.dto.StockSerialDto;
import com.erp.modules.stock.service.RecipeExplosionResolver;
import com.erp.modules.stock.service.StockSerialService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.domain.SerialNumbers;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link SoldSerialService} (ADR-0078). Sales owns {@code sold_serials} and decides here, in the
 * sale's own transaction; {@code stock_serials} follows through the outbox. The stock module is asked
 * synchronously through its service interface and DTOs only, as {@link NegativeStockGuard} does.
 */
@Service
@Transactional
public class SoldSerialServiceImpl implements SoldSerialService {

    private final SoldSerialRepository sold;
    private final ProductRepository products;
    private final StockSerialService stockSerials;
    private final RecipeExplosionResolver explosion;

    public SoldSerialServiceImpl(SoldSerialRepository sold, ProductRepository products,
                                 StockSerialService stockSerials, RecipeExplosionResolver explosion) {
        this.sold = sold;
        this.products = products;
        this.stockSerials = stockSerials;
        this.explosion = explosion;
    }

    // -------------------------------------------------------------------------
    // Draft
    // -------------------------------------------------------------------------

    @Override
    public void setOnDraftLine(SalesInvoice invoice, SalesInvoiceLine line, Product product,
                               List<String> serialNumbers) {
        List<String> numbers = SerialNumbers.clean(serialNumbers);
        if (!SoldSerialService.isTracked(product)) {
            if (!numbers.isEmpty()) {
                throw new IllegalArgumentException(line.getProductName()
                        + " is not tracked by IMEI / serial number. Remove the numbers.");
            }
            return;
        }
        if (!numbers.isEmpty() && invoice.getOrigin() == DocumentOrigin.SALES_ORDER) {
            throw new ConflictException("The IMEI / serial numbers of an invoice raised from a "
                    + "delivery are on the delivery.");
        }
        sold.deleteDraftNumbers(line.getCompanyId(), List.of(line.getId()));
        if (numbers.isEmpty()) {
            return;
        }
        SerialNumbers.requireOnePerUnit(line.getProductName(), line.getQtyInBase(), numbers);
        claim(line.getCompanyId(), line.getBranchId(), product, line.getProductName(), numbers);
        save(numbers.stream().map(n -> SoldSerial.onInvoiceLine(line.getCompanyId(),
                line.getBranchId(), line.getId(), product.getId(), n, actorId())).toList());
    }

    @Override
    public void onDraftQuantityChanged(SalesInvoiceLine line) {
        List<Long> id = List.of(line.getId());
        int count = sold.findByCompanyIdAndSalesInvoiceLineIdInOrderByIdAsc(
                line.getCompanyId(), id).size();
        if (count > 0 && line.getQtyInBase().compareTo(BigDecimal.valueOf(count)) != 0) {
            sold.deleteDraftNumbers(line.getCompanyId(), id);
        }
    }

    @Override
    public void clearDraftLines(Long companyId, Collection<SalesInvoiceLine> lines) {
        if (!lines.isEmpty()) {
            sold.deleteDraftNumbers(companyId, lines.stream().map(SalesInvoiceLine::getId).toList());
        }
    }

    // -------------------------------------------------------------------------
    // Finalise
    // -------------------------------------------------------------------------

    @Override
    public Map<Long, List<String>> finaliseLines(SalesInvoice invoice, List<SalesInvoiceLine> lines,
                                                 LocalDate soldOn) {
        Long companyId = invoice.getCompanyId();
        // One cheap question first: a company that tracks nothing goes no further.
        if (!products.existsByCompanyIdAndSerialTrackedTrue(companyId)) {
            return Map.of();
        }
        Map<Long, List<SoldSerial>> byLine = sold.findByCompanyIdAndSalesInvoiceLineIdInOrderByIdAsc(
                        companyId, lines.stream().map(SalesInvoiceLine::getId).toList()).stream()
                .collect(Collectors.groupingBy(SoldSerial::getSalesInvoiceLineId));
        Map<Long, List<String>> result = new HashMap<>();
        for (SalesInvoiceLine line : lines) {
            Product product = products.findByCompanyIdAndId(companyId, line.getProductId())
                    .orElse(null);
            if (product == null) {
                continue;   // the caller refuses a missing product in its own words
            }
            if (!SoldSerialService.isTracked(product)) {
                refuseTrackedComponents(companyId, product, line.getProductName(),
                        line.getQtyInBase());
                continue;
            }
            List<SoldSerial> units = byLine.getOrDefault(line.getId(), List.of());
            if (units.isEmpty()) {
                throw new ConflictException("Enter the IMEI / serial number for each unit of "
                        + line.getProductName() + ". If this till does not ask for it, update the "
                        + "till.");
            }
            List<String> numbers = units.stream().map(SoldSerial::getSerialNumber).toList();
            SerialNumbers.requireOnePerUnit(line.getProductName(), line.getQtyInBase(), numbers);
            // Again, not only when it was typed: a unit on a draft may have been moved since.
            stockSerials.lockForSale(companyId, invoice.getBranchId(), product.getId(),
                    line.getProductName(), numbers);
            units.forEach(u -> u.giveWarranty(product.getWarrantyMonths(), soldOn, actorId()));
            sold.saveAll(units);
            result.put(line.getId(), numbers);
        }
        return result;
    }

    /** A kit or recipe takes its parts out of stock without naming them, so none may be tracked. */
    private void refuseTrackedComponents(Long companyId, Product product, String name,
                                         BigDecimal baseQty) {
        if (!explosion.shouldExplodeAtIssue(product.getUid(), product.isStockable())) {
            return;
        }
        List<Long> parts = explosion.explode(product.getUid(), baseQty).stream()
                .map(RecipeExplosionResolver.ExplosionLine::productId).distinct().toList();
        for (Long partId : trackedAmong(companyId, parts)) {
            String part = products.findByCompanyIdAndId(companyId, partId)
                    .map(Product::getName).orElse("an item");
            throw new ConflictException(name + " contains " + part
                    + ", which is tracked by IMEI / serial number. Sell " + part + " on its own line.");
        }
    }

    // -------------------------------------------------------------------------
    // Void and return
    // -------------------------------------------------------------------------

    @Override
    public List<SaleVoidedPayload.SerialUnits> releaseVoided(SalesInvoice invoice,
                                                             List<SalesInvoiceLine> lines) {
        if (lines.isEmpty()) {
            return null;
        }
        Map<Long, List<String>> byProduct = new LinkedHashMap<>();
        List<SoldSerial> live = sold.findByCompanyIdAndSalesInvoiceLineIdInOrderByIdAsc(
                        invoice.getCompanyId(), lines.stream().map(SalesInvoiceLine::getId).toList())
                .stream().filter(s -> s.getReleasedAt() == null).toList();
        for (SoldSerial s : live) {
            s.release(SoldSerial.RELEASED_BY_VOID, invoice.getUid(), actorId());
            byProduct.computeIfAbsent(s.getProductId(), k -> new ArrayList<>())
                    .add(s.getSerialNumber());
        }
        if (live.isEmpty()) {
            return null;
        }
        sold.saveAll(live);
        return byProduct.entrySet().stream()
                .map(e -> new SaleVoidedPayload.SerialUnits(e.getKey(), e.getValue())).toList();
    }

    @Override
    public List<String> releaseReturned(SalesInvoiceLine line, BigDecimal qtyReturnedBase,
                                        List<String> serialNumbers, String returnUid) {
        return release(sold.findByCompanyIdAndSalesInvoiceLineIdInOrderByIdAsc(
                        line.getCompanyId(), List.of(line.getId())),
                line.getProductName(), qtyReturnedBase, serialNumbers, returnUid);
    }

    @Override
    public List<String> releaseDelivered(DeliveryLine line, BigDecimal qtyReturnedBase,
                                         List<String> serialNumbers, String returnUid) {
        return release(sold.findByCompanyIdAndDeliveryLineIdInOrderByIdAsc(
                        line.getCompanyId(), List.of(line.getId())),
                line.getProductName(), qtyReturnedBase, serialNumbers, returnUid);
    }

    private List<String> release(List<SoldSerial> onLine, String productName, BigDecimal qty,
                                 List<String> requested, String returnUid) {
        List<String> numbers = SerialNumbers.clean(requested);
        if (onLine.isEmpty()) {
            if (!numbers.isEmpty()) {
                throw new ConflictException(productName
                        + " was sold without an IMEI / serial number. Remove the numbers.");
            }
            return null;
        }
        if (numbers.isEmpty()) {
            throw new ConflictException("Enter the IMEI / serial number of each unit of " + productName
                    + " being returned. If this till does not ask for it, update the till.");
        }
        SerialNumbers.requireOnePerUnit(productName, qty, numbers);
        Map<String, SoldSerial> live = onLine.stream().filter(s -> s.getReleasedAt() == null)
                .collect(Collectors.toMap(SoldSerial::getSerialNumber, Function.identity()));
        for (String number : numbers) {
            SoldSerial unit = live.get(number);
            if (unit == null) {
                throw new ConflictException("IMEI / serial number " + number + " (" + productName
                        + ") is not on this sale, or was already returned.");
            }
            unit.release(SoldSerial.RELEASED_BY_RETURN, returnUid, actorId());
            sold.save(unit);
        }
        return numbers;
    }

    // -------------------------------------------------------------------------
    // Delivery
    // -------------------------------------------------------------------------

    @Override
    public List<String> sellOnDelivery(DeliveryLine line, Product product, List<String> serialNumbers,
                                       LocalDate deliveredOn) {
        List<String> numbers = SerialNumbers.clean(serialNumbers);
        if (!SoldSerialService.isTracked(product)) {
            if (!numbers.isEmpty()) {
                throw new IllegalArgumentException(line.getProductName()
                        + " is not tracked by IMEI / serial number. Remove the numbers.");
            }
            if (products.existsByCompanyIdAndSerialTrackedTrue(line.getCompanyId())) {
                refuseTrackedComponents(line.getCompanyId(), product, line.getProductName(),
                        line.getQtyDeliveredBase());
            }
            return null;
        }
        SerialNumbers.requireOnePerUnit(line.getProductName(), line.getQtyDeliveredBase(), numbers);
        claim(line.getCompanyId(), line.getBranchId(), product, line.getProductName(), numbers);
        List<SoldSerial> units = numbers.stream().map(n -> SoldSerial.onDeliveryLine(
                line.getCompanyId(), line.getBranchId(), line.getId(), product.getId(), n,
                actorId())).toList();
        units.forEach(u -> u.giveWarranty(product.getWarrantyMonths(), deliveredOn, actorId()));
        save(units);
        return numbers;
    }

    // -------------------------------------------------------------------------
    // Claiming a unit
    // -------------------------------------------------------------------------

    /**
     * Proves each unit is in stock here (locking it) and on no other sale. A live row of a sale the
     * unit already LEFT on is history once the unit is back in stock - it was bought back - and is
     * released so the unit can be sold again.
     */
    private void claim(Long companyId, Long branchId, Product product, String productName,
                       List<String> numbers) {
        Map<String, StockSerialDto> stock = stockSerials.lockForSale(companyId, branchId,
                        product.getId(), productName, numbers).stream()
                .collect(Collectors.toMap(s -> SerialNumbers.normalise(s.serialNumber()),
                        Function.identity()));
        for (String number : numbers) {
            SoldSerial live = sold.lockLive(companyId, product.getId(), number).orElse(null);
            if (live == null) {
                continue;
            }
            StockSerialDto unit = stock.get(number);
            String lastLeftOn = unit.issuedDocumentUid();
            boolean boughtBack = lastLeftOn != null && lastLeftOn.equals(
                    sold.findDocumentUid(companyId, live.getId()).orElse(null));
            if (!boughtBack) {
                throw onAnotherSale(live, productName);
            }
            live.release(SoldSerial.RELEASED_BY_RETURN, unit.receivedDocumentUid(), actorId());
            sold.saveAndFlush(live);   // before the insert: one live row per unit (unique index)
        }
    }

    private void save(List<SoldSerial> units) {
        try {
            sold.saveAllAndFlush(units);
        } catch (DataIntegrityViolationException ex) {
            // The unique index is the last word when two sales got this far together.
            throw new ConflictException("One of these IMEI / serial numbers was just sold on another"
                    + " sale. Check the numbers and try again.");
        }
    }

    /** Says which sale: a draft has no number of its own, so it is named by its customer. */
    private ConflictException onAnotherSale(SoldSerial live, String productName) {
        String where = sold.findDocumentLabel(live.getCompanyId(), live.getId()).stream().findFirst()
                .map(d -> d[0] != null ? ": " + d[0]
                        : ": draft invoice for " + (d[1] == null ? "a customer" : d[1]))
                .orElse("");
        return new ConflictException("IMEI / serial number " + live.getSerialNumber() + " ("
                + productName + ") is already on another sale or draft invoice" + where + ".");
    }

    // -------------------------------------------------------------------------
    // Reads
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<SalesInvoiceLineDto> describe(Long companyId, List<SalesInvoiceLineDto> lines) {
        if (lines.isEmpty()) {
            return lines;
        }
        Set<Long> tracked = trackedAmong(companyId,
                lines.stream().map(SalesInvoiceLineDto::productId).distinct().toList());
        Map<Long, List<SoldSerialDto>> units = toDtos(
                sold.findByCompanyIdAndSalesInvoiceLineIdInOrderByIdAsc(
                        companyId, lines.stream().map(SalesInvoiceLineDto::id).toList()),
                SoldSerial::getSalesInvoiceLineId);
        if (tracked.isEmpty() && units.isEmpty()) {
            return lines;
        }
        return lines.stream().map(l -> l.withSerials(tracked.contains(l.productId()),
                units.getOrDefault(l.id(), List.of()))).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, List<SoldSerialDto>> onDeliveryLines(Long companyId,
                                                          Collection<Long> deliveryLineIds) {
        return deliveryLineIds.isEmpty() ? Map.of() : toDtos(
                sold.findByCompanyIdAndDeliveryLineIdInOrderByIdAsc(companyId, deliveryLineIds),
                SoldSerial::getDeliveryLineId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, List<String>> liveOnInvoiceLines(Long companyId, Collection<Long> lineIds) {
        return lineIds.isEmpty() ? Map.of()
                : sold.findByCompanyIdAndSalesInvoiceLineIdInOrderByIdAsc(companyId, lineIds).stream()
                        .filter(s -> s.getReleasedAt() == null)
                        .collect(Collectors.groupingBy(SoldSerial::getSalesInvoiceLineId,
                                Collectors.mapping(SoldSerial::getSerialNumber, Collectors.toList())));
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> trackedAmong(Long companyId, Collection<Long> productIds) {
        return productIds.isEmpty() ? Set.of()
                : Set.copyOf(products.findSerialTrackedIds(companyId, productIds));
    }

    private static Map<Long, List<SoldSerialDto>> toDtos(List<SoldSerial> rows,
                                                         Function<SoldSerial, Long> lineId) {
        return rows.stream().collect(Collectors.groupingBy(lineId, Collectors.mapping(
                s -> new SoldSerialDto(s.getSerialNumber(),
                        s.getWarrantyMonths() == null ? null : s.getWarrantyMonths().intValue(),
                        s.getWarrantyUntil(), s.getReleasedAt() != null),
                Collectors.toList())));
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }
}
