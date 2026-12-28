package com.erp.modules.notifications.service.channel;

import com.erp.modules.notifications.service.channel.ChannelAdapter.Connection;
import com.erp.modules.notifications.service.channel.ChannelAdapter.OutboundMessage;
import java.text.Normalizer;

/** The words of an SMS, the same for every SMS provider. Every part beyond one SMS is paid for. */
final class SmsText {

    static final int ONE_SMS = 160;

    private SmsText() {
    }

    /**
     * One SMS of plain characters: the title, then as much of the rest as fits. From the platform's
     * account the business is named first, because the sender name is the platform's.
     */
    static String of(Connection connection, OutboundMessage message) {
        String title = plain(message.subject());
        if (connection.platformAccount() && message.senderName() != null) {
            title = plain(message.senderName()) + ": " + title;
        }
        String full = title + ". " + plain(message.body());
        String chosen = full.length() <= ONE_SMS ? full : title;
        return chosen.length() <= ONE_SMS ? chosen : chosen.substring(0, ONE_SMS - 3) + "...";
    }

    /** Other characters would make it a Unicode SMS, which holds far fewer and costs more. */
    static String plain(String text) {
        return Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[\\u2018\\u2019`]", "'")
                .replaceAll("[\\u201C\\u201D]", "\"")
                .replaceAll("[\\u2013\\u2014~]", "-")
                .replace('[', '(').replace(']', ')')
                .replaceAll("[^ -Z_a-z]", " ")
                .replaceAll(" {2,}", " ")
                .strip();
    }
}
