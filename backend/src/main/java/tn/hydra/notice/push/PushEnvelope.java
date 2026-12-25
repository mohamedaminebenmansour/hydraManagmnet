package tn.hydra.notice.push;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;
import java.util.Base64;

/** Closes the words for one browser (RFC 8291, aes128gcm): the service that carries them cannot read them. */
final class PushEnvelope {

    private static final int SALT = 16, RECORD = 4096, TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PushEnvelope() {}

    static byte[] close(String words, String p256dh, String auth) throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(Curve.P256, RANDOM);
        byte[] salt = new byte[SALT];
        RANDOM.nextBytes(salt);
        return close(words.getBytes(StandardCharsets.UTF_8), Base64.getUrlDecoder().decode(p256dh), Base64.getUrlDecoder().decode(auth), g.generateKeyPair(), salt);
    }

    static byte[] close(byte[] words, byte[] browser, byte[] auth, KeyPair once, byte[] salt) throws GeneralSecurityException {
        byte[] mine = PushKeys.raw(((ECPublicKey) once.getPublic()).getW());
        KeyAgreement both = KeyAgreement.getInstance("ECDH");
        both.init(once.getPrivate());
        both.doPhase(PushKeys.open(browser), true);
        byte[] input = expand(hmac(auth, both.generateSecret()), join(text("WebPush: info\0"), browser, mine), 32);
        byte[] root = hmac(salt, input);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(expand(root, text("Content-Encoding: aes128gcm\0"), 16), "AES"),
                new GCMParameterSpec(TAG_BITS, expand(root, text("Content-Encoding: nonce\0"), 12)));
        byte[] closed = c.doFinal(join(words, new byte[]{2}));     // 2: the last record
        return join(salt, ByteBuffer.allocate(5).putInt(RECORD).put((byte) mine.length).array(), mine, closed);
    }

    /** HKDF, one round: never more than 32 bytes are needed. */
    private static byte[] expand(byte[] key, byte[] info, int size) throws GeneralSecurityException {
        return Arrays.copyOf(hmac(key, join(info, new byte[]{1})), size);
    }

    private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(key, "HmacSHA256"));
        return m.doFinal(data);
    }

    private static byte[] text(String s) { return s.getBytes(StandardCharsets.US_ASCII); }

    private static byte[] join(byte[]... parts) {
        int size = 0;
        for (byte[] p : parts) size += p.length;
        ByteBuffer out = ByteBuffer.allocate(size);
        for (byte[] p : parts) out.put(p);
        return out.array();
    }
}
