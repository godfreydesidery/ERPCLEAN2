package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.BatchChoicesDto;
import com.erp.modules.sales.domain.dto.DeliveryLineDto;
import com.erp.modules.sales.domain.dto.LineBatchRequest;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.modules.sales.domain.entity.DeliveryLine;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/**
 * Which batches a sale is made from (ADR-0083). Everything here acts only on products that have a
 * batch in stock; any other product sells exactly as before.
 */
public interface SoldBatchService {

    /**
     * Sets the batches of a draft line, replacing any there. An empty list means automatic; naming a
     * manager then plans the line at once, so the approval is kept with the batches it covers.
     */
    void setOnDraftLine(SalesInvoice invoice, SalesInvoiceLine line, List<LineBatchRequest> picked,
                        String expiredAuthorisedByUid);

    /** The quantity changed or the line goes: its batches no longer apply. */
    void clearDraftLines(Long companyId, Collection<SalesInvoiceLine> lines);

    /** The gate at finalise: fixes every line's batches and refuses expired stock nobody approved. */
    void finaliseLines(SalesInvoice invoice, List<SalesInvoiceLine> lines, LocalDate soldOn);

    /** Fixes the batches of one delivery's lines, in line order; {@code picks} matches {@code lines}. */
    void sellOnDelivery(List<DeliveryLine> lines, List<Pick> picks);

    /** What the user asked for on one delivery line. */
    record Pick(List<LineBatchRequest> batches, String expiredAuthorisedByUid) {
    }

    /** Adds the batches to invoice lines. */
    List<SalesInvoiceLineDto> describe(Long companyId, List<SalesInvoiceLineDto> lines);

    /** Adds the batches to delivery lines. */
    List<DeliveryLineDto> describeDelivery(Long companyId, List<DeliveryLineDto> lines);

    /** The batches of a product at a location (null = where the active branch sells from). */
    BatchChoicesDto choices(String productUid, String locationUid);
}
