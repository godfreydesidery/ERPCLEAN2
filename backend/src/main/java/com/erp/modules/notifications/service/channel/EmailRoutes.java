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
 * change who pays. Among its own, a company's own accounts are used instead of the tenant's.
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

    public EmailRoutes(NotificationAccountRepository accounts,
                       NotificationChannelSettingRepository channels,
                       CompanyRepository companies,
                       ObjectProvider<JavaMailSender> serverMail) {
        this.accounts = accounts;
        this.channels = channels;
        this.companies = companies;
        this.serverMail = serverMail;
    }

    /**
     * @param accounts   the accounts to try in order; empty with {@code serverMail} = the server's
     *                   own settings
     * @param serverMail use the server's own mail settings
     * @param blocked    why nothing can be sent, or null
     */
    public record Route(List<NotificationAccount> accounts, boolean serverMail,
                        SuppressionReason blocked) {
    }

    @Transactional(readOnly = true)
    public Route forCompany(Long companyId) {
        Long organisationId = companies.findOrganisationIdById(companyId).orElse(null);
        if (organisationId == null) {
            return blocked(SuppressionReason.NO_ACCOUNT);
        }
        ChannelMode mode = channels
                .findByOrganisationIdAndChannel(organisationId, NotificationChannel.EMAIL)
                .map(NotificationChannelSetting::getMode)
                .orElse(NotificationChannelSetting.defaultMode(NotificationChannel.EMAIL));
        return switch (mode) {
            case OFF -> blocked(SuppressionReason.CHANNEL_OFF);
            case PLATFORM -> platform();
            case OWN -> own(organisationId, companyId);
        };
    }

    /** The platform's own accounts, for example for subscription notices. */
    @Transactional(readOnly = true)
    public Route platform() {
        List<NotificationAccount> active = accounts
                .findByOrganisationIdIsNullAndChannelAndStatusOrderByPriorityAscIdAsc(
                        NotificationChannel.EMAIL, NotificationAccountStatus.ACTIVE);
        if (!active.isEmpty()) {
            return new Route(active, false, null);
        }
        return serverMail.getIfAvailable() != null
                ? new Route(List.of(), true, null)
                : blocked(SuppressionReason.NO_ACCOUNT);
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
                ? blocked(SuppressionReason.NO_ACCOUNT)
                : new Route(chosen, false, null);
    }

    private static Route blocked(SuppressionReason reason) {
        return new Route(List.of(), false, reason);
    }
}
