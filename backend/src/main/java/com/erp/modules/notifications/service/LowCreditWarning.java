package com.erp.modules.notifications.service;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.service.channel.SendFailure;
import com.erp.modules.notifications.service.channel.SendingCredits;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Emails the tenant's administrators once per bundle when 20% of it is left (ADR-0090). Best
 * effort: a failed email is logged and not repeated; the balance also shows on their screens.
 */
@Component
public class LowCreditWarning {

    private static final Logger log = LoggerFactory.getLogger(LowCreditWarning.class);
    private static final String AUDIENCE = "COMPANY.MANAGE";

    private final SendingCredits credits;
    private final PlatformMailer mailer;
    private final CompanyRepository companies;
    private final AudienceResolver audience;
    private final AppUserRepository users;

    public LowCreditWarning(SendingCredits credits, PlatformMailer mailer,
                            CompanyRepository companies, AudienceResolver audience,
                            AppUserRepository users) {
        this.credits = credits;
        this.mailer = mailer;
        this.companies = companies;
        this.audience = audience;
        this.users = users;
    }

    /** Runs on a sending thread, with no transaction open. */
    public void check(Long organisationId, NotificationChannel channel) {
        if (!SendingCredits.prepaid(channel) || !mailer.available()
                || !credits.warnNow(organisationId, channel)) {
            return;
        }
        int left = credits.balance(organisationId, channel)
                .map(SendingCredits.Balance::messages).orElse(0);
        List<Long> ids = companies.findByOrganisationIdOrderByName(organisationId).stream()
                .filter(c -> c.getStatus() == MasterStatus.ACTIVE)
                .map(Company::getId)
                .flatMap(id -> audience.recipients(id, null, AUDIENCE, false).stream())
                .distinct().toList();
        List<String> to = users.findAllById(ids).stream()
                .filter(AppUser::isActive)
                .map(AppUser::getEmail)
                .filter(e -> e != null && !e.isBlank())
                .map(e -> e.strip().toLowerCase(Locale.ROOT))
                .distinct().toList();
        if (to.isEmpty()) {
            return;
        }
        try {
            mailer.send(to, subject(left), body(left));
        } catch (SendFailure failure) {
            log.warn("Low SMS balance of organisation={}: email not sent: {}", organisationId,
                    failure.getMessage());
        }
    }

    static String subject(int left) {
        return left <= 0 ? "Your SMS balance is used up"
                : "Your SMS balance is low: " + String.format(Locale.ENGLISH, "%,d", left) + " left";
    }

    static String body(int left) {
        return (left <= 0 ? "You have no SMS messages left, so alerts are no longer sent by SMS."
                : "You have " + String.format(Locale.ENGLISH, "%,d", left)
                        + (left == 1 ? " SMS message left." : " SMS messages left.")
                        + " When none are left, alerts are no longer sent by SMS.")
                + " Alerts inside the system continue."
                + "\n\nContact your provider to buy more. You can see your balance and the prices "
                + "under My subscription.";
    }
}
