package com.erp.modules.sales.service;

import com.erp.modules.gl.domain.dto.FiscalPeriodDto;
import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDraft.LineDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.domain.enums.PeriodStatus;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingSafeInvoker;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.sales.domain.dto.PosCashMovedPayload;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.SalesInvoicePaymentRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADR-0076 D-4: moves a late-posted offline sale's CASH out of its shift's cash over/short.
 *
 * <p>The shift was closed before the sale reached the server, so its cash was counted without the
 * sale in "expected" and the difference became cash over. Booking the sale debits Cash again; this
 * one journal takes that cash back out, so Cash stays as counted and the over turns into revenue:
 * <pre>
 *   DR POS_CASH_OVER   up to the shift's remaining over
 *   DR POS_CASH_SHORT  any remainder (money that was never in the drawer shows as a shortage)
 *   CR CASH            the sale's net cash tenders
 * </pre>
 * Dated the shift's close date, source {@code POS_VARIANCE} / the invoice uid. The remaining over is
 * derived, not stored: the shift's positive variance less the cash of late sales already posted into
 * it. A {@code POS.CASH.MOVED} (VARIANCE) event lets the cash book mirror the cash leg, so the cash
 * book nets to zero for the sale (its SALE_TENDER in, this cash out). Mobile money and card are not
 * reclassed: they never entered the drawer.
 *
 * <p>Runs in the caller's transaction ({@code MANDATORY}): the invoice, the reclass and the review
 * acknowledgement commit together. When the close date is in a CLOSED accounting period the journal
 * goes to the GL posting exceptions instead, like the sale's own posting (ADR-0076 Consequences).
 */
@Component
public class LateOfflineSaleCashReclass {

    private static final Logger log = LoggerFactory.getLogger(LateOfflineSaleCashReclass.class);

    /** What was (or would be) moved; all amounts zero when the sale had no cash. */
    public record Result(BigDecimal cashAmount, BigDecimal fromOverAmount, BigDecimal toShortAmount,
                         String journalUid, boolean glPending) {
        static Result none() {
            return new Result(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, null, false);
        }
    }

    private final SalesInvoicePaymentRepository payments;
    private final GLConfigResolver glConfig;
    private final GLPostingService glPosting;
    private final GLPostingSafeInvoker glInvoker;
    private final FiscalCalendarService fiscalCalendar;
    private final CompanyRepository companies;
    private final CompanyCalendar calendar;
    private final OutboxPublisher outbox;
    private final AuditService audit;
    /** ADR-0085 D-7: cash tips that came with a late restaurant sale. */
    private final RestaurantTipStore tips;

    public LateOfflineSaleCashReclass(SalesInvoicePaymentRepository payments,
                                      GLConfigResolver glConfig, GLPostingService glPosting,
                                      GLPostingSafeInvoker glInvoker,
                                      FiscalCalendarService fiscalCalendar,
                                      CompanyRepository companies, CompanyCalendar calendar,
                                      OutboxPublisher outbox, AuditService audit,
                                      RestaurantTipStore tips) {
        this.tips = tips;
        this.payments = payments;
        this.glConfig = glConfig;
        this.glPosting = glPosting;
        this.glInvoker = glInvoker;
        this.fiscalCalendar = fiscalCalendar;
        this.companies = companies;
        this.calendar = calendar;
        this.outbox = outbox;
        this.audit = audit;
    }

    /**
     * The split of {@code cash} between the shift's remaining over and a shortage (D-4). Pure, so
     * the ordering rule is unit-testable on its own.
     *
     * @param variance        the shift's counted variance (counted − expected); may be null
     * @param alreadyReclassed cash of late sales already moved out of this shift's over
     * @param cash            this sale's net cash
     * @return {@code [fromOver, toShort]}
     */
    static BigDecimal[] split(BigDecimal variance, BigDecimal alreadyReclassed, BigDecimal cash) {
        BigDecimal over = variance == null ? BigDecimal.ZERO : variance.max(BigDecimal.ZERO);
        BigDecimal used = alreadyReclassed == null ? BigDecimal.ZERO : alreadyReclassed;
        BigDecimal remaining = over.subtract(used).max(BigDecimal.ZERO);
        BigDecimal fromOver = cash.min(remaining);
        return new BigDecimal[] {fromOver, cash.subtract(fromOver)};
    }

