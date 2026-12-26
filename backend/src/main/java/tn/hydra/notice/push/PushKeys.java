package tn.hydra.notice.push;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;

/**
 * The two signing keys of the server (RFC 8292), made from one secret (HYDRA_PUSH_KEY): the services know that a notice comes from this server.
 * Another secret = every device says yes again by itself at its next visit. Empty = no notice leaves.
 */
@Component
class PushKeys {

    /** The coordinates of a P-256 key. */
    private static final int SIZE = 32;

    private final PrivateKey secret;
    private final String shared;

    PushKeys(@Value("${hydra.push.key:}") String key) {
        if (key.isBlank()) {
            secret = null;
            shared = null;
            return;
        }
        try {
            ECParameterSpec curve = Curve.P256;
            byte[] seed = MessageDigest.getInstance("SHA-256").digest(("hydra-push:" + key.trim()).getBytes(StandardCharsets.UTF_8));
            BigInteger d = new BigInteger(1, seed).mod(curve.getOrder().subtract(BigInteger.ONE)).add(BigInteger.ONE);
            secret = KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(d, curve));
            shared = b64(raw(Curve.times(d)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HYDRA_PUSH_KEY cannot be used", e);
        }
    }

    boolean ready() { return secret != null; }

    /** What the browser asks for: « applicationServerKey ». */
    String shared() { return shared; }

    /** The line « Authorization » for this service, good for twelve hours. */
    String signature(String service, String contact, Instant now) throws GeneralSecurityException {
        String body = "{\"aud\":\"" + service + "\",\"exp\":" + (now.getEpochSecond() + 12 * 3600) + ",\"sub\":\"" + contact + "\"}";
        String text = b64("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8)) + "." + b64(body.getBytes(StandardCharsets.UTF_8));
        Signature s = Signature.getInstance("SHA256withECDSAinP1363Format");
        s.initSign(secret);
        s.update(text.getBytes(StandardCharsets.US_ASCII));
        return "vapid t=" + text + "." + b64(s.sign()) + ", k=" + shared;
    }

    static byte[] raw(ECPoint p) {
        byte[] out = new byte[1 + 2 * SIZE];
        out[0] = 4;
        put(p.getAffineX(), out, 1);
        put(p.getAffineY(), out, 1 + SIZE);
        return out;
    }

    /** The key of a browser. Refused when the point is not on the curve. */
    static ECPublicKey open(byte[] raw) throws GeneralSecurityException {
        if (raw.length != 1 + 2 * SIZE || raw[0] != 4) throw new GeneralSecurityException("not a P-256 key");
        ECPoint p = new ECPoint(new BigInteger(1, Arrays.copyOfRange(raw, 1, 1 + SIZE)), new BigInteger(1, Arrays.copyOfRange(raw, 1 + SIZE, raw.length)));
        if (!Curve.holds(p)) throw new GeneralSecurityException("not on the curve");
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(p, Curve.P256));
    }

    private static void put(BigInteger n, byte[] out, int at) {
        byte[] b = n.toByteArray();
        int from = Math.max(0, b.length - SIZE), length = b.length - from;
        System.arraycopy(b, from, out, at + SIZE - length, length);
    }

    static String b64(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }
}
