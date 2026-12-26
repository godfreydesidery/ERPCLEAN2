package com.erp.modules.sales.service;

import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.sales.domain.dto.SaleVoidedPayload;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.modules.sales.domain.dto.SoldSerialDto;
import com.erp.modules.sales.domain.entity.DeliveryLine;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Which exact units (IMEI / serial numbers) a sale hands over, and the warranty on them (ADR-0078).
 *
 * <p>Everything here acts only on products tracked by serial number. For any other product each
 * method returns at once, so a company that tracks nothing sells exactly as before.
 */
public interface SoldSerialService {

    /** Whether each unit of the product must be named when it is sold. */
    static boolean isTracked(Product product) {
        return product != null && product.isSerialTracked() && product.isStockable();
    }

    /**
     * Puts units on a draft line, replacing any there: each must be in stock where the branch sells
     * from and on no other sale. An empty list clears them. Refused for an untracked product.
     */
    void setOnDraftLine(SalesInvoice invoice, SalesInvoiceLine line, Product product,
                        List<String> serialNumbers);

    /** After a draft line's quantity changed: numbers that no longer match it are cleared. */
    void onDraftQuantityChanged(SalesInvoiceLine line);

    /** Drops the numbers of draft lines about to be deleted. */
    void clearDraftLines(Long companyId, Collection<SalesInvoiceLine> lines);

    /**
     * The gate at finalise: every tracked line names one in-stock unit per base unit, and no kit or
     * recipe contains a tracked item. Copies the warranty. Returns the numbers per line id.
     */
    Map<Long, List<String>> finaliseLines(SalesInvoice invoice, List<SalesInvoiceLine> lines,
                                          LocalDate soldOn);

    /** Releases every unit still live on a voided invoice; null when there are none. */
    List<SaleVoidedPayload.SerialUnits> releaseVoided(SalesInvoice invoice,
                                                      List<SalesInvoiceLine> lines);

    /**
     * Releases the units a POS return names. A line sold with numbers needs one live number per unit
     * returned; null for a line sold without any.
     */
    List<String> releaseReturned(SalesInvoiceLine line, BigDecimal qtyReturnedBase,
                                 List<String> serialNumbers, String returnUid);

    /** Names the units going out on a delivery line; null for an untracked product. */
    List<String> sellOnDelivery(DeliveryLine line, Product product, List<String> serialNumbers,
                                LocalDate deliveredOn);

    /** {@link #releaseReturned} for a sales return against a delivery. */
    List<String> releaseDelivered(DeliveryLine line, BigDecimal qtyReturnedBase,
                                  List<String> serialNumbers, String returnUid);

    /** Fills in which lines need numbers, and the numbers on them. */
    List<SalesInvoiceLineDto> describe(Long companyId, List<SalesInvoiceLineDto> lines);

    /** The units on delivery lines, by delivery line id. */
    Map<Long, List<SoldSerialDto>> onDeliveryLines(Long companyId, Collection<Long> deliveryLineIds);

    /** The units still with the customer, by invoice line id. */
    Map<Long, List<String>> liveOnInvoiceLines(Long companyId, Collection<Long> lineIds);

    /** Which of these products are tracked by serial number. */
    java.util.Set<Long> trackedAmong(Long companyId, Collection<Long> productIds);
}
