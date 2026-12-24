package tn.hydra.auth.second;

import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Closes the secret of a phone with the key of the server (HYDRA_SECRET_KEY), so a copy of the database alone gives no code.
 * Without a key (a test server) the secret is kept open, and the server says so when it starts.
 */
@Component
public class SecretBox {

    private static final String CLOSED = "v1:", OPEN = "open:";
    private static final int IV = 12, TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final byte[] key;

    SecretBox(@Value("${hydra.secret-key:}") String key) {
        this.key = key.isBlank() ? null : sha256(key.trim());
        if (this.key == null) LoggerFactory.getLogger(SecretBox.class).warn("HYDRA_SECRET_KEY is empty: the secrets of the sign-in in two steps are not encrypted. Never on a real server.");
    }

    public byte[] random(int size) {
        byte[] b = new byte[size];
        random.nextBytes(b);
        return b;
    }

    /** owner: the person the secret belongs to. A closed secret copied to another person does not open. */
    String close(byte[] secret, String owner) {
        if (key == null) return OPEN + Base64.getEncoder().encodeToString(secret);
        byte[] iv = random(IV), closed = cipher(Cipher.ENCRYPT_MODE, iv, secret, owner), all = Arrays.copyOf(iv, IV + closed.length);
        System.arraycopy(closed, 0, all, IV, closed.length);
        return CLOSED + Base64.getEncoder().encodeToString(all);
    }

    byte[] open(String box, String owner) {
        if (box.startsWith(OPEN)) return Base64.getDecoder().decode(box.substring(OPEN.length()));
        if (key == null) throw new IllegalStateException("HYDRA_SECRET_KEY is missing: this server cannot read the secrets of the sign-in in two steps");
        byte[] all = Base64.getDecoder().decode(box.substring(CLOSED.length()));
        return cipher(Cipher.DECRYPT_MODE, Arrays.copyOf(all, IV), Arrays.copyOfRange(all, IV, all.length), owner);
    }

    /** For a long random text that is only compared: a code on paper, the cookie of a device, the token of a phone. */
    public String print(String text) {
        try {
            if (key == null) return HexFormat.of().formatHex(sha256(text));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private byte[] cipher(int mode, byte[] iv, byte[] data, String owner) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(owner.getBytes(StandardCharsets.UTF_8));
            return c.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The secret of the sign-in in two steps cannot be read: is HYDRA_SECRET_KEY the one of this data?", e);
        }
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
