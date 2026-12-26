package com.erp.modules.stock.service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Takes the IMEI / serial numbers named on a sale, delivery, void or return out of stock, or puts
 * them back, for the outbox handlers (ADR-0078). Each number is written on its own through
 * {@link TrackingWriteIsolator}: a number that cannot be written never undoes the stock and cost
 * postings of the document, and is listed on Posting Exceptions with a re-post, exactly like a
 * failed number on a goods receipt (G-12). A document without numbers does nothing here.
 */
@Component
public class SoldSerialStockWriter {

    /** {@code args.op} of a posting exception; a goods receipt's exception carries none. */
    static final String OP_ISSUE = "ISSUE";
    static final String OP_RESTOCK = "RESTOCK";
    static final String OP_QUARANTINE = "QUARANTINE";

    private static final Logger log = LoggerFactory.getLogger(SoldSerialStockWriter.class);

    private final StockSerialService serials;
    private final TrackingWriteIsolator isolator;
    private final InventoryGlPoster glPoster;

    public SoldSerialStockWriter(StockSerialService serials, TrackingWriteIsolator isolator,
                                 InventoryGlPoster glPoster) {
        this.serials = serials;
        this.isolator = isolator;
        this.glPoster = glPoster;
    }

    /** What the numbers belong to: the event, its branch and the document shown to users. */
    public record Source(String eventUid, Long companyId, Long branchId, LocalDate date,
                         String documentUid, String documentNumber) {
    }

    /** The units left with the customer on {@code source}'s document. */
    public void issue(Source source, Long productId, List<String> serialNumbers) {
        write(source, OP_ISSUE, productId, serialNumbers);
    }

    /** The units came back to the branch's default location. */
    public void restock(Source source, Long productId, List<String> serialNumbers) {
        write(source, OP_RESTOCK, productId, serialNumbers);
    }

    /** The units came back damaged: in stock at the branch's quarantine location, never for sale. */
    public void quarantine(Source source, Long productId, List<String> serialNumbers) {
        write(source, OP_QUARANTINE, productId, serialNumbers);
    }

    /** One write, shared with the Posting Exceptions re-post. */
    static void apply(StockSerialService serials, String op, Long companyId, Long branchId,
                      Long productId, String serialNumber, String documentUid) {
        if (OP_QUARANTINE.equals(op)) {
            serials.quarantineSold(companyId, branchId, productId, serialNumber, null /* SYSTEM */);
        } else if (OP_RESTOCK.equals(op)) {
            serials.restockSold(companyId, branchId, productId, serialNumber, null /* SYSTEM */);
        } else {
            serials.issueSold(companyId, productId, serialNumber, documentUid, null /* SYSTEM */);
        }
    }

    private void write(Source s, String op, Long productId, List<String> serialNumbers) {
        if (serialNumbers == null || serialNumbers.isEmpty()) {
            return;
        }
        for (String number : serialNumbers) {
            String key = TrackingWriteIsolator.key(s.eventUid(),
                    op + "|" + productId + "|" + number);
            RuntimeException failed = isolator.attempt(key, () -> apply(serials, op, s.companyId(),
                    s.branchId(), productId, number, s.documentUid()));
            if (failed == null) {
                continue;
            }
            log.warn("Serial {} of product {} not written ({}) for document {}: {}", number, productId,
                    op, s.documentUid(), failed.getMessage());
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("type", "SERIAL");
            args.put("op", op);
            args.put("idempotencyKey", key);
            args.put("productId", productId);
            args.put("serialNumber", number);
            glPoster.flagTrackingWriteFailure(s.companyId(), s.branchId(), s.date(), s.documentUid(),
                    s.documentNumber(), args, failed);
        }
    }
}
