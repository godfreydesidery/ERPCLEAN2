package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.RegisterSerialsRequest;
import com.erp.modules.stock.domain.dto.RetireSerialsRequest;
import com.erp.modules.stock.domain.dto.SerialStockStatusDto;
import com.erp.modules.stock.domain.dto.StockSerialDto;
import com.erp.modules.stock.domain.enums.SerialStatus;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Serial number tracking operations (ADR-0028 D-7, FR-INVD-23..27).
 *
 * <p>Each serial maps one-to-one with a physical unit. Status transitions:
 * IN_STOCK → ISSUED (on delivery/sale) → RETURNED → IN_STOCK (on restock).
 */
public interface StockSerialService {

    /**
     * Record a new serial as IN_STOCK at the given location.
     * Called by the receipt handler for serial-tracked products.
     *
     * @param companyId           tenant
     * @param branchId            branch
     * @param locationId          receiving location
     * @param productId           product
     * @param serialNumber        unique serial number within (company, product)
     * @param receivedDocumentUid source document uid (goods receipt uid)
     * @param actorId             user performing the action
     * @return DTO of the created serial record
     */
    StockSerialDto record(Long companyId, Long branchId, Long locationId, Long productId,
                           String serialNumber, String receivedDocumentUid, Long actorId);

    /**
     * Reverse a prior serial receipt (D-2 — Goods Receipt void symmetry): deletes the
     * {@code stock_serials} row IF AND ONLY IF it exists, is still {@code IN_STOCK}, and was
     * received by this exact document (natural-key + status + provenance guard). A serial that has
     * already moved on (ISSUED/RETURNED) — or was received by a different document — is left alone
     * and a WARN is logged; the qty/GL reversal must never be poisoned by a stale/moved serial.
     *
     * @param companyId   tenant
     * @param productId   product
     * @param serialNumber the serial number (natural key component with company+product)
     * @param receiptUid  the goods-receipt uid that must match {@code received_document_uid}
     */
    void removeReceived(Long companyId, Long productId, String serialNumber, String receiptUid);

    /**
     * Issue a serial (sale/delivery): ISSUED + clear location.
     *
     * @param uid                serial uid
     * @param issuedDocumentUid  the delivery / sale document uid
     */
    StockSerialDto issue(String uid, String issuedDocumentUid);

    /**
     * Return a serial: set RETURNED + restore location.
     *
     * @param uid        serial uid
     * @param locationId location to which the serial is returned
     */
    StockSerialDto returnSerial(String uid, Long locationId);

    /**
     * Restock a returned serial: back to IN_STOCK at given location.
     *
     * @param uid        serial uid
     * @param locationId stock location
     */
    StockSerialDto restock(String uid, Long locationId);

    /**
     * Move a serial to a new location (transfer — FR-INVD-26).
     *
     * @param uid           serial uid
     * @param newLocationId destination location id
     */
    StockSerialDto moveLocation(String uid, Long newLocationId);

    // ---------------------------------------------------------------------
    // ADR-0078: tracked units on sales, transfers and adjustments
    // ---------------------------------------------------------------------

    /**
     * Checks that every number is in stock where the branch sells from (its default location) and
     * locks the units until the caller's transaction ends. Throws a user-safe conflict naming the
     * first number that is not. {@code serialNumbers} must already be cleaned.
     */
    List<StockSerialDto> lockForSale(Long companyId, Long branchId, Long productId,
                                     String productName, List<String> serialNumbers);

    /**
     * A unit leaves on a sale or delivery. Runs from the outbox, so scope and actor are explicit.
     * Does nothing when the unit already left on that document, or when the sale has since been
     * voided or returned.
     */
    void issueSold(Long companyId, Long productId, String serialNumber, String documentUid,
                   Long actorId);

    /**
     * A sold unit came back damaged (ADR-0080): in stock at the branch's quarantine location, where
     * it cannot be sold. Does nothing when it is already in stock.
     */
    void quarantineSold(Long companyId, Long branchId, Long productId, String serialNumber,
                        Long actorId);

    /**
     * A sold unit is back at the branch's default location (void or return). Does nothing when it is
     * already in stock.
     */
    void restockSold(Long companyId, Long branchId, Long productId, String serialNumber,
                     Long actorId);

    /**
     * Moves units from one location to another, now, in the caller's transaction (transfers).
     * Refused when one is not in stock at the source or is on a sale.
     */
    void moveUnits(Long companyId, Long productId, String productName, List<String> serialNumbers,
                   Long fromLocationId, Long toBranchId, Long toLocationId, Long actorId);

    /** Units leave stock for another reason (an adjustment); same refusals as {@link #moveUnits}. */
    void removeUnits(Long companyId, Long productId, String productName, List<String> serialNumbers,
                     Long locationId, String documentUid, Long actorId);

    /** Units come into stock for another reason (an adjustment). Refused when already in stock. */
    void addUnits(Long companyId, Long branchId, Long locationId, Long productId,
                  List<String> serialNumbers, String documentUid, Long actorId);

    /** How many units with a number are in stock at a location. */
    long countInStock(Long companyId, Long locationId, Long productId);

    /** Refuses numbers that are already in stock (a goods receipt being keyed). */
    void assertReceivable(Long companyId, Long productId, List<String> serialNumbers);

    /**
     * Refuses to undo a goods receipt when one of its units has already been sold or moved to
     * another branch.
     */
    void assertStillAtBranch(Long companyId, Long branchId, Long productId, String productName,
                             List<String> serialNumbers);

    /**
     * Units with and without a number at one location of the active branch.
     *
     * @param locationUid null = the branch's default location
     */
    SerialStockStatusDto stockStatus(String productUid, String locationUid);

    /**
     * Gives numbers to units already on the shelf of the active branch; never beyond stock on hand.
     * A number still on file at another place is moved here only when that place has more numbers
     * than stock, which proves its unit left without being recorded.
     */
    SerialStockStatusDto register(RegisterSerialsRequest request);

    /**
     * Takes numbers off file at the active branch because their units are no longer here. No quantity
     * moves and nothing is posted. Refused for a unit on a sale, a delivery or a draft.
     */
    SerialStockStatusDto retire(RetireSerialsRequest request);

    /**
     * Look up a serial by uid.
     */
    StockSerialDto getByUid(String uid);

    /**
     * Look up a serial by (company, product, serialNumber).
     */
    StockSerialDto lookup(Long companyId, Long productId, String serialNumber);

    /**
     * Paged list of serials at a location for a product (filtered by status if provided).
     *
     * @param status nullable — if null, all statuses are returned
     */
    Page<StockSerialDto> listAtLocation(Long companyId, Long locationId, Long productId,
                                         SerialStatus status, Pageable pageable);

    /**
     * Full history paged list by product (FR-INVD-27).
     */
    Page<StockSerialDto> listByProduct(Long companyId, Long productId, Pageable pageable);

    /**
     * Full history paged list by product uid (FR-INVD-27).
     * Resolves uid → internal id internally; throws NotFoundException if not found.
     */
    Page<StockSerialDto> listByProductUid(Long companyId, String productUid, Pageable pageable);
}
