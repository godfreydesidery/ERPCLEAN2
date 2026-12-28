package com.erp.modules.notifications.service.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.erp.modules.notifications.service.channel.ChannelAdapter.Connection;
import com.erp.modules.notifications.service.channel.ChannelAdapter.OutboundMessage;
import com.erp.support.FakeBeem;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class BeemAdapterTest {

    private final ObjectMapper json = new ObjectMapper();
    private final FakeBeem beem = new FakeBeem();
    private final BeemAdapter adapter = new BeemAdapter(json, beem.url());

    @AfterEach
    void stop() {
        beem.close();
    }

    private static Connection account(boolean platform) {
        return new Connection(Map.of("senderId", "MYSHOP"),
                Map.of("apiKey", "key", "secretKey", "secret"), platform);
    }

    private static OutboundMessage message(String title, String body) {
        return new OutboundMessage("255712345678", title, body, "Tenant A", null);
    }

    private SendFailure failure() {
        return catchThrowableOfType(
                () -> adapter.send(account(false), message("Title", "Body")), SendFailure.class);
    }

    @Test
    void sendsWhatBeemsDocumentationAsksFor() throws Exception {
        adapter.send(account(false), message("Approval required", "Order PO-1 waits for you."));

        FakeBeem.Received request = beem.received().getFirst();
        assertThat(request.authorization()).isEqualTo("Basic " + Base64.getEncoder()
                .encodeToString("key:secret".getBytes(StandardCharsets.UTF_8)));
        JsonNode body = json.readTree(request.body());
        assertThat(body.path("source_addr").asText()).isEqualTo("MYSHOP");
        assertThat(body.path("schedule_time").asText("missing")).isEmpty();
        assertThat(body.path("encoding").asInt(-1)).isZero();
        assertThat(body.path("message").asText())
                .isEqualTo("Approval required. Order PO-1 waits for you.");
        assertThat(body.path("recipients")).hasSize(1);
        assertThat(body.path("recipients").path(0).path("dest_addr").asText())
                .isEqualTo("255712345678");
    }

    @ParameterizedTest
    @CsvSource({"400,101,phone number", "400,102,credit", "400,111,sender name", "401,120,API key",
            "400,113,code 113", "200,102,credit"})
    void aClearRefusalSaysWhyAndMayMoveToTheNextAccount(int status, int code, String expected) {
        beem.answer(status, "{\"successful\":false,\"code\":" + code + ",\"message\":\"internal text\"}");
        SendFailure failure = failure();
        assertThat(failure.certainlyNotSent()).isTrue();
        assertThat(failure.getMessage()).contains(expected).doesNotContain("internal text");
    }

    @Test
    void anAcceptedRequestWithNoValidNumberIsARefusal() {
        beem.answer(200, "{\"successful\":true,\"code\":100,\"valid\":0,\"invalid\":1}");
        assertThat(failure().certainlyNotSent()).isTrue();
    }

    @ParameterizedTest
    @CsvSource(value = {"500|oops", "502|<html>", "400|{\"code\":103}", "200|not json", "200|{}"},
            delimiter = '|')
    void anUnclearAnswerIsNeverSentAgain(int status, String answer) {
        beem.answer(status, answer);
        assertThat(failure().certainlyNotSent()).isFalse();
    }

    @Test
    void noAnswerAtAllIsNeverSentAgain() {
        beem.answer(200, null);
        assertThat(failure().certainlyNotSent()).isFalse();
    }

    @Test
    void beemNotReachableIsAClearRefusal() {
        beem.close();
        assertThat(failure().certainlyNotSent()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"MYSHOP", "My Shop 1", "ORBIX-ERP"})
    void acceptsAUsualSenderName(String name) {
        assertThatCode(() -> adapter.check(Map.of("senderId", name), false)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"TWELVE CHARS", " x", "Duka\u00e9"})
    void refusesASenderNameBeemWouldRefuse(String name) {
        assertThatThrownBy(() -> adapter.check(Map.of("senderId", name), false))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
