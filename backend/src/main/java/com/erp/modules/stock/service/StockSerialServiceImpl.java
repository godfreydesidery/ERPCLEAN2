package com.erp.modules.stock.service;

import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.stock.domain.dto.RegisterSerialsRequest;
import com.erp.modules.stock.domain.dto.RetireSerialsRequest;
import com.erp.modules.stock.domain.dto.SerialStockStatusDto;
import com.erp.modules.stock.domain.dto.StockSerialDto;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.entity.StockSerial;
import com.erp.modules.stock.domain.enums.SerialStatus;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.modules.stock.repository.StockSerialRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.SerialNumbers;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serial number tracking service (ADR-0028 D-7, FR-INVD-23..27).
 *
 * <p>Integrity invariant (BR-INVD-11): count of IN_STOCK serials at a location for a product
 * equals the {@code stock_on_hand.quantity}. This service maintains the serial side;
 * the primary stock movement service maintains the on-hand side.
 */
@Service
@Transactional
public class StockSerialServiceImpl implements StockSerialService {

    private static final Logger log = LoggerFactory.getLogger(StockSerialServiceImpl.class);

    private final StockSerialRepository serials;
    private final ProductRepository     products;
    private final ScopeGuard            scopeGuard;
    private final StockOnHandRepository onHands;
    private final LocationResolver      locations;
    private final AuditService          audit;

    public StockSerialServiceImpl(StockSerialRepository serials,
                                   ProductRepository products,
                                   ScopeGuard scopeGuard,
                                   StockOnHandRepository onHands,
                                   LocationResolver locations,
                                   AuditService audit) {
        this.serials    = serials;
        this.products   = products;
        this.scopeGuard = scopeGuard;
        this.onHands    = onHands;
        this.locations  = locations;
        this.audit      = audit;
    }

    // -------------------------------------------------------------------------
    // record
    // -------------------------------------------------------------------------

    @Override
    public StockSerialDto record(Long companyId, Long branchId, Long locationId, Long productId,
                                  String serialNumber, String receivedDocumentUid, Long actorId) {
        String number = SerialNumbers.normalise(serialNumber);
        StockSerial existing = find(companyId, productId, number, serialNumber);
        if (existing != null) {
            if (existing.getSerialStatus() != SerialStatus.IN_STOCK) {
                // Bought back, or put back after a sale: the unit is on the shelf again (ADR-0078).
                existing.receiveAgain(branchId, locationId, receivedDocumentUid, actorId);
                serials.save(existing);
                return toDto(existing);
            }
            // Same document: a redelivered event. A different one is a second unit with the same
            // number; only a tracked item has to refuse it (its stock and numbers must agree).
            boolean sameDocument = receivedDocumentUid != null
                    && receivedDocumentUid.equals(existing.getReceivedDocumentUid());
            if (!sameDocument && isTracked(companyId, productId)) {
                throw alreadyInStock(number);
            }
            return toDto(existing);
        }

        StockSerial serial = new StockSerial(
                companyId, branchId, locationId, productId,
                number, receivedDocumentUid, actorId);
        serials.save(serial);
        return toDto(serial);
    }

    // -------------------------------------------------------------------------
    // removeReceived (D-2 — Goods Receipt void symmetry)
    // -------------------------------------------------------------------------

    @Override
    public void removeReceived(Long companyId, Long productId, String serialNumber, String receiptUid) {
        StockSerial serial = find(companyId, productId, SerialNumbers.normalise(serialNumber),
                serialNumber);

        if (serial == null) {
            log.warn("StockSerial removeReceived: no serial found for serial='{}' product={} " +
                            "company={} receipt={} — skipping", serialNumber, productId, companyId, receiptUid);
            return;
        }
        if (serial.getSerialStatus() != SerialStatus.IN_STOCK) {
            log.warn("StockSerial removeReceived: serial='{}' product={} is {} (not IN_STOCK) — " +
                            "refusing to delete an already-moved serial (receipt={})",
                    serialNumber, productId, serial.getSerialStatus(), receiptUid);
            return;
        }
        if (serial.getReceivedDocumentUid() == null
                || !serial.getReceivedDocumentUid().equals(receiptUid)) {
            log.warn("StockSerial removeReceived: serial='{}' product={} was received by a different " +
                            "document (expected={}, actual={}) — skipping",
                    serialNumber, productId, receiptUid, serial.getReceivedDocumentUid());
            return;
        }

        if (serial.getIssuedDocumentUid() != null) {
            // A unit bought back: undoing that receipt gives it back to where it was, sold.
            serial.issue(serial.getIssuedDocumentUid(), null);
            serials.save(serial);
            return;
        }
        serials.delete(serial);
        log.debug("StockSerial removeReceived: deleted serial='{}' product={} receipt={}",
                serialNumber, productId, receiptUid);
    }

