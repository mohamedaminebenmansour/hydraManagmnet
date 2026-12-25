package tn.hydra.notice.push;

import com.sun.net.httpserver.HttpServer;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** T184: a false service of notices and its browsers. It opens the envelope as a browser does. Nothing leaves this computer. */
final class FalsePushService {

    /** address: the true one, of the « real » service. text: opened with the key of the browser. */
    record Notice(String address, String text, String urgency, String signature) {}

    record Browser(String address, KeyPair keys, byte[] auth) {
        String json() {
            return "{\"endpoint\":\"" + address + "\",\"p256dh\":\"" + PushKeys.b64(raw()) + "\",\"auth\":\"" + PushKeys.b64(auth) + "\"}";
        }

        byte[] raw() { return PushKeys.raw(((ECPublicKey) keys.getPublic()).getW()); }
    }

    final List<Notice> notices = new CopyOnWriteArrayList<>();
    private final Map<String, Browser> browsers = new ConcurrentHashMap<>();
    /** What it answers now, and for one address. */
    volatile int answer = 201;
    final Map<String, Integer> answers = new ConcurrentHashMap<>();
    volatile String sendsTo;
    private final HttpServer server;

    FalsePushService() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", x -> {
            String to = x.getRequestHeaders().getFirst("X-Push-To");
            byte[] body = x.getRequestBody().readAllBytes();
            int code = answers.getOrDefault(to, answer);
            if (code == 201) notices.add(new Notice(to, open(browsers.get(to), body), x.getRequestHeaders().getFirst("Urgency"), x.getRequestHeaders().getFirst("Authorization")));
            if (sendsTo != null) x.getResponseHeaders().add("Location", sendsTo);
            x.sendResponseHeaders(code, -1);
            x.close();
        });
        server.start();
    }

    String url() { return "http://127.0.0.1:" + server.getAddress().getPort() + "/"; }

    Browser browser() { return browser("https://fcm.googleapis.com/fcm/send/" + UUID.randomUUID()); }

    Browser browser(String address) {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(Curve.P256);
            Browser b = new Browser(address, g.generateKeyPair(), UUID.randomUUID().toString().substring(0, 16).getBytes(StandardCharsets.US_ASCII));
            browsers.put(address, b);
            return b;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    List<String> to(Browser b) { return notices.stream().filter(n -> n.address().equals(b.address())).map(Notice::text).toList(); }

    /** RFC 8188 and RFC 8291, from the side of the browser. */
    static String open(Browser b, byte[] body) {
        try {
            byte[] salt = Arrays.copyOf(body, 16), sender = Arrays.copyOfRange(body, 21, 21 + body[20]), closed = Arrays.copyOfRange(body, 21 + body[20], body.length);
            KeyAgreement both = KeyAgreement.getInstance("ECDH");
            both.init(b.keys().getPrivate());
            both.doPhase(PushKeys.open(sender), true);
            byte[] input = hkdf(b.auth(), both.generateSecret(), concat("WebPush: info\0".getBytes(), b.raw(), sender), 32);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(hkdf(salt, input, "Content-Encoding: aes128gcm\0".getBytes(), 16), "AES"),
                    new GCMParameterSpec(128, hkdf(salt, input, "Content-Encoding: nonce\0".getBytes(), 12)));
            byte[] open = c.doFinal(closed);
            return new String(open, 0, open.length - 1, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] hkdf(byte[] salt, byte[] key, byte[] info, int size) throws GeneralSecurityException {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(salt, "HmacSHA256"));
        byte[] root = m.doFinal(key);
        m.init(new SecretKeySpec(root, "HmacSHA256"));
        return Arrays.copyOf(m.doFinal(concat(info, new byte[]{1})), size);
    }

    private static byte[] concat(byte[]... all) {
        byte[] out = new byte[Arrays.stream(all).mapToInt(a -> a.length).sum()];
        int at = 0;
        for (byte[] a : all) { System.arraycopy(a, 0, out, at, a.length); at += a.length; }
        return out;
    }
}
