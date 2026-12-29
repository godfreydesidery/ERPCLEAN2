package com.erp.modules.notifications.service.channel;

import com.erp.modules.notifications.domain.enums.NotificationChannel;
import java.util.List;
import java.util.Map;

/**
 * Sends messages through one kind of provider ("smtp", "beem", and later "meta"). A new provider
 * is one new implementation: the accounts table and the settings screen follow {@link #fields()}.
 */
public interface ChannelAdapter {

    NotificationChannel channel();

    /** Stored in {@code notification_accounts.provider}. */
    String code();

    String displayName();

    /** What an account of this provider needs, in the order the screen asks for it. */
    List<Field> fields();

    /**
     * Refuses unusable settings with an {@link IllegalArgumentException} in plain words.
     *
     * @param platformAccount true for the platform operator's own account
     */
    void check(Map<String, String> settings, boolean platformAccount);

    /** Whether saved secrets may stay when these settings change (false = they must be typed again). */
    boolean keepsSecrets(Map<String, String> before, Map<String, String> after);

    /** The address in the form the provider wants, or an {@link IllegalArgumentException}. */
    String recipient(String typed);

    /** Sends the message, or throws {@link SendFailure}. */
    void send(Connection connection, OutboundMessage message) throws SendFailure;

    /** A setting of an account. A secret one is encrypted and never shown again. */
    record Field(String key, String label, boolean secret, boolean required) {
    }

    /** An account's details, with the secrets opened. */
    record Connection(Map<String, String> settings, Map<String, String> secrets,
                      boolean platformAccount) {

        @Override
        public String toString() {
            return "Connection[settings=" + settings + ", secrets=hidden]";
        }
    }

    /**
     * One message to one address.
     *
     * @param senderName shown as the sender, may be null
     * @param replyTo    where a reply goes, may be null
     * @param attachment email only, may be null
     */
    record OutboundMessage(String to, String subject, String body, String senderName,
                           String replyTo, Attachment attachment) {

        public OutboundMessage(String to, String subject, String body, String senderName,
                               String replyTo) {
            this(to, subject, body, senderName, replyTo, null);
        }
    }

    /** A file sent with an email. */
    record Attachment(String fileName, String contentType, byte[] content) {
    }
}
