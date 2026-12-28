package com.erp.modules.notifications.service.channel;

import java.util.Optional;

/** Phone numbers as SMS providers want them: country code first, digits only (255712345678). */
public final class PhoneNumbers {

    private static final String TANZANIA = "255";

    private PhoneNumbers() {
    }

    /** Empty when it is not a number that can get an SMS. 0712…, 712… and +255712… are the same. */
    public static Optional<String> international(String typed) {
        String digits = typed == null ? "" : typed.replaceAll("[\\s().-]", "");
        if (digits.startsWith("+")) {
            digits = digits.substring(1);
        } else if (digits.startsWith("00")) {
            digits = digits.substring(2);
        } else if (digits.matches("0[67]\\d{8}")) {
            digits = TANZANIA + digits.substring(1);
        } else if (digits.matches("[67]\\d{8}")) {
            digits = TANZANIA + digits;
        }
        boolean valid = digits.startsWith(TANZANIA) ? digits.matches("255[67]\\d{8}")
                : digits.matches("[1-9]\\d{9,14}");
        return valid ? Optional.of(digits) : Optional.empty();
    }
}
