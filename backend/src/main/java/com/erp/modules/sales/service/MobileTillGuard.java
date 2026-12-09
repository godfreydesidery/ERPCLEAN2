package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.PosTill;
import com.erp.modules.sales.repository.PosTillRepository;
import com.erp.modules.subscription.domain.enums.AddOn;
import com.erp.modules.subscription.service.SubscriptionGate;
import com.erp.platform.security.RequestContext;
import org.springframework.stereotype.Component;

/**
 * Who may open, and sell on, a mobile (phone) till (ADR-0074 D-2).
 *
 * <p>The Mobile POS add-on is enforced on the till, not on a request header: a till with a
 * {@code mobile_user_id} belongs to that one user, and only while the tenant has the add-on. Counter
 * tills ({@code mobile_user_id} null) are never affected, so the till app and the web POS work on
 * every plan exactly as before.
 *
 * <p>Close, reconcile and every read are deliberately NOT checked here: a shift that was open when the
 * add-on was switched off must still be counted and settled.
 */
@Component
public class MobileTillGuard {

    /** Why a mobile till refused the caller; each carries the user-safe message. */
    public enum Refusal {
        NOT_YOURS("This is another person's phone till. Only they can open it or sell on it."),
        NOT_IN_PLAN("Mobile POS is not part of your plan. Please contact your provider to add it.");

        private final String message;

        Refusal(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }

    private final PosTillRepository tills;
    private final SubscriptionGate subscriptionGate;

    public MobileTillGuard(PosTillRepository tills, SubscriptionGate subscriptionGate) {
        this.tills = tills;
        this.subscriptionGate = subscriptionGate;
    }

    /** The refusal for {@code caller} on {@code till}, or {@code null} when allowed. */
    public Refusal refusal(PosTill till, RequestContext.Principal caller) {
        if (till == null || !till.isMobile()) {
            return null;
        }
        // Applies to root too: the platform operator must not ring sales into someone's phone till.
        if (caller == null || caller.userId() == null
                || !caller.userId().equals(till.getMobileUserId())) {
            return Refusal.NOT_YOURS;
        }
        // ADR-0069 D-4: the platform operator is never gated by a plan.
        if (!caller.root()
                && !subscriptionGate.hasAddOnInCompany(till.getCompanyId(), AddOn.MOBILE_POS)) {
            return Refusal.NOT_IN_PLAN;
        }
        return null;
    }

    /** {@link #refusal(PosTill, RequestContext.Principal)} for the till a session runs on. */
    public Refusal refusal(PosSession session, RequestContext.Principal caller) {
        if (session == null) {
            return null;
        }
        PosTill till = tills.findByCompanyIdAndId(session.getCompanyId(), session.getPosTillId())
                .orElse(null);
        return refusal(till, caller);
    }
}
