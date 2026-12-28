package com.erp.modules.notifications.service.channel;

import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.net.ssl.SSLHandshakeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * SMS through Beem Africa (docs.beem.africa). Beem has no way to recognise a repeated request, so after
 * no clear answer the message is never sent again.
 */
@Component
public class BeemAdapter implements ChannelAdapter {

    public static final String CODE = "beem";

    private static final Logger log = LoggerFactory.getLogger(BeemAdapter.class);
    private static final int ACCEPTED = 100;
    private static final int BEEM_INTERNAL_ERROR = 103;

    private final ObjectMapper json;
    private final URI endpoint;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public BeemAdapter(ObjectMapper json,
                       @Value("${erp.sms.beem-url:https://apisms.beem.africa/v1/send}") String endpoint) {
        this.json = json;
        this.endpoint = URI.create(endpoint);
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.SMS;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String displayName() {
        return "Beem";
    }

    @Override
    public List<Field> fields() {
        return List.of(
                new Field("senderId", "Sender name", false, true),
                new Field("apiKey", "API key", true, true),
                new Field("secretKey", "Secret key", true, true));
    }

    @Override
    public void check(Map<String, String> settings, boolean platformAccount) {
        if (!settings.getOrDefault("senderId", "").matches("[A-Za-z0-9][A-Za-z0-9 ._&-]{0,10}")) {
            throw new IllegalArgumentException("The sender name may have up to 11 letters and "
                    + "numbers, the same as in your Beem account.");
        }
    }

    @Override
    public boolean keepsSecrets(Map<String, String> before, Map<String, String> after) {
        return true; // They only ever go to Beem.
    }

    @Override
    public String recipient(String typed) {
        return PhoneNumbers.international(typed).orElseThrow(() -> new IllegalArgumentException(
                "Enter a valid mobile number, such as 0712345678."));
    }

    @Override
    public void send(Connection connection, OutboundMessage message) throws SendFailure {
        HttpResponse<String> response;
        try {
            response = http.send(request(connection, message),
                    HttpResponse.BodyHandlers.ofString());
        } catch (ConnectException | HttpConnectTimeoutException | SSLHandshakeException e) {
            log.warn("SMS not sent: {}", e.toString());
            throw SendFailure.refused("Could not connect to Beem.", e);
        } catch (IOException e) {
            log.warn("SMS outcome unknown: {}", e.toString());
            throw unknown(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unknown(e);
        }
        judge(response.statusCode(), response.body());
    }

    private HttpRequest request(Connection connection, OutboundMessage message) throws SendFailure {
        // Null when a key is missing: the API would answer 401 anyway.
        String keys = connection.secrets().get("apiKey") + ":" + connection.secrets().get("secretKey");
        String body;
        try {
            body = json.writeValueAsString(Map.of(
                    "source_addr", connection.settings().getOrDefault("senderId", ""),
                    "schedule_time", "",
                    "encoding", 0,
                    "message", SmsText.of(connection, message),
                    "recipients", List.of(Map.of("recipient_id", 1, "dest_addr", message.to()))));
        } catch (JsonProcessingException e) {
            throw SendFailure.refused("The message could not be prepared.", e);
        }
        return HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Basic " + Base64.getEncoder()
                        .encodeToString(keys.getBytes(StandardCharsets.UTF_8)))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    /** Returns when Beem took the message; otherwise says whether it surely did not. */
    void judge(int status, String body) throws SendFailure {
        JsonNode answer;
        try {
            answer = json.readTree(body == null ? "" : body);
        } catch (JsonProcessingException e) {
            answer = json.createObjectNode();
        }
        int code = answer.path("code").asInt(0);
        if (status == 200 && code == ACCEPTED) {
            if (answer.path("valid").asInt(1) > 0) {
                return;
            }
            throw SendFailure.refused(answer.path("opted_out").asInt(0) > 0
                    ? "This person has opted out of SMS." : "Beem does not accept this phone number.",
                    null);
        }
        log.warn("Beem did not take an SMS: http={} code={}", status, code);
        if (code == BEEM_INTERNAL_ERROR || status >= 500 || (code == 0 && status / 100 == 2)) {
            throw unknown(null);
        }
        throw SendFailure.refused(switch (code) {
            case 101, 115 -> "Beem does not accept this phone number.";
            case 102 -> "The Beem account has no SMS credit left. Top it up with Beem.";
            case 111, 121 -> "Beem does not accept the sender name. It must be approved and active in "
                    + "the Beem account.";
            case 120 -> "Beem refused the API key or secret key.";
            default -> status == 401 || status == 403 ? "Beem refused the API key or secret key."
                    : "Beem refused the message" + (code == 0 ? "." : " (code " + code + ").");
        }, null);
    }

    private static SendFailure unknown(Exception cause) {
        return SendFailure.uncertain(
                "Beem did not confirm the SMS, so it may or may not have been sent.", cause);
    }
}
