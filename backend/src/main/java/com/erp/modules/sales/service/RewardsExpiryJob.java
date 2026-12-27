package com.erp.modules.sales.service;

import com.erp.platform.security.RequestContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Once a night: idle points lapse and vouchers past their date close (ADR-0086). */
@Component
public class RewardsExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(RewardsExpiryJob.class);

    private final RewardsStore store;
    private final RewardsService rewards;

    RewardsExpiryJob(RewardsStore store, RewardsService rewards) {
        this.store = store;
        this.rewards = rewards;
    }

    @Scheduled(cron = "${erp.sales.rewards-expiry-cron:0 20 1 * * *}")
    public void run() {
        for (Long companyId : store.companiesWithSettings()) {
            try {
                RequestContext.set(RequestContext.Principal.system(companyId, null));
                rewards.expire(companyId);
            } catch (RuntimeException ex) {
                log.warn("Points and voucher expiry failed for company {}: {}", companyId,
                        ex.toString());
            } finally {
                RequestContext.clear();
            }
        }
    }
}
