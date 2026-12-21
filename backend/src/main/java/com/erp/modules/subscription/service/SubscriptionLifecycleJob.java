package com.erp.modules.subscription.service;

import com.erp.platform.common.time.BusinessZone;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The nightly subscription run (ADR-0075 D-2, D-5): issues invoices that are due to go out and
 * publishes the reminder that applies today, then the operator's summary. Each tenant uses its own
 * "today" (its organisation's time zone). Idempotent: an invoice is never issued twice for a period,
 * and each reminder is raised once - so running it again, or on two instances, changes nothing.
 */
@Component
public class SubscriptionLifecycleJob {

    private final SubscriptionBillingService billing;
    private final boolean enabled;

    public SubscriptionLifecycleJob(SubscriptionBillingService billing,
                                    @Value("${erp.subscriptions.lifecycle.enabled:true}")
                                    boolean enabled) {
        this.billing = billing;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${erp.subscriptions.lifecycle.cron:0 20 2 * * *}",
            zone = BusinessZone.DEFAULT_ID)
    public void nightly() {
        if (enabled) {
            billing.runLifecycle(null);
        }
    }
}
