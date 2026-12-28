package com.erp.modules.notifications.service;

import com.erp.modules.notifications.service.channel.ChannelAdapter.OutboundMessage;
import com.erp.modules.notifications.service.channel.EmailRoutes;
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

    private final EmailRoutes routes;
    private final Mailer mailer;

    public PlatformMailer(EmailRoutes routes, Mailer mailer) {
        this.routes = routes;
        this.mailer = mailer;
    }

    /** Whether the platform can send email at all. */
    public boolean available() {
        return routes.platform().blocked() == null;
    }

    /** One message per address, so recipients do not see each other. Every address is tried; the last failure is thrown. */
    public void send(Collection<String> to, String subject, String text) throws SendFailure {
        EmailRoutes.Route route = routes.platform();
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
