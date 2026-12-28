package com.erp.modules.notifications.service.channel;

import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.notifications.domain.entity.NotificationAccount;
import com.erp.modules.notifications.domain.entity.NotificationChannelSetting;
import com.erp.modules.notifications.domain.enums.ChannelMode;
import com.erp.modules.notifications.domain.enums.NotificationAccountStatus;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.domain.enums.SuppressionReason;
import com.erp.modules.notifications.repository.NotificationAccountRepository;
import com.erp.modules.notifications.repository.NotificationChannelSettingRepository;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which accounts a company's email goes through, in the order to try them. The tenant's choice
 * decides: off, the platform's accounts, or its own. The two are never mixed, because that would
 * change who pays. The operator's stops and limits are checked later, just before each message
 * ({@link SendingLimits}). Among its own, a company's own accounts are used instead of the tenant's.
 *
 * <p>The platform's list falls back to the server's own mail settings ({@code SPRING_MAIL_HOST})
 * while no platform account is turned on, which is how email was set up before V148.
 */
@Component
public class EmailRoutes {

    private final NotificationAccountRepository accounts;
    private final NotificationChannelSettingRepository channels;
    private final CompanyRepository companies;
    private final ObjectProvider<JavaMailSender> serverMail;
    private final SendingLimits limits;

    public EmailRoutes(NotificationAccountRepository accounts,
                       NotificationChannelSettingRepository channels,
                       CompanyRepository companies,
                       ObjectProvider<JavaMailSender> serverMail,
                       SendingLimits limits) {
        this.accounts = accounts;
        this.channels = channels;
        this.companies = companies;
        this.serverMail = serverMail;
        this.limits = limits;
    }

    /**
     * @param organisationId the sending tenant, or null for the platform operator itself
     * @param platformAccounts through the platform's accounts, so the tenant's daily limit applies
     * @param accounts   the accounts to try in order; empty with {@code serverMail} = the server's
     *                   own settings
     * @param serverMail use the server's own mail settings
     * @param blocked    why nothing can be sent, or null
     */
    public record Route(Long organisationId, boolean platformAccounts,
                        List<NotificationAccount> accounts, boolean serverMail,
                        SuppressionReason blocked) {
    }

    @Transactional(readOnly = true)
    public Route forCompany(Long companyId) {
        Long organisationId = companies.findOrganisationIdById(companyId).orElse(null);
        if (organisationId == null) {
            return blocked(null, false, SuppressionReason.NO_ACCOUNT);
        }
        ChannelMode mode = channels
                .findByOrganisationIdAndChannel(organisationId, NotificationChannel.EMAIL)
                .map(NotificationChannelSetting::getMode)
                .orElse(NotificationChannelSetting.defaultMode(NotificationChannel.EMAIL));
        return switch (mode) {
            case OFF -> blocked(organisationId, false, SuppressionReason.CHANNEL_OFF);
            case PLATFORM -> platformAccounts(organisationId);
            case OWN -> own(organisationId, companyId);
        };
    }

    /** The operator's own email, for example subscription notices. Only its stop for all applies. */
    @Transactional(readOnly = true)
    public Route platform() {
        return limits.stoppedForAll(NotificationChannel.EMAIL)
                ? blocked(null, true, SuppressionReason.PLATFORM_STOPPED)
                : platformAccounts(null);
    }

    /** Whether this tenant's email can go through the platform's accounts now. */
    @Transactional(readOnly = true)
    public boolean platformReady(Long organisationId) {
        return !limits.platformStoppedFor(organisationId, NotificationChannel.EMAIL)
                && platformAccounts(organisationId).blocked() == null;
    }

    private Route platformAccounts(Long organisationId) {
        List<NotificationAccount> active = accounts
                .findByOrganisationIdIsNullAndChannelAndStatusOrderByPriorityAscIdAsc(
                        NotificationChannel.EMAIL, NotificationAccountStatus.ACTIVE);
        if (!active.isEmpty()) {
            return new Route(organisationId, true, active, false, null);
        }
        return serverMail.getIfAvailable() != null
                ? new Route(organisationId, true, List.of(), true, null)
                : blocked(organisationId, true, SuppressionReason.NO_ACCOUNT);
    }

    private Route own(Long organisationId, Long companyId) {
        List<NotificationAccount> active = accounts
                .findByOrganisationIdAndChannelAndStatusOrderByPriorityAscIdAsc(
                        organisationId, NotificationChannel.EMAIL, NotificationAccountStatus.ACTIVE);
        List<NotificationAccount> forCompany = active.stream()
                .filter(a -> companyId.equals(a.getCompanyId())).toList();
        List<NotificationAccount> chosen = forCompany.isEmpty()
                ? active.stream().filter(a -> a.getCompanyId() == null).toList()
                : forCompany;
        return chosen.isEmpty()
                ? blocked(organisationId, false, SuppressionReason.NO_ACCOUNT)
                : new Route(organisationId, false, chosen, false, null);
    }

    private static Route blocked(Long organisationId, boolean platformAccounts,
                                 SuppressionReason reason) {
        return new Route(organisationId, platformAccounts, List.of(), false, reason);
    }
}
