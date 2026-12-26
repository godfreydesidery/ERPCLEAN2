package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesSettings;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.SalesSettingsRepository;
import com.erp.modules.stock.service.StockLocationService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.time.CompanyCalendar;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/**
 * The rules for taking items back on a LATER shift than the one that sold them, and for goods that
 * come back damaged (ADR-0080). Kept apart from {@link PosSaleReturnServiceImpl} so the same-shift
 * return of ADR-0072 stays readable on its own.
 *
 * <p>Off until the company sets a number of days ({@code sales_settings.pos_return_days}): with NULL
 * or 0 the till's {@code sessionUid} is ignored and ADR-0072's same-shift rule applies untouched.
 */
@Component
public class PosLaterShiftReturnPolicy {

    static final String NO_QUARANTINE =
            "This branch has no quarantine location for damaged goods. Ask an administrator to add "
            + "one under Stock Locations, or return the items as sellable.";

    private final SalesSettingsRepository settings;
    private final PosSessionRepository    sessions;
    private final CompanyCalendar         calendar;
    private final StockLocationService    stockLocations;

    public PosLaterShiftReturnPolicy(SalesSettingsRepository settings,
                                     PosSessionRepository sessions,
                                     CompanyCalendar calendar,
                                     StockLocationService stockLocations) {
        this.settings       = settings;
        this.sessions       = sessions;
        this.calendar       = calendar;
        this.stockLocations = stockLocations;
    }

    /**
     * The session the refund should be paid from, when the till names another one than the sale's.
     *
     * @return that session, or {@code null} when the company has not switched later-shift returns on,
     *         so ADR-0072's same-shift rule applies
     */
    PosSession laterShift(SalesInvoice inv, String sessionUid) {
        if (daysAllowed(inv.getCompanyId()) == 0) {
            return null;
        }
        return sessions.findByUid(sessionUid)
                .filter(s -> s.getCompanyId().equals(inv.getCompanyId()))
                .orElseThrow(() -> new ConflictException(
                        "Your till session could not be found. Open a till session, then return the "
                                + "items."));
    }

    /** Why {@code pay} cannot take this sale's items back, or null when it can. */
    String blockedReason(SalesInvoice inv, PosSession pay) {
        if (!pay.getBranchId().equals(inv.getBranchId())) {
            return "This sale was made at another branch. Its items can only be returned there.";
        }
        if (pay.getStatus() != PosSessionStatus.OPEN) {
            return "Your till session is closed. Open a till session, then return the items.";
        }
        int days = daysAllowed(inv.getCompanyId());
        if (inv.getFinalisedAt() == null) {
            return "Only a completed sale can have items returned.";
        }
        // Calendar days in the COMPANY's time zone: sold on the 1st with 7 days = until the 8th.
        LocalDate soldOn = calendar.dateOf(inv.getCompanyId(), inv.getFinalisedAt());
        if (ChronoUnit.DAYS.between(soldOn, calendar.today(inv.getCompanyId())) > days) {
            return "This sale is too old to return at the till. Items can be returned up to "
                    + days + (days == 1 ? " day" : " days") + " after the sale.";
        }
        return null;
    }

    boolean damagedAllowed(SalesInvoice inv) {
        return stockLocations.hasQuarantineLocation(inv.getCompanyId(), inv.getBranchId());
    }

    /** Damaged goods must have somewhere to go that is not for sale. */
    void requireQuarantine(SalesInvoice inv) {
        if (!damagedAllowed(inv)) {
            throw new ConflictException(NO_QUARANTINE);
        }
    }

    private int daysAllowed(Long companyId) {
        Integer days = settings.findByCompanyId(companyId)
                .map(SalesSettings::getPosReturnDays).orElse(null);
        return days == null ? 0 : days;
    }
}