    /** The invoice's net cash tenders (amount less change), as the sale journal debits them. */
    BigDecimal cashOf(SalesInvoice invoice) {
        return payments.findByInvoiceId(invoice.getId()).stream()
                .filter(p -> p.getTenderType() == TenderType.CASH)
                .map(p -> p.getChangeAmount() != null
                        ? p.getAmount().subtract(p.getChangeAmount()) : p.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Posts the reclass for {@code invoice}, just booked into the closed {@code session}. Refuses
     * (409, the whole post rolls back) when the over/short accounts are not set up.
     *
     * <p>Cash tips that came with the sale (ADR-0085) are moved by a journal of their own: voiding
     * the sale reverses the sale's journal only, because the tip stays.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Result reclass(PosSession session, SalesInvoice invoice) {
        BigDecimal cash = cashOf(invoice);
        var tip = tips.lateCashTipsOf(session, invoice.getId());
        if (cash.signum() <= 0 && tip.cash().signum() <= 0) {
            return Result.none();
        }
        Long companyId = session.getCompanyId();
        BigDecimal already = payments.sumReclassedLateCashByPosSession(companyId, session.getId(),
                session.getClosedAt(), invoice.getId())
                .add(tips.reclassedLateCashTips(session, invoice.getId()));

        Result sale = cash.signum() <= 0 ? Result.none()
                : move(session, invoice, cash, already, invoice.getUid());
        if (tip.cash().signum() <= 0) {
            return sale;
        }
        Result tipped = move(session, invoice, tip.cash(), already.add(sale.cashAmount()),
                tip.firstUid());
        return new Result(sale.cashAmount().add(tipped.cashAmount()),
                sale.fromOverAmount().add(tipped.fromOverAmount()),
                sale.toShortAmount().add(tipped.toShortAmount()),
                sale.journalUid() == null ? tipped.journalUid() : sale.journalUid(),
                sale.glPending() || tipped.glPending());
    }

    /** One journal out of over/short; {@code sourceRef} is the invoice's uid, or a tip's. */
    private Result move(PosSession session, SalesInvoice invoice, BigDecimal cash,
                        BigDecimal already, String sourceRef) {
        Long companyId = session.getCompanyId();
        boolean tip = !sourceRef.equals(invoice.getUid());
        BigDecimal[] parts = split(session.getVarianceAmount(), already, cash);
        BigDecimal fromOver = parts[0];
        BigDecimal toShort = parts[1];

        JournalEntryDraft draft = draft(session, invoice, cash, fromOver, toShort, sourceRef);
        LocalDate postingDate = draft.postingDate();
        JournalEntryDto journal;
        boolean pending = false;
        if (isClosedPeriod(companyId, postingDate)) {
            // Same as the sale's own posting: it waits in the GL posting exceptions until the
            // period is reopened (recorded by the invoker in a transaction of its own).
            journal = glInvoker.postInNewTx(draft);
            pending = journal == null;
        } else {
            try {
                journal = glPosting.post(draft);
            } catch (RuntimeException ex) {
                log.warn("Late offline sale cash reclass failed for company={} session={}: {}",
                        companyId, session.getSessionNumber(), ex.toString());
                throw new ConflictException("This sale could not be posted because its cash could"
                        + " not be moved out of cash over/short in the accounts. Ask your accountant"
                        + " to check the till over/short and cash accounts, then try again.");
            }
        }

        if (journal != null) {
            // The cash book keeps one row per source, so a tip's move goes under its own journal.
            outbox.publish(DomainEventType.POS_CASH_MOVED, DomainEventType.AGG_POS_SESSION,
                    session.getId(), session.getUid(), companyId, session.getBranchId(),
                    new PosCashMovedPayload(PosCashMovedPayload.KIND_VARIANCE,
                            tip ? journal.uid() : invoice.getUid(), journal.uid(),
                            (tip ? "Late tip " : "Late sale ") + invoice.getInvoiceNumber()
                                    + " out of over/short " + session.getSessionNumber()));
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("sessionUid", session.getUid());
        detail.put("sessionNumber", session.getSessionNumber());
        detail.put("invoiceNumber", invoice.getInvoiceNumber());
        detail.put("of", tip ? "TIPS" : "SALE");
        detail.put("cash", cash.toPlainString());
        detail.put("fromCashOver", fromOver.toPlainString());
        detail.put("toCashShort", toShort.toPlainString());
        detail.put("postingDate", postingDate.toString());
        detail.put("journalUid", journal == null ? "" : journal.uid());
        detail.put("glPending", pending);
        audit.record(AuditEvent.of(AuditActions.POS_OFFLINE_CASH_RECLASS, "sales_invoices",
                invoice.getId(), invoice.getUid()).detail(detail));
        return new Result(cash, fromOver, toShort, journal == null ? null : journal.uid(), pending);
    }

    private JournalEntryDraft draft(PosSession session, SalesInvoice invoice, BigDecimal cash,
                                    BigDecimal fromOver, BigDecimal toShort,
                                    String sourceRef) {
        Long companyId = session.getCompanyId();
        String currency;
        Long cashAcct;
        Long overAcct = null;
        Long shortAcct = null;
        try {
            currency = companies.findScopedById(companyId)
                    .map(c -> c.getBaseCurrency()).orElse("TZS");
            cashAcct = glConfig.resolve(companyId, GlConfigKey.CASH).getId();
            if (fromOver.signum() > 0) {
                overAcct = glConfig.resolve(companyId, GlConfigKey.POS_CASH_OVER).getId();
            }
            if (toShort.signum() > 0) {
                shortAcct = glConfig.resolve(companyId, GlConfigKey.POS_CASH_SHORT).getId();
            }
        } catch (RuntimeException ex) {
            log.warn("Late offline sale cash reclass: accounts unresolved for company={}: {}",
                    companyId, ex.toString());
            throw new ConflictException("This sale could not be posted because the till over/short"
                    + " accounts are not set up. Ask your accountant to set the cash over and cash"
                    + " short accounts in the General Ledger settings, then try again.");
        }
        List<LineDraft> lines = new ArrayList<>();
        if (overAcct != null) {
            lines.add(new LineDraft(overAcct, fromOver, BigDecimal.ZERO, currency,
                    "Late sale out of POS cash over"));
        }
        if (shortAcct != null) {
            lines.add(new LineDraft(shortAcct, toShort, BigDecimal.ZERO, currency,
                    "Late sale cash not in the drawer"));
        }
        lines.add(new LineDraft(cashAcct, BigDecimal.ZERO, cash, currency,
                "Late sale cash already counted"));
        // Dated the shift's close date: the cash was counted (and the over arose) on that day.
        LocalDate postingDate = calendar.dateOf(companyId, session.getClosedAt());
        Long actor = RequestContext.get() == null ? null : RequestContext.get().userId();
        return new JournalEntryDraft(companyId, session.getBranchId(), postingDate,
                "Late offline sale " + invoice.getInvoiceNumber() + " into shift "
                        + session.getSessionNumber(),
                JournalSourceType.POS_VARIANCE, sourceRef, null, actor, List.copyOf(lines));
    }

    private boolean isClosedPeriod(Long companyId, LocalDate day) {
        for (FiscalPeriodDto p : fiscalCalendar.listPeriods(companyId)) {
            if (!day.isBefore(p.startDate()) && !day.isAfter(p.endDate())) {
                return p.status() == PeriodStatus.CLOSED;
            }
        }
        return false;
    }
}
