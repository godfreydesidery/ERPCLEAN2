package com.erp.modules.notifications.service.channel;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.notifications.service.channel.ChannelAdapter.Connection;
import com.erp.modules.notifications.service.channel.ChannelAdapter.OutboundMessage;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SmsTextTest {

    private static Connection account(boolean platform) {
        return new Connection(Map.of(), Map.of(), platform);
    }

    private static OutboundMessage message(String title, String body) {
        return new OutboundMessage("255712345678", title, body, "Tenant A", null);
    }

    @Test
    void aMessageIsAlwaysOneSmsOfPlainCharacters() {
        String title = "Approval required";
        assertThat(SmsText.of(account(false), message(title, "x".repeat(200)))).isEqualTo(title);
        assertThat(SmsText.of(account(false), message("t".repeat(300), "b")))
                .hasSize(SmsText.ONE_SMS).endsWith("...");
        assertThat(SmsText.of(account(true), message(title, "Now.")))
                .isEqualTo("Tenant A: Approval required. Now.");
        assertThat(SmsText.plain("Caf\u00e9 \u2018Tulia\u2019 \u2013 [1]\n{x} \uD83D\uDE00 ok"))
                .isEqualTo("Cafe 'Tulia' - (1) x ok");
    }
}
