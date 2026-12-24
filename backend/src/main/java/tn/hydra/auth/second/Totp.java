package tn.hydra.auth.second;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.OptionalLong;

/** The code of six digits that changes every 30 seconds (RFC 6238). Every authenticator application knows it, and it needs no network. */
final class Totp {

    static final int SECONDS = 30;
    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private Totp() {}

    static long stepAt(long epochSeconds) { return epochSeconds / SECONDS; }

    static String code(byte[] secret, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int at = h[h.length - 1] & 0xf;
            int number = ByteBuffer.wrap(h, at, 4).getInt() & 0x7fffffff;
            return "%06d".formatted(number % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The step this code belongs to: now, or 30 seconds before or after, for a phone that is a little wrong. */
    static OptionalLong match(byte[] secret, String code, long epochSeconds) {
        long now = stepAt(epochSeconds);
        for (long step : new long[] {now, now - 1, now + 1}) {
            if (MessageDigest.isEqual(code(secret, step).getBytes(StandardCharsets.UTF_8), code.getBytes(StandardCharsets.UTF_8))) return OptionalLong.of(step);
        }
        return OptionalLong.empty();
    }

    /** What the application reads: the QR image holds this text. */
    static String address(String email, String secret) {
        return "otpauth://totp/HYDRA:" + URLEncoder.encode(email, StandardCharsets.UTF_8) + "?secret=" + secret + "&issuer=HYDRA";
    }

    /** Base 32: the letters a person can type when the camera does not work. */
    static String letters(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte b : bytes) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                s.append(LETTERS.charAt((buffer >> bits) & 31));
            }
        }
        if (bits > 0) s.append(LETTERS.charAt((buffer << (5 - bits)) & 31));
        return s.toString();
    }
}
