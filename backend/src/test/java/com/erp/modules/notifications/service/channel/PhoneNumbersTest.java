package com.erp.modules.notifications.service.channel;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class PhoneNumbersTest {

    @ParameterizedTest
    @ValueSource(strings = {"0712345678", "712345678", "+255712345678", "255712345678",
            "00255712345678", "0712 345 678", "+255 (712) 345-678"})
    void everyUsualWayOfWritingATanzanianMobileIsTheSameNumber(String typed) {
        assertThat(PhoneNumbers.international(typed)).contains("255712345678");
    }

    @Test
    void keepsAForeignNumber() {
        assertThat(PhoneNumbers.international("+254 712 345678")).contains("254712345678");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "abc", "07123", "0222123456", "255222123456", "07123456789",
            "0712345678 / 0755000111", "2557123456789"})
    void refusesWhatCannotGetAnSms(String typed) {
        assertThat(PhoneNumbers.international(typed)).isEmpty();
    }
}