    // -------------------------------------------------------------------------
    // issue
    // -------------------------------------------------------------------------

    @Override
    public StockSerialDto issue(String uid, String issuedDocumentUid) {
        RequestContext.Principal principal = RequestContext.get();
        StockSerial serial = findAndAssertScope(uid, principal);

        if (serial.getSerialStatus() != SerialStatus.IN_STOCK) {
            throw new IllegalStateException(
                    "This serial number cannot be issued because it is not currently in stock "
                            + "(current status: " + serial.getSerialStatus() + ").");
        }
        serial.issue(issuedDocumentUid, principal.userId());
        serials.save(serial);
        return toDto(serial);
    }

    // -------------------------------------------------------------------------
    // returnSerial
    // -------------------------------------------------------------------------

    @Override
    public StockSerialDto returnSerial(String uid, Long locationId) {
        RequestContext.Principal principal = RequestContext.get();
        StockSerial serial = findAndAssertScope(uid, principal);

        if (serial.getSerialStatus() != SerialStatus.ISSUED) {
            throw new IllegalStateException(
                    "This serial number cannot be returned because it is not currently issued "
                            + "(current status: " + serial.getSerialStatus() + ").");
        }
        serial.returnSerial(locationId, principal.userId());
        serials.save(serial);
        return toDto(serial);
    }

    // -------------------------------------------------------------------------
    // restock
    // -------------------------------------------------------------------------

    @Override
    public StockSerialDto restock(String uid, Long locationId) {
        RequestContext.Principal principal = RequestContext.get();
        StockSerial serial = findAndAssertScope(uid, principal);

        if (serial.getSerialStatus() != SerialStatus.RETURNED) {
            throw new IllegalStateException(
                    "This serial number cannot be restocked because it is not in a returned state "
                            + "(current status: " + serial.getSerialStatus() + ").");
        }
        serial.restock(locationId, principal.userId());
        serials.save(serial);
        return toDto(serial);
    }

    // -------------------------------------------------------------------------
    // moveLocation
    // -------------------------------------------------------------------------

    @Override
    public StockSerialDto moveLocation(String uid, Long newLocationId) {
        RequestContext.Principal principal = RequestContext.get();
        StockSerial serial = findAndAssertScope(uid, principal);

        if (serial.getSerialStatus() == SerialStatus.ISSUED) {
            throw new IllegalStateException(
                    "This serial number cannot be moved to another location because it is currently issued.");
        }
        serial.moveLocation(newLocationId, principal.userId());
        serials.save(serial);
        return toDto(serial);
    }

    // -------------------------------------------------------------------------
    // ADR-0078: tracked units on sales, transfers and adjustments
    // -------------------------------------------------------------------------

    @Override
    public List<StockSerialDto> lockForSale(Long companyId, Long branchId, Long productId,
                                            String productName, List<String> serialNumbers) {
        Long shelf = locations.defaultLocationId(companyId, branchId);
        return lockAt(companyId, productId, productName, serialNumbers, shelf).stream()
                .map(StockSerialServiceImpl::toDto)
                .toList();
    }

    @Override
    public void issueSold(Long companyId, Long productId, String serialNumber, String documentUid,
                          Long actorId) {
        StockSerial serial = require(companyId, productId, serialNumber);
        if (serial.getSerialStatus() == SerialStatus.ISSUED
                && documentUid.equals(serial.getIssuedDocumentUid())) {
            return;
        }
        String onSale = serials.findLiveSaleUid(companyId, productId,
                SerialNumbers.normalise(serial.getSerialNumber())).orElse(null);
        if (!documentUid.equals(onSale)) {
            // Voided or returned before this ran (or re-posted long after): it is not on that sale.
            log.info("StockSerial issueSold: serial id={} is no longer on document {} - left as is",
                    serial.getId(), documentUid);
            return;
        }
        if (serial.getSerialStatus() != SerialStatus.IN_STOCK) {
            throw new IllegalStateException("IMEI / serial number " + serial.getSerialNumber()
                    + " is not in stock, so it could not be taken out.");
        }
        serial.issue(documentUid, actorId);
        serials.save(serial);
    }

