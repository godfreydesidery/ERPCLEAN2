package com.erp.modules.notifications.service.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.erp.modules.notifications.service.channel.ChannelAdapter.Connection;
import com.erp.modules.notifications.service.channel.ChannelAdapter.OutboundMessage;
import com.erp.support.FakeSmtpServer;
import com.erp.support.FakeSmtpServer.Behaviour;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.net.ServerSocket;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.MimeMessageHelper;

class SmtpAdapterTest {

    private final FakeSmtpServer server = new FakeSmtpServer();
    /** Private hosts allowed and no login: the one case that may go without TLS. */
    private final SmtpAdapter adapter = new SmtpAdapter(new MailHostRules(true));

    @AfterEach
    void stop() {
        server.close();
    }

    private static Connection to(int port, Map<String, String> more) {
        Map<String, String> settings = new java.util.HashMap<>(Map.of("host", "127.0.0.1",
                "port", String.valueOf(port), "from", "alerts@orbix.example"));
        settings.putAll(more);
        return new Connection(settings, Map.of("password", "secret"), false);
    }

    private static OutboundMessage message() {
        return new OutboundMessage("asha@example.com", "Approval required", "Please approve.",
                "Cafe Tulia", "manager@tulia.example");
    }

    private SendFailure failure(Connection connection) {
        return catchThrowableOfType(() -> adapter.send(connection, message()), SendFailure.class);
    }

    @Test
    void sendsWithTheTenantNameAndReplyAddress() throws Exception {
        adapter.send(to(server.port(), Map.of()), message());

        assertThat(server.messages()).singleElement().asString()
                .contains("From: Cafe Tulia <alerts@orbix.example>")
                .contains("Reply-To: manager@tulia.example")
                .contains("Subject: Approval required").contains("Please approve.");
    }

    @Test
    void anAttachmentTravelsWithTheText() throws Exception {
        adapter.send(to(server.port(), Map.of()), new OutboundMessage("asha@example.com", "Invoice",
                "See attached.", "Orbix", null,
                new ChannelAdapter.Attachment("SUB-1.pdf", "application/pdf", new byte[] {37, 80, 68, 70, -30, -29, 0})));

        assertThat(server.messages()).singleElement().asString()
                .contains("multipart/mixed", "See attached.", "application/pdf", "SUB-1.pdf",
                        java.util.Base64.getEncoder().encodeToString(
                                new byte[] {37, 80, 68, 70, -30, -29, 0}));
    }

    @Test
    void aRefusedRecipientOrAClosedPortWasCertainlyNotSent() throws Exception {
        server.behave(Behaviour.REFUSE_RECIPIENT);
        assertThat(failure(to(server.port(), Map.of())).certainlyNotSent()).isTrue();

        int closed;
        try (ServerSocket s = new ServerSocket(0)) {
            closed = s.getLocalPort();
        }
        SendFailure refused = failure(to(closed, Map.of()));
        assertThat(refused.certainlyNotSent()).isTrue();
        assertThat(refused.getMessage()).contains("Could not connect").doesNotContain("Exception");
    }

    @Test
    void noAnswerAfterTheMessageIsUncertainSoItIsNeverSentTwice() {
        server.behave(Behaviour.VANISH_AFTER_DATA);
        assertThat(failure(to(server.port(), Map.of())).certainlyNotSent()).isFalse();
    }

    @Test
    void anAcceptedMessageCountsAsSentEvenIfTheGoodbyeFails() {
        server.behave(Behaviour.ACCEPT_THEN_DROP);
        assertThatCode(() -> adapter.send(to(server.port(), Map.of()), message()))
                .doesNotThrowAnyException();
    }

    @Test
    void aPasswordIsNeverSentWithoutEncryption() {
        // This server offers no STARTTLS, so an account with a login must not go through.
        assertThat(failure(to(server.port(), Map.of("username", "u"))).certainlyNotSent()).isTrue();
        assertThat(server.messages()).isEmpty();
    }

    @Test
    void aSavedPasswordIsDroppedWhenTheServerChanges() {
        Map<String, String> before = Map.of("host", "a.example", "port", "587", "username", "u", "from", "x@a.example");
        Map<String, String> after = new java.util.HashMap<>(before);
        after.put("from", "y@a.example");
        assertThat(adapter.keepsSecrets(before, after)).isTrue();
        after.put("host", "b.example");
        assertThat(adapter.keepsSecrets(before, after)).isFalse();
    }

    // ---- sender identity (one shared address for every tenant) ----

    private static MimeMessageHelper identity(String from, String name, String replyTo) throws Exception {
        MimeMessageHelper h = new MimeMessageHelper(
                new MimeMessage(Session.getInstance(new Properties())), false, "UTF-8");
        SmtpAdapter.applyIdentity(h, from, name, replyTo);
        return h;
    }

    @Test
    void withoutASenderAddressNothingChanges() throws Exception {
        MimeMessage m = identity("", "Cafe Tulia", "a@b.example").getMimeMessage();
        assertThat(m.getFrom()).isNull();
        assertThat(m.getHeader("Reply-To")).isNull();
    }

    @Test
    void aLineBreakInTheNameCannotInjectAHeader() throws Exception {
        MimeMessage m = identity("no-reply@orbix.example", "Evil\r\nBcc: victim@example.com", null)
                .getMimeMessage();
        assertThat(((InternetAddress) m.getFrom()[0]).getPersonal()).doesNotContain("\r", "\n");
        assertThat(m.getHeader("Bcc")).isNull();
    }

    @Test
    void aMistypedContactEmailCostsTheReplyToNotTheMessage() throws Exception {
        MimeMessage m = identity("no-reply@orbix.example", "Cafe Tulia", "not an address").getMimeMessage();
        assertThat(m.getFrom()).hasSize(1);
        assertThat(m.getHeader("Reply-To")).isNull();
    }
}
