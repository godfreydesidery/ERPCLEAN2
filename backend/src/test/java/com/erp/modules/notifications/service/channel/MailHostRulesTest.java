package com.erp.modules.notifications.service.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MailHostRulesTest {

    private final MailHostRules shared = new MailHostRules(false);

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "10.0.0.5", "172.16.3.4", "192.168.1.10", "169.254.169.254",
            "100.64.0.1", "0.0.0.0", "::1", "fd00::1", "fe80::1", "::ffff:10.0.0.5", "localhost"})
    void aTenantCannotReachThePrivateNetwork(String host) {
        assertThatThrownBy(() -> shared.check(host, 587, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("private network");
    }

    @Test
    void publicAddressesPassOnMailPortsOnly() throws Exception {
        assertThat(MailHostRules.isPrivate(InetAddress.getByName("8.8.8.8"))).isFalse();
        assertThat(MailHostRules.isPrivate(InetAddress.getByName("2001:4860:4860::8888"))).isFalse();
        assertThatCode(() -> shared.check("8.8.8.8", 587, false)).doesNotThrowAnyException();
        assertThatThrownBy(() -> shared.check("8.8.8.8", 5432, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "http://smtp.example.com", "smtp.example.com/x", "a b", "smtp.example.com\n"})
    void onlyAServerNameIsAccepted(String host) {
        assertThatThrownBy(() -> shared.check(host, 587, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theOperatorAndACustomersOwnServerMayUseALocalMailServer() {
        assertThatCode(() -> shared.check("192.168.1.10", 25, true)).doesNotThrowAnyException();
        assertThatCode(() -> new MailHostRules(true).check("192.168.1.10", 1025, false))
                .doesNotThrowAnyException();
    }
}
