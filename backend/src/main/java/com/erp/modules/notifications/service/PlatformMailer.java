package com.erp.modules.notifications.service;

import com.erp.modules.notifications.domain.enums.SuppressionReason;
import com.erp.modules.notifications.service.channel.ChannelAdapter.OutboundMessage;
import com.erp.modules.notifications.service.channel.SendingRoutes;
import com.erp.modules.notifications.service.channel.Mailer;
import com.erp.modules.notifications.service.channel.SendFailure;
import java.util.Collection;
import org.springframework.stereotype.Component;

/**
 * Email from the platform operator itself (subscription notices): through the platform's accounts,
 * or the server's own mail settings. A tenant's channel choice does not apply.
 */
@Component
public class PlatformMailer {

    private final SendingRoutes routes;
    private final Mailer mailer;

    public PlatformMailer(SendingRoutes routes, Mailer mailer) {
        this.routes = routes;
        this.mailer = mailer;
    }

    /** Whether the platform can send email at all. */
    public boolean available() {
        return routes.platform().blocked() == null;
    }

    /** One message to one address. Throws when there is no account to send it, or sending is stopped. */
    public void sendOne(OutboundMessage message) throws SendFailure {
        SendingRoutes.Route route = routes.platform();
        if (route.blocked() != null) {
            throw SendFailure.refused(route.blocked() == SuppressionReason.PLATFORM_STOPPED
                    ? "All email is stopped at the moment."
                    : "The platform has no mail account turned on.", null);
        }
        mailer.send(route, message);
    }

    /** One message per address, so recipients do not see each other. Every address is tried; the last failure is thrown. */
    public void send(Collection<String> to, String subject, String text) throws SendFailure {
        SendingRoutes.Route route = routes.platform();
        SendFailure failed = null;
        for (String address : to) {
            try {
                mailer.send(route, new OutboundMessage(address, subject, text, null, null));
            } catch (SendFailure failure) {
                failed = failure;
            }
        }
        if (failed != null) {
            throw failed;
        }
    }
}
