package com.erp.modules.notifications.service.channel;

import com.erp.modules.notifications.domain.enums.NotificationChannel;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * Email through any SMTP server: Gmail, Zoho, Amazon SES or the company's own. The connection is
 * always encrypted (TLS on port 465, STARTTLS required on the others). The only exception is a
 * server with no user name where private mail servers are allowed, because no password is sent.
 */
@Component
public class SmtpAdapter implements ChannelAdapter {

    public static final String CODE = "smtp";

    private static final Logger log = LoggerFactory.getLogger(SmtpAdapter.class);
    private static final int IMPLICIT_TLS_PORT = 465;
    private static final String CONNECT_MILLIS = "10000";
    /** Longer: some mail servers look up the caller before they answer. */
    private static final String ANSWER_MILLIS = "30000";

    private final MailHostRules hostRules;

    public SmtpAdapter(MailHostRules hostRules) {
        this.hostRules = hostRules;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String displayName() {
        return "Mail server (SMTP)";
    }

    @Override
    public List<Field> fields() {
        return List.of(
                new Field("host", "Mail server", false, true),
                new Field("port", "Port", false, true),
                new Field("username", "User name", false, false),
                new Field("password", "Password", true, false),
                new Field("from", "Sender address", false, true));
    }

    @Override
    public void check(Map<String, String> settings, boolean platformAccount) {
        hostRules.check(settings.getOrDefault("host", ""), port(settings), platformAccount);
        address(settings.getOrDefault("from", ""), "Enter a valid sender address.");
    }

    @Override
    public boolean keepsSecrets(Map<String, String> before, Map<String, String> after) {
        // A saved password is never sent to a server that its owner did not choose.
        return Objects.equals(before.get("host"), after.get("host"))
                && Objects.equals(before.get("port"), after.get("port"))
                && Objects.equals(before.get("username"), after.get("username"));
    }

    @Override
    public String recipient(String typed) {
        return address(typed, "Enter a valid email address.");
    }

    @Override
    public void send(Connection connection, OutboundMessage message) throws SendFailure {
        Map<String, String> settings = connection.settings();
        try {
            check(settings, connection.platformAccount());
        } catch (IllegalArgumentException refused) {
            throw SendFailure.refused(refused.getMessage(), refused);
        }
        String username = settings.get("username");
        boolean login = username != null && !username.isBlank();
        int port = port(settings);

        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(settings.get("host"));
        sender.setPort(port);
        if (login) {
            sender.setUsername(username);
            sender.setPassword(connection.secrets().get("password"));
        }
        sender.setJavaMailProperties(properties(port, login));
        deliver(sender, settings.get("from"), message);
    }

    private Properties properties(int port, boolean login) {
        Properties p = new Properties();
        p.put("mail.smtp.auth", String.valueOf(login));
        p.put("mail.smtp.connectiontimeout", CONNECT_MILLIS);
        p.put("mail.smtp.timeout", ANSWER_MILLIS);
        p.put("mail.smtp.writetimeout", ANSWER_MILLIS);
        if (!login && hostRules.privateHostsAllowed()) {
            return p;
        }
        if (port == IMPLICIT_TLS_PORT) {
            p.put("mail.smtp.ssl.enable", "true");
        } else {
            p.put("mail.smtp.starttls.enable", "true");
            p.put("mail.smtp.starttls.required", "true");
        }
        p.put("mail.smtp.ssl.checkserveridentity", "true");
        return p;
    }

    /**
     * Sends through a ready mail sender. Also used for the server's own mail settings.
     *
     * @param from the sender address, or null or blank to leave the sender's default
     */
    public void deliver(JavaMailSender sender, String from, OutboundMessage message)
            throws SendFailure {
        try {
            MimeMessage mime = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, message.attachment() != null, "UTF-8");
            helper.setTo(message.to());
            applyIdentity(helper, from, message.senderName(), message.replyTo());
            helper.setSubject(oneLine(message.subject()));
            helper.setText(message.body(), false);
            if (message.attachment() != null) {
                helper.addAttachment(message.attachment().fileName(),
                        new ByteArrayResource(message.attachment().content()),
                        message.attachment().contentType());
            }
            sender.send(mime);
        } catch (MailException | MessagingException | java.io.UnsupportedEncodingException e) {
            if (e instanceof MailSendException send && send.getFailedMessages().isEmpty()) {
                // The server accepted the message; only closing the connection failed.
                log.info("Email sent, but the connection did not close cleanly: {}", e.toString());
                return;
            }
            log.warn("Email not sent: {}", e.toString());
            throw failure(e);
        }
    }

    /**
     * The tenant's name on the sending address, and replies to the company. The address itself is
     * never changed to the customer's own: mail servers would reject it as forged.
     */
    static void applyIdentity(MimeMessageHelper helper, String from, String senderName,
                              String replyTo)
            throws MessagingException, java.io.UnsupportedEncodingException {
        if (from == null || from.isBlank()) {
            return;
        }
        String name = senderName == null ? "" : oneLine(senderName);
        if (name.isEmpty()) {
            helper.setFrom(from);
        } else {
            helper.setFrom(from, name);
        }
        if (replyTo != null && !replyTo.isBlank()) {
            try {
                helper.setReplyTo(new InternetAddress(replyTo.strip(), true));
            } catch (jakarta.mail.internet.AddressException bad) {
                // A mistyped contact address must not cost the message.
                log.warn("The company's contact email is not a valid address; no Reply-To set.");
            }
        }
    }

    private static SendFailure failure(Exception e) {
        if (e instanceof MailAuthenticationException) {
            return SendFailure.refused(
                    "The mail server refused the user name or password.", e);
        }
        if (e instanceof MailSendException send) {
            // Spring's own words for "no connection was made", the only thing that tells it apart.
            if (String.valueOf(send.getMessage()).startsWith("Mail server connection failed")) {
                return SendFailure.refused("Could not connect securely to the mail server. "
                        + "Check the server name and port.", e);
            }
            boolean refused = send.getFailedMessages().values().stream()
                    .allMatch(SmtpAdapter::refusedByServer);
            return refused
                    ? SendFailure.refused("The mail server refused the message. Check the sender "
                            + "address and the recipient.", e)
                    : SendFailure.uncertain("The mail server did not confirm the message, so it may "
                            + "or may not have been sent.", e);
        }
        return SendFailure.refused("The message could not be prepared. Check the addresses.", e);
    }

    /**
     * True only when the server answered "no". The mail library throws the same exception when the
     * connection drops with no answer at all, then with a code below 400.
     */
    private static boolean refusedByServer(Exception e) {
        if (e instanceof SMTPSendFailedException answered) {
            return answered.getReturnCode() >= 400;
        }
        return e instanceof SendFailedException;
    }

    private static int port(Map<String, String> settings) {
        String text = settings.getOrDefault("port", "");
        if (!text.matches("\\d{1,5}") || Integer.parseInt(text) < 1
                || Integer.parseInt(text) > 65535) {
            throw new IllegalArgumentException("Enter the port as a number, such as 587.");
        }
        return Integer.parseInt(text);
    }

    /** Refuses anything that is not one plain email address. */
    public static String address(String text, String problem) {
        String value = text == null ? "" : text.strip();
        if (value.length() > 254 || !value.matches("[^@\\s<>,;\"]+@[^@\\s<>,;\"]+\\.[^@\\s<>,;\"]+")) {
            throw new IllegalArgumentException(problem);
        }
        return value;
    }

    /** No line break in a header, whatever was typed into a name field. */
    private static String oneLine(String value) {
        return value == null ? "" : value.replaceAll("[\r\n]+", " ").strip();
    }
}