    @Override
    public void restockSold(Long companyId, Long branchId, Long productId, String serialNumber,
                            Long actorId) {
        comeBack(companyId, branchId, productId, serialNumber,
                locations.defaultLocationId(companyId, branchId), actorId);
    }

    @Override
    public void quarantineSold(Long companyId, Long branchId, Long productId, String serialNumber,
                               Long actorId) {
        comeBack(companyId, branchId, productId, serialNumber,
                locations.findQuarantineLocationId(companyId, branchId)
                        .orElseThrow(() -> new IllegalStateException(
                                "This branch has no active quarantine location for its damaged "
                                        + "returns.")), actorId);
    }

    private void comeBack(Long companyId, Long branchId, Long productId, String serialNumber,
                          Long locationId, Long actorId) {
        StockSerial serial = require(companyId, productId, serialNumber);
        if (serial.getSerialStatus() == SerialStatus.IN_STOCK) {
            return;
        }
        serial.backInStock(branchId, locationId, actorId);
        serials.save(serial);
    }

    @Override
    public void moveUnits(Long companyId, Long productId, String productName,
                          List<String> serialNumbers, Long fromLocationId, Long toBranchId,
                          Long toLocationId, Long actorId) {
        for (StockSerial s : takeable(companyId, productId, productName, serialNumbers,
                fromLocationId)) {
            s.moveTo(toBranchId, toLocationId, actorId);
            serials.save(s);
        }
    }

    @Override
    public void removeUnits(Long companyId, Long productId, String productName,
                            List<String> serialNumbers, Long locationId, String documentUid,
                            Long actorId) {
        for (StockSerial s : takeable(companyId, productId, productName, serialNumbers, locationId)) {
            s.issue(documentUid, actorId);
            serials.save(s);
        }
    }

