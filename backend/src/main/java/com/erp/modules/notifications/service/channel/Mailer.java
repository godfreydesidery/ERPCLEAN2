package com.erp.modules.notifications.service.channel;

import com.erp.modules.notifications.domain.entity.NotificationAccount;
import com.erp.modules.notifications.repository.NotificationAccountRepository;
import com.erp.modules.notifications.service.channel.ChannelAdapter.OutboundMessage;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Sends one message along a route: the first account that accepts it sends it. The next account is
 * tried only when the one before clearly refused the message; after no clear answer it stops, so
 * nobody gets the same message twice.
 */
@Component
public class Mailer {

    private static final Logger log = LoggerFactory.getLogger(Mailer.class);

    private final SmtpAdapter smtp;
    private final List<ChannelAdapter> adapters;
    private final AccountSecrets secrets;
    private final NotificationAccountRepository accounts;
    private final ObjectProvider<JavaMailSender> serverMail;
    /** The sender address of the server's own mail settings ({@code ERP_MAIL_FROM}); may be blank. */
    private final String serverFrom;

    public Mailer(SmtpAdapter smtp, List<ChannelAdapter> adapters, AccountSecrets secrets, NotificationAccountRepository accounts,
                  ObjectProvider<JavaMailSender> serverMail,
                  @Value("${erp.mail.from:}") String serverFrom) {
        this.smtp = smtp;
        this.adapters = adapters;
        this.secrets = secrets;
        this.accounts = accounts;
        this.serverMail = serverMail;
        this.serverFrom = serverFrom == null ? "" : serverFrom.strip();
    }

    /** The account that sent it, or null for the server's own mail settings. */
    public Long send(SendingRoutes.Route route, OutboundMessage message) throws SendFailure {
        if (route.serverMail()) {
            smtp.deliver(serverMail.getObject(), serverFrom, message);
            return null;
        }
        SendFailure last = SendFailure.refused("No sending account is turned on.", null);
        for (NotificationAccount account : route.accounts()) {
            try {
                sendThrough(account, message);
                accounts.noteSent(account.getId(), Instant.now());
                return account.getId();
            } catch (SendFailure failure) {
                log.warn("Sending account uid={} failed: {}", account.getUid(), failure.getMessage());
                accounts.noteFailed(account.getId(), Instant.now(), failure.getMessage());
                last = failure;
                if (!failure.certainlyNotSent()) {
                    break;
                }
            }
        }
        throw last;
    }

    /** Sends through this one account, whatever its status (to test it). */
    public void sendThrough(NotificationAccount account, OutboundMessage message)
            throws SendFailure {
        ChannelAdapter.Connection connection = new ChannelAdapter.Connection(account.getSettings(),
                secrets.open(account).orElseThrow(() -> SendFailure.refused(
                        "The saved password can no longer be read. Type it again.", null)),
                account.getOrganisationId() == null);
        adapters.stream()
                .filter(a -> a.channel() == account.getChannel()
                        && a.code().equals(account.getProvider()))
                .findFirst()
                .orElseThrow(() -> SendFailure.refused("This provider is no longer available.", null))
                .send(connection, message);
    }
}
