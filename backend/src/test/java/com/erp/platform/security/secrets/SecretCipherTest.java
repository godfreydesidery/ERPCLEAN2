package com.erp.platform.security.secrets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SecretCipherTest {

    private static final String KEY = "a-test-key-that-is-long-enough-0001";
    private static final String OTHER = "another-test-key-long-enough-000002";

    @Test
    void opensWhatItSealedAndNeverRepeatsTheText() {
        SecretCipher cipher = new SecretCipher(KEY, "k1", "");
        String a = cipher.encrypt("pass word é", "row:1");
        assertThat(a).startsWith("v1:k1:").doesNotContain("pass");
        assertThat(cipher.encrypt("pass word é", "row:1")).isNotEqualTo(a);
        assertThat(cipher.decrypt(a, "row:1")).contains("pass word é");
    }

    @Test
    void aValueCopiedToAnotherRowOrDamagedDoesNotOpen() {
        SecretCipher cipher = new SecretCipher(KEY, "k1", "");
        String sealed = cipher.encrypt("secret", "row:1");
        assertThat(cipher.decrypt(sealed, "row:2")).isEmpty();
        assertThat(cipher.decrypt(sealed.substring(0, sealed.length() - 6) + "AAAAA=", "row:1")).isEmpty();
        assertThat(cipher.decrypt("v1:k1:%%%", "row:1")).isEmpty();
        assertThat(cipher.decrypt("plain text", "row:1")).isEmpty();
        assertThat(new SecretCipher(OTHER, "k1", "").decrypt(sealed, "row:1")).isEmpty();
    }

    @Test
    void anOldKeyStillOpensAfterTheKeyIsChanged() {
        String sealed = new SecretCipher(KEY, "k1", "").encrypt("secret", "row:1");
        SecretCipher changed = new SecretCipher(OTHER, "k2", "k1=" + KEY);
        assertThat(changed.decrypt(sealed, "row:1")).contains("secret");
        assertThat(changed.encrypt("secret", "row:1")).startsWith("v1:k2:");
    }

    @Test
    void startsWithoutAKeyButRefusesAWeakOne() {
        SecretCipher none = new SecretCipher("", "k1", "");
        assertThat(none.ready()).isFalse();
        assertThatThrownBy(() -> none.encrypt("x", "row:1")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretCipher("short", "k1", ""))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining("short\"");
        assertThatThrownBy(() -> new SecretCipher(KEY, "k1", "k1=" + OTHER))
                .isInstanceOf(IllegalStateException.class);
    }
}
