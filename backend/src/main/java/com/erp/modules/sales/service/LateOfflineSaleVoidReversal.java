package com.erp.modules.sales.service;

import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.sales.domain.dto.PosCashMovedPayload;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.RequestContext;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADR-0076 (G-15): voiding a late offline sale undoes its cash reclass.
 *
 * <p>Booking the sale into its closed shift posted DR cash over/short, CR Cash
 * ({@link LateOfflineSaleCashReclass}). The void reverses the sale's own journal (CR Cash again),
 * so without this the reclass stayed and Cash was credited twice for money that was only debited
 * once; and the shift's "late synced sales" figures (FINALISED only) no longer listed the sale
 * while its cash was still moved out of the over. This reverses the reclass with a NEW posting
 * (never an update) dated today, tells the cash book to mirror it, and audits it. After it the
 * shift's cash over/short is what it was before the sale was posted, which is what the figures
 * (variance less the cash of finalised late sales) show.
 *
 * <p>Runs in the void's transaction ({@code MANDATORY}). A reversal the ledger refuses fails the
 * void with a friendly message rather than leaving Cash out by the sale's cash. A sale whose
 * reclass never posted (no cash, or still waiting in Posting Exceptions for a closed period) has
 * nothing to reverse here.
 */
@Component
public class LateOfflineSaleVoidReversal {

    private static final Logger log = LoggerFactory.getLogger(LateOfflineSaleVoidReversal.class);

    private final PosSessionRepository sessions;
    private final GLPostingService glPosting;
    private final CompanyCalendar calendar;
    private final OutboxPublisher outbox;
    private final AuditService audit;

    public LateOfflineSaleVoidReversal(PosSessionRepository sessions, GLPostingService glPosting,
                                       CompanyCalendar calendar, OutboxPublisher outbox,
                                       AuditService audit) {
        this.sessions = sessions;
        this.glPosting = glPosting;
        this.calendar = calendar;
        this.outbox = outbox;
        this.audit = audit;
    }

    /**
     * @param invoice the invoice being voided (already marked VOID by the caller is fine)
     * @return true when a reclass was found and reversed
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean reverseIfLate(SalesInvoice invoice) {
        if (invoice.getPosSessionId() == null || invoice.getSyncedAt() == null) {
            return false;
        }
        PosSession session = sessions
                .findByCompanyIdAndId(invoice.getCompanyId(), invoice.getPosSessionId())
                .orElse(null);
        if (session == null || session.getClosedAt() == null
                || !invoice.getSyncedAt().isAfter(session.getClosedAt())) {
            return false;   // not a late sale: it reached the server while its shift was open
        }
        Optional<JournalEntryDto> reclass = glPosting.findLiveEntry(invoice.getCompanyId(),
                JournalSourceType.POS_VARIANCE, invoice.getUid());
        if (reclass.isEmpty()) {
            log.info("Late sale {} voided with no live cash reclass to reverse (no cash, or still "
                    + "in Posting Exceptions)", invoice.getInvoiceNumber());
            return false;
        }
        Long actor = RequestContext.get() == null ? null : RequestContext.get().userId();
        JournalEntryDto reversal;
        try {
            reversal = glPosting.postReversal(reclass.get().uid(),
                    calendar.today(invoice.getCompanyId()), JournalSourceType.POS_VARIANCE,
                    invoice.getUid(), actor,
                    "late sale " + invoice.getInvoiceNumber() + " voided");
        } catch (RuntimeException ex) {
            log.warn("Late sale {} void: cash reclass reversal failed: {}",
                    invoice.getInvoiceNumber(), ex.toString());
            throw new ConflictException("This sale could not be voided because its cash could not"
                    + " be moved back into the shift's cash over/short in the accounts. Ask your"
                    + " accountant to check the till over/short and cash accounts and that the"
                    + " accounting period is open, then try again.");
        }
        outbox.publish(DomainEventType.POS_CASH_MOVED, DomainEventType.AGG_POS_SESSION,
                session.getId(), session.getUid(), invoice.getCompanyId(), session.getBranchId(),
                new PosCashMovedPayload(PosCashMovedPayload.KIND_VARIANCE_REVERSAL,
                        invoice.getUid(), reversal.uid(), "Late sale " + invoice.getInvoiceNumber()
                                + " voided, back into over/short " + session.getSessionNumber()));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("sessionUid", session.getUid());
        detail.put("sessionNumber", session.getSessionNumber());
        detail.put("invoiceNumber", invoice.getInvoiceNumber());
        detail.put("reclassJournalUid", reclass.get().uid());
        detail.put("reversalJournalUid", reversal.uid());
        audit.record(AuditEvent.of(AuditActions.POS_OFFLINE_CASH_RECLASS_REVERSED,
                "sales_invoices", invoice.getId(), invoice.getUid()).detail(detail));
        return true;
    }
}