    @Override
    public void addUnits(Long companyId, Long branchId, Long locationId, Long productId,
                         List<String> serialNumbers, String documentUid, Long actorId) {
        assertReceivable(companyId, productId, serialNumbers);
        for (String number : serialNumbers) {
            record(companyId, branchId, locationId, productId, number, documentUid, actorId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public long countInStock(Long companyId, Long locationId, Long productId) {
        return serials.countInStockAtLocation(companyId, locationId, productId);
    }

    @Override
    public void assertReceivable(Long companyId, Long productId, List<String> serialNumbers) {
        if (serialNumbers.isEmpty()) {
            return;
        }
        for (StockSerial s : lockUnits(companyId, productId, serialNumbers).values()) {
            if (s.getSerialStatus() == SerialStatus.IN_STOCK) {
                throw alreadyInStock(s.getSerialNumber());
            }
        }
    }

    @Override
    public void assertStillAtBranch(Long companyId, Long branchId, Long productId,
                                    String productName, List<String> serialNumbers) {
        if (serialNumbers.isEmpty()) {
            return;
        }
        for (StockSerial s : lockUnits(companyId, productId, serialNumbers).values()) {
            boolean here = s.getSerialStatus() == SerialStatus.IN_STOCK
                    && branchId.equals(s.getBranchId());
            if (!here || isOnOpenSale(s)) {
                throw new ConflictException("This receipt cannot be voided because IMEI / serial number "
                        + s.getSerialNumber() + " (" + productName + ") has already left the branch.");
            }
        }
    }

    @Override
    public SerialStockStatusDto stockStatus(String productUid, String locationUid) {
        RequestContext.Principal p = requireBranch();
        Product product = trackedProduct(p, productUid);
        return statusAt(p, product, placeOf(p, locationUid));
    }

    private SerialStockStatusDto statusAt(RequestContext.Principal p, Product product, Long shelf) {
        BigDecimal onHand = onHands.findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        p.companyId(), p.branchId(), shelf, product.getId())
                .map(StockOnHand::getQuantity).orElse(BigDecimal.ZERO);
        return status(product, onHand, serials.countInStockAtLocation(
                p.companyId(), shelf, product.getId()));
    }

    @Override
    public SerialStockStatusDto register(RegisterSerialsRequest request) {
        RequestContext.Principal p = requireBranch();
        Product product = trackedProduct(p, request.productUid());
        List<String> numbers = SerialNumbers.clean(request.serialNumbers());
        if (numbers.isEmpty()) {
            throw new IllegalArgumentException("Enter at least one IMEI / serial number.");
        }
        Long shelf = placeOf(p, request.locationUid());
        // The on-hand row is the serialisation point: two people registering at once cannot both
        // use the last unit without a number. Rows of the places a number may be moved from are
        // locked too, all in one order.
        Map<Long, Long> places = new HashMap<>();   // location id -> branch id
        for (Object[] row : serials.findPlacesInStock(p.companyId(), product.getId(), numbers)) {
            places.put((Long) row[0], (Long) row[1]);
        }
        places.put(shelf, p.branchId());
        Map<Long, BigDecimal> stock = new HashMap<>();
        places.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e ->
                stock.put(e.getKey(), onHands.lockByCompanyBranchLocationProduct(
                                p.companyId(), e.getValue(), e.getKey(), product.getId())
                        .map(StockOnHand::getQuantity).orElse(BigDecimal.ZERO)));
        BigDecimal onHand = stock.get(shelf);
        long registered = serials.countInStockAtLocation(p.companyId(), shelf, product.getId());
        BigDecimal free = onHand.subtract(BigDecimal.valueOf(registered)).max(BigDecimal.ZERO);
        if (free.compareTo(BigDecimal.valueOf(numbers.size())) < 0) {
            throw new ConflictException("Only " + plain(free) + " unit(s) of " + product.getName()
                    + " in stock here have no IMEI / serial number, so " + numbers.size()
                    + " cannot be registered. Receive or adjust the stock first.");
        }
        Map<Long, List<String>> left = new HashMap<>();   // place -> numbers its units left behind
        Map<String, StockSerial> known = lockUnits(p.companyId(), product.getId(), numbers);
        known.forEach((number, s) -> {
            if (s.getSerialStatus() == SerialStatus.IN_STOCK) {
                if (!mayHaveLeft(s, shelf, stock)) {
                    throw alreadyInStock(number);
                }
                left.computeIfAbsent(s.getLocationId(), k -> new ArrayList<>()).add(number);
            } else if (serials.findLiveSaleUid(p.companyId(), product.getId(), number).isPresent()) {
                throw new ConflictException("IMEI / serial number " + number
                        + " was sold. Return the sale, or receive the item again if you bought it back.");
            }
        });
        left.forEach((place, itsNumbers) -> {
            long surplus = surplus(stock.get(place),
                    serials.countInStockAtLocation(p.companyId(), place, product.getId()));
            if (surplus < itsNumbers.size()) {
                throw alreadyInStock(itsNumbers.getFirst());
            }
        });
        for (String number : numbers) {
            StockSerial s = known.get(number);
            if (s != null && s.getSerialStatus() == SerialStatus.IN_STOCK) {
                s.moveTo(p.branchId(), shelf, p.userId());
                serials.save(s);
                continue;
            }
            record(p.companyId(), p.branchId(), shelf, product.getId(), number, null, p.userId());
        }
        audit.record(AuditEvent.of(AuditActions.STOCK_ADJUST, "products", product.getId(),
                        product.getUid())
                .detail(Map.of("action", "REGISTER_SERIALS",
                        "serialNumbers", String.join(", ", numbers),
                        "movedFromLocations", left.toString(),
                        "locationId", String.valueOf(shelf),
                        "branchId", String.valueOf(p.branchId()))));
        return status(product, onHand, registered + numbers.size());
    }

    /**
     * Whether a number in stock elsewhere may belong to a unit that left there unrecorded. Never one
     * on a sale, and never one a transfer named: that transfer says where the unit is.
     */
    private boolean mayHaveLeft(StockSerial s, Long shelf, Map<Long, BigDecimal> stock) {
        Long place = s.getLocationId();
        return place != null && !place.equals(shelf)
                && stock.containsKey(place)   // else it moved between the first look and the lock
                && !isInTransit(s.getCompanyId(), s.getBranchId(), place)
                && !isOnOpenSale(s)
                && !serials.wasTransferred(s.getCompanyId(), s.getProductId(),
                        SerialNumbers.normalise(s.getSerialNumber()));
    }

    @Override
    public SerialStockStatusDto retire(RetireSerialsRequest request) {
        RequestContext.Principal p = requireBranch();
        Product product = trackedProduct(p, request.productUid());
        List<String> numbers = SerialNumbers.clean(request.serialNumbers());
        if (numbers.isEmpty()) {
            throw new IllegalArgumentException("Enter at least one IMEI / serial number.");
        }
        if (request.reason() == null || request.reason().isBlank()) {
            throw new IllegalArgumentException("Enter the reason.");
        }
        Long shelf = placeOf(p, request.locationUid());
        Map<String, StockSerial> known = lockUnits(p.companyId(), product.getId(), numbers);
        for (String number : numbers) {
            StockSerial s = known.get(number);
            String unit = "IMEI / serial number " + number + " (" + product.getName() + ")";
            if (s == null) {
                throw new ConflictException(unit + " is not on file. Check the number.");
            }
            if (s.getSerialStatus() != SerialStatus.IN_STOCK) {
                throw new ConflictException(unit + " is not in stock, so there is nothing to remove.");
            }
            if (!p.branchId().equals(s.getBranchId())) {
                throw new ConflictException(unit
                        + " is on file at another branch. Switch to that branch to remove it.");
            }
            if (isOnOpenSale(s)) {
                throw onASale(number, product.getName());
            }
            if (isInTransit(p.companyId(), s.getBranchId(), s.getLocationId())) {
                throw new ConflictException(unit
                        + " is on a transfer that has not been received. Receive the transfer first.");
            }
            s.retire(p.userId());
            serials.save(s);
        }
        serials.flush();
        audit.record(AuditEvent.of(AuditActions.STOCK_ADJUST, "products", product.getId(),
                        product.getUid())
                .detail(Map.of("action", "RETIRE_SERIALS",
                        "serialNumbers", String.join(", ", numbers),
                        "reason", request.reason().strip(),
                        "branchId", String.valueOf(p.branchId()))));
        return statusAt(p, product, shelf);
    }

    /** The active branch's location to work on: the one asked for, or its default. */
    private Long placeOf(RequestContext.Principal p, String locationUid) {
        if (locationUid == null || locationUid.isBlank()) {
            return locations.defaultLocationId(p.companyId(), p.branchId());
        }
        StockLocation place = locations.resolveLocation(locationUid.strip(), p.companyId());
        if (!p.branchId().equals(place.getBranchId())) {
            throw new ForbiddenException("The selected location does not belong to this branch.");
        }
        if (isInTransit(p.companyId(), p.branchId(), place.getId())) {
            throw new IllegalArgumentException(
                    "Stock on its way cannot be worked on. Receive the transfer first.");
        }
        return place.getId();
    }

    private boolean isInTransit(Long companyId, Long branchId, Long locationId) {
        return locationId != null && locationId.equals(
                locations.findInTransitLocationId(companyId, branchId).orElse(null));
    }

    /**
     * The units on file, locked, by their number in the one spelling. A number with letters that is
     * not found is looked for once more in any letter case: it may have been recorded before the one
     * spelling existed. Digits only (an IMEI) never needs that second look.
     */
    private Map<String, StockSerial> lockUnits(Long companyId, Long productId, List<String> numbers) {
        List<String> asked = numbers.stream().map(SerialNumbers::normalise).toList();
        Map<String, StockSerial> found = new HashMap<>();
        serials.lockAll(companyId, productId, asked)
                .forEach(s -> found.put(SerialNumbers.normalise(s.getSerialNumber()), s));
        List<String> missing = asked.stream()
                .filter(n -> !found.containsKey(n) && hasLetters(n)).toList();
        if (!missing.isEmpty()) {
            serials.lockAllAnyCase(companyId, productId, missing).stream()
                    .sorted(IN_STOCK_FIRST)
                    .forEach(s -> found.putIfAbsent(SerialNumbers.normalise(s.getSerialNumber()), s));
        }
        return found;
    }

    private static final Comparator<StockSerial> IN_STOCK_FIRST =
            Comparator.comparing(s -> s.getSerialStatus() != SerialStatus.IN_STOCK);

    private static boolean hasLetters(String number) {
        return number != null && !number.equals(number.toLowerCase(Locale.ROOT));
    }

    /** The units, locked and proven to be in stock at {@code locationId}; else a user-safe refusal. */
    private List<StockSerial> lockAt(Long companyId, Long productId, String productName,
                                     List<String> numbers, Long locationId) {
        if (numbers.isEmpty()) {
            return List.of();
        }
        Map<String, StockSerial> known = lockUnits(companyId, productId, numbers);
        List<StockSerial> found = new ArrayList<>();
        for (String number : numbers) {
            StockSerial s = known.get(SerialNumbers.normalise(number));
            if (s == null) {
                throw new ConflictException("IMEI / serial number " + number + " is not on file for "
                        + productName + ". Check the number, or ask someone who can adjust stock to"
                        + " register it.");
            }
            if (s.getSerialStatus() != SerialStatus.IN_STOCK) {
                throw new ConflictException("IMEI / serial number " + number + " (" + productName
                        + ") is not in stock. It has already been sold or taken out.");
            }
            if (!locationId.equals(s.getLocationId())) {
                throw new ConflictException("IMEI / serial number " + number + " (" + productName
                        + ") is in stock at another place, not here. Transfer it first.");
            }
            found.add(s);
        }
        return found;
    }

    /** {@link #lockAt}, and not promised to a customer on a sale that has not reached stock yet. */
    private List<StockSerial> takeable(Long companyId, Long productId, String productName,
                                       List<String> numbers, Long locationId) {
        List<StockSerial> found = lockAt(companyId, productId, productName, numbers, locationId);
        for (StockSerial s : found) {
            if (isOnOpenSale(s)) {
                throw onASale(s.getSerialNumber(), productName);
            }
        }
        return found;
    }

    /**
     * Whether an in-stock unit is on a sale or a draft. A sale it already LEFT on does not count:
     * the unit came back since (bought back), and that sale is history.
     */
    private boolean isOnOpenSale(StockSerial s) {
        return serials.findLiveSaleUid(s.getCompanyId(), s.getProductId(),
                        SerialNumbers.normalise(s.getSerialNumber()))
                .filter(uid -> !uid.equals(s.getIssuedDocumentUid()))
                .isPresent();
    }

    private StockSerial require(Long companyId, Long productId, String serialNumber) {
        StockSerial s = find(companyId, productId, SerialNumbers.normalise(serialNumber), serialNumber);
        if (s == null) {
            throw new NotFoundException("IMEI / serial number " + serialNumber + " is not on file.");
        }
        return s;
    }

    /** By the standard spelling first; rows recorded before it existed keep the one they were keyed in. */
    private StockSerial find(Long companyId, Long productId, String normalised, String asGiven) {
        StockSerial s = serials.findByCompanyIdAndProductIdAndSerialNumber(
                companyId, productId, normalised).orElse(null);
        String raw = asGiven == null ? null : asGiven.strip();
        if (s == null && raw != null && !raw.equals(normalised)) {
            s = serials.findByCompanyIdAndProductIdAndSerialNumber(companyId, productId, raw)
                    .orElse(null);
        }
        return s != null || !hasLetters(normalised) ? s
                : serials.findAnyCase(companyId, productId, normalised).stream()
                        .min(IN_STOCK_FIRST).orElse(null);
    }

    private boolean isTracked(Long companyId, Long productId) {
        return products.findByCompanyIdAndId(companyId, productId)
                .map(Product::isSerialTracked).orElse(false);
    }

    private static ConflictException alreadyInStock(String number) {
        return new ConflictException("IMEI / serial number " + number + " is already in stock."
                + " If its unit is no longer there, remove the number at that branch on the Register"
                + " IMEI / Serial Numbers page.");
    }

    private static ConflictException onASale(String number, String productName) {
        return new ConflictException("IMEI / serial number " + number + " (" + productName
                + ") is on a sale or draft invoice. Search for the number to see which.");
    }

    private RequestContext.Principal requireBranch() {
        RequestContext.Principal p = RequestContext.get();
        if (p == null || p.companyId() == null || p.branchId() == null) {
            throw new ForbiddenException("Select a branch first.");
        }
        scopeGuard.assertCanActIn(p, p.companyId());
        return p;
    }

    private Product trackedProduct(RequestContext.Principal p, String productUid) {
        Product product = products.findByCompanyIdAndUid(p.companyId(), productUid)
                .orElseThrow(() -> new NotFoundException("Product not found."));
        if (!product.isSerialTracked()) {
            throw new IllegalArgumentException(product.getName()
                    + " is not tracked by serial number. Switch tracking on in the Product Master first.");
        }
        return product;
    }

    private static SerialStockStatusDto status(Product product, BigDecimal onHand, long registered) {
        return new SerialStockStatusDto(product.getUid(), product.getName(), onHand, registered,
                onHand.subtract(BigDecimal.valueOf(registered)).max(BigDecimal.ZERO),
                BigDecimal.valueOf(surplus(onHand, registered)));
    }

    /** Numbers on file beyond the stock on hand (a negative on-hand counts as none). */
    private static long surplus(BigDecimal onHand, long registered) {
        return BigDecimal.valueOf(registered).subtract(onHand.max(BigDecimal.ZERO))
                .setScale(0, java.math.RoundingMode.DOWN).max(BigDecimal.ZERO).longValue();
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    // -------------------------------------------------------------------------
    // reads
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public StockSerialDto getByUid(String uid) {
        RequestContext.Principal principal = RequestContext.get();
        StockSerial serial = findAndAssertScope(uid, principal);
        return toDto(serial);
    }

    @Override
    @Transactional(readOnly = true)
    public StockSerialDto lookup(Long companyId, Long productId, String serialNumber) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        StockSerial serial = find(companyId, productId, SerialNumbers.normalise(serialNumber),
                serialNumber);
        if (serial == null) {
            throw new NotFoundException(
                    "Serial number '" + serialNumber + "' was not found for the specified product.");
        }
        return toDto(serial);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<StockSerialDto> listAtLocation(Long companyId, Long locationId, Long productId,
                                                SerialStatus status, Pageable pageable) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        if (status != null) {
            return serials.findByCompanyIdAndLocationIdAndProductIdAndSerialStatus(
                            companyId, locationId, productId, status, pageable)
                    .map(StockSerialServiceImpl::toDto);
        }
        // status=null: fall back to IN_STOCK (the most common read-side use case);
        // callers that need all statuses should use listByProduct + filter client-side
        return serials.findByCompanyIdAndLocationIdAndProductIdAndSerialStatus(
                        companyId, locationId, productId, SerialStatus.IN_STOCK, pageable)
                .map(StockSerialServiceImpl::toDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<StockSerialDto> listByProduct(Long companyId, Long productId, Pageable pageable) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        return serials.findByCompanyIdAndProductId(companyId, productId, pageable)
                .map(StockSerialServiceImpl::toDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<StockSerialDto> listByProductUid(Long companyId, String productUid,
                                                  Pageable pageable) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        Long productId = products.findByCompanyIdAndUid(companyId, productUid)
                .map(p -> p.getId())
                .orElseThrow(() -> new NotFoundException("Product not found."));
        return serials.findByCompanyIdAndProductId(companyId, productId, pageable)
                .map(StockSerialServiceImpl::toDto);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private StockSerial findAndAssertScope(String uid, RequestContext.Principal principal) {
        StockSerial s = serials.findByUid(uid)
                .orElseThrow(() -> NotFoundException.of("StockSerial", uid));
        scopeGuard.assertCanActIn(principal, s.getCompanyId());
        return s;
    }

    private static StockSerialDto toDto(StockSerial s) {
        return new StockSerialDto(
                s.getId(), s.getUid(),
                s.getCompanyId(), s.getBranchId(), s.getLocationId(), s.getProductId(),
                s.getSerialNumber(), s.getSerialStatus(),
                s.getReceivedDocumentUid(), s.getIssuedDocumentUid(),
                s.getCreatedAt());
    }
}
