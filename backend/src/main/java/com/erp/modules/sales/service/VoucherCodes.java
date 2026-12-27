package com.erp.modules.sales.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;

/** Voucher codes. A code is as good as cash: it is printed once and only its hash is kept. */
final class VoucherCodes {

    /** No 0, O, 1 or I, which are read wrong off a slip. */
    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 12;
    private static final SecureRandom RANDOM = new SecureRandom();

    record Code(String shown, String hash, String last4) {
        @Override
        public String toString() {
            return "Code[last4=" + last4 + "]";
        }
    }

    private VoucherCodes() {
    }

    static Code next() {
        StringBuilder plain = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            plain.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        }
        String p = plain.toString();
        return new Code(p.substring(0, 4) + "-" + p.substring(4, 8) + "-" + p.substring(8),
                hash(p), p.substring(LENGTH - 4));
    }

    /** The hash of a code however it was typed: any case, with or without dashes and spaces. */
    static String hash(String typed) {
        String plain = typed == null ? "" : typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(plain.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
