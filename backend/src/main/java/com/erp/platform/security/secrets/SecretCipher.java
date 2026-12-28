package com.erp.platform.security.secrets;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Encrypts secrets the application must be able to read back (mail passwords, provider API keys)
 * with AES-256-GCM. The key comes from {@code ERP_SECRETS_KEY} and is never stored in the database,
 * so a copy of the database alone does not reveal them.
 *
 * <p>Stored form: {@code v1:<key id>:<base64 of IV and ciphertext>}. The caller's {@code context}
 * (for example the row the secret belongs to) is authenticated with it, so a value copied into
 * another row does not open there.
 *
 * <p>Without a key the application still starts, because most installations store no such secret.
 * {@link #ready()} is then false and nothing can be encrypted. A key that is too short is refused
 * at start. To change the key, give the new one a new id and list the old one in
 * {@code ERP_SECRETS_PREVIOUS_KEYS} ({@code id=key}, comma separated).
 */
@Component
public class SecretCipher {

    private static final Logger log = LoggerFactory.getLogger(SecretCipher.class);
    private static final String FORMAT = "v1";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int MIN_KEY_LENGTH = 32;

    private final Map<String, SecretKeySpec> keys = new LinkedHashMap<>();
    private final String activeKeyId;
    private final SecureRandom random = new SecureRandom();

    public SecretCipher(@Value("${erp.secrets.key:}") String key,
                        @Value("${erp.secrets.key-id:k1}") String keyId,
                        @Value("${erp.secrets.previous-keys:}") String previousKeys) {
        this.activeKeyId = keyId.strip();
        if (!key.isBlank()) {
            keys.put(checkedId(activeKeyId), toKey(key.strip()));
        }
        for (String entry : previousKeys.split(",")) {
            if (entry.isBlank()) {
                continue;
            }
            int eq = entry.indexOf('=');
            if (eq < 1) {
                throw new IllegalStateException(
                        "ERP_SECRETS_PREVIOUS_KEYS must be a list of id=key, comma separated.");
            }
            String id = checkedId(entry.substring(0, eq).strip());
            if (keys.putIfAbsent(id, toKey(entry.substring(eq + 1).strip())) != null) {
                throw new IllegalStateException("Two secret keys have the same id: " + id);
            }
        }
        if (!ready()) {
            log.info("ERP_SECRETS_KEY is not set: account passwords and keys cannot be saved.");
        }
    }

    /** Whether secrets can be encrypted (a key is configured). */
    public boolean ready() {
        return keys.containsKey(activeKeyId);
    }

    public String encrypt(String plain, String context) {
        if (!ready()) {
            throw new IllegalStateException("No secret key is configured.");
        }
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            byte[] sealed = cipher(Cipher.ENCRYPT_MODE, keys.get(activeKeyId), iv, context)
                    .doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + sealed.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(sealed, 0, out, iv.length, sealed.length);
            return FORMAT + ":" + activeKeyId + ":" + Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed.", e);
        }
    }

    /** The secret, or empty when it cannot be opened (unknown key, wrong row, or damaged). */
    public Optional<String> decrypt(String stored, String context) {
        String[] parts = stored.split(":", 3);
        if (parts.length != 3 || !FORMAT.equals(parts[0]) || !keys.containsKey(parts[1])) {
            return Optional.empty();
        }
        try {
            byte[] all = Base64.getDecoder().decode(parts[2]);
            if (all.length <= IV_BYTES) {
                return Optional.empty();
            }
            byte[] iv = java.util.Arrays.copyOf(all, IV_BYTES);
            byte[] plain = cipher(Cipher.DECRYPT_MODE, keys.get(parts[1]), iv, context)
                    .doFinal(all, IV_BYTES, all.length - IV_BYTES);
            return Optional.of(new String(plain, StandardCharsets.UTF_8));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static Cipher cipher(int mode, SecretKeySpec key, byte[] iv, String context)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
        cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private static String checkedId(String id) {
        if (!id.matches("[a-z][a-z0-9]{0,31}")) {
            throw new IllegalStateException("A secret key id is 1 to 32 lower-case letters and "
                    + "digits, starting with a letter.");
        }
        return id;
    }

    private static SecretKeySpec toKey(String text) {
        if (text.length() < MIN_KEY_LENGTH) {
            throw new IllegalStateException("A secret key must have at least " + MIN_KEY_LENGTH
                    + " characters. Create one with: openssl rand -base64 32");
        }
        try {
            return new SecretKeySpec(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)), "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
