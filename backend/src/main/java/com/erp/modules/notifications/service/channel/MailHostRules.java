package com.erp.modules.notifications.service.channel;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Which mail servers an account may use. A tenant's administrator types the host, so on a shared
 * server it must not lead the application into its own private network, nor be used to scan ports.
 * The rules run when an account is saved and again before every send, because a name can be pointed
 * elsewhere later.
 *
 * <p>An installation on a customer's own server may allow a mail server on its local network with
 * {@code ERP_MAIL_ALLOW_PRIVATE_HOSTS=true}. The platform operator's own account is not restricted.
 */
@Component
public class MailHostRules {

    private static final Set<Integer> PORTS = Set.of(25, 465, 587, 2525, 2587);

    private final boolean allowPrivateHosts;

    public MailHostRules(@Value("${erp.mail.allow-private-hosts:false}") boolean allowPrivateHosts) {
        this.allowPrivateHosts = allowPrivateHosts;
    }

    public boolean privateHostsAllowed() {
        return allowPrivateHosts;
    }

    /** Throws {@link IllegalArgumentException} with a user-safe reason when the server is refused. */
    public void check(String host, int port, boolean platformAccount) {
        if (!host.matches("[A-Za-z0-9.-]{1,253}|[0-9A-Fa-f:.]{2,45}")) {
            throw new IllegalArgumentException("Enter only the name of the mail server, such as "
                    + "smtp.example.com, without http:// or a port.");
        }
        if (platformAccount || allowPrivateHosts) {
            return;
        }
        if (!PORTS.contains(port)) {
            throw new IllegalArgumentException(
                    "Use port 587 or 465. Ports 25, 2525 and 2587 are also accepted.");
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException(
                    "The mail server was not found. Check the spelling of its name.");
        }
        for (InetAddress address : addresses) {
            if (isPrivate(address)) {
                throw new IllegalArgumentException("This mail server is on a private network, which "
                        + "is not allowed here. Use a mail server on the internet.");
            }
        }
    }

    static boolean isPrivate(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] b = address.getAddress();
        int first = b[0] & 0xff;
        int second = b[1] & 0xff;
        if (address instanceof Inet6Address) {
            // fc00::/7 unique local; 64:ff9b::/96 and 2002::/16 carry an IPv4 address inside.
            return (first & 0xfe) == 0xfc
                    || (first == 0x00 && second == 0x64)
                    || (first == 0x20 && second == 0x02);
        }
        return first == 0
                || first >= 240
                || (first == 100 && second >= 64 && second <= 127)
                || (first == 192 && second == 0 && b[2] == 0)
                || (first == 198 && (second == 18 || second == 19));
    }
}
