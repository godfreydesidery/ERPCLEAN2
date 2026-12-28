package com.erp.modules.notifications.service.channel;

import com.erp.modules.notifications.domain.entity.NotificationAccount;
import com.erp.platform.security.secrets.SecretCipher;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Encrypts and opens an account's secrets, each bound to its own row. */
@Component
public class AccountSecrets {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, String>> TEXT_MAP = new TypeReference<>() { };

    private final SecretCipher cipher;

    public AccountSecrets(SecretCipher cipher) {
        this.cipher = cipher;
    }

    public boolean ready() {
        return cipher.ready();
    }

    /** The encrypted form, or null when there is nothing to keep. */
    public String seal(NotificationAccount account, Map<String, String> secrets) {
        if (secrets.isEmpty()) {
            return null;
        }
        try {
            return cipher.encrypt(JSON.writeValueAsString(secrets), account.secretContext());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the secrets.", e);
        }
    }

    /** The secrets; an empty map when none are saved; empty when they cannot be opened. */
    public Optional<Map<String, String>> open(NotificationAccount account) {
        if (account.getSecrets() == null) {
            return Optional.of(Map.of());
        }
        return cipher.decrypt(account.getSecrets(), account.secretContext()).map(text -> {
            try {
                return JSON.readValue(text, TEXT_MAP);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Stored secrets are not readable.");
            }
        });
    }
}
