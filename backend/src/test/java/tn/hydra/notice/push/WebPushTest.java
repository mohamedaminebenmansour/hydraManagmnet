package tn.hydra.notice.push;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.Signature;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T184: the envelope, the signature, the addresses and the rules of time. Without a server. */
class WebPushTest {

    private static final UUID A = UUID.randomUUID();
    private static final Instant WEDNESDAY = Instant.parse("2026-12-23T09:00:00Z"), NIGHT = Instant.parse("2026-12-23T22:00:00Z"), SUNDAY = Instant.parse("2026-12-27T09:00:00Z");

    private static byte[] b(String s) { return Base64.getUrlDecoder().decode(s); }

    /** RFC 8291, section 5 and appendix A: the same input gives the same bytes. */
    @Test
    void theEnvelope_isTheOneOfTheStandard() throws Exception {
        BigInteger secret = new BigInteger(1, b("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw"));
        KeyFactory f = KeyFactory.getInstance("EC");
        KeyPair once = new KeyPair(f.generatePublic(new ECPublicKeySpec(Curve.times(secret), Curve.P256)), f.generatePrivate(new ECPrivateKeySpec(secret, Curve.P256)));
        byte[] closed = PushEnvelope.close("When I grow up, I want to be a watermelon".getBytes(StandardCharsets.UTF_8),
                b("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4"), b("BTBZMqHH6r4Tts7J_aSIgg"), once, b("DGv6ra1nlYgDCS1FRnbzlw"));
        assertThat(PushKeys.b64(closed)).isEqualTo("DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN");
    }

    @Test
    void theSignature_isReadWithTheKeyGivenToTheBrowser_andOneSecretGivesTheSameKeys() throws Exception {
        PushKeys keys = new PushKeys("invented secret");
        String line = keys.signature("https://fcm.googleapis.com", "https://hydra.test", WEDNESDAY);
        String jwt = line.substring("vapid t=".length(), line.indexOf(", k=")), shared = line.substring(line.indexOf(", k=") + 4);
        assertThat(shared).isEqualTo(keys.shared()).isEqualTo(new PushKeys("invented secret").shared()).isNotEqualTo(new PushKeys("another").shared());
        String[] p = jwt.split("\\.");
        assertThat(new String(b(p[1]))).isEqualTo("{\"aud\":\"https://fcm.googleapis.com\",\"exp\":" + (WEDNESDAY.getEpochSecond() + 43200) + ",\"sub\":\"https://hydra.test\"}");
        Signature s = Signature.getInstance("SHA256withECDSAinP1363Format");
        s.initVerify(PushKeys.open(b(shared)));
        s.update((p[0] + "." + p[1]).getBytes());
        assertThat(s.verify(b(p[2]))).isTrue();
        assertThat(new PushKeys(" ").ready()).isFalse();
    }

    /** The address is written by a browser, so by anybody: it must never make the server call something inside, or another site. */
    @Test
    void onlyKnownServices_overHttps() {
        PushSender sender = new PushSender(new PushKeys("x"), List.of("fcm.googleapis.com", ".notify.windows.com"), "https://hydra.test", "");
        assertThat(List.of("https://fcm.googleapis.com/fcm/send/a", "https://FCM.googleapis.com:443/x", "https://db5.notify.windows.com/w/?token=a")).allMatch(sender::known);
        for (String no : List.of("http://fcm.googleapis.com/a", "https://fcm.googleapis.com:8080/a", "https://fcm.googleapis.com@127.0.0.1/a", "https://a@fcm.googleapis.com/a", "https://127.0.0.1/a",
                "https://localhost/a", "https://169.254.169.254/latest", "https://fcm.googleapis.com.evil.test/a", "https://evilfcm.googleapis.com/a", "https://notify.windows.com.evil.test/",
                "https://.notify.windows.com/a", "file:///etc/passwd", "https:///a", "fcm.googleapis.com/a", "https://fcm.googleapis.com/a b", "")) assertThat(sender.known(no)).as(no).isFalse();
    }

    @Test
    void theHours_andTenMinutes_exceptADanger() {
        PushRules.Hours h = new PushRules.Hours(LocalTime.of(7, 0), LocalTime.of(19, 0), false);
        PushRules.Thing pay = thing(PushKind.PAYMENT), danger = thing(PushKind.DANGER);
        List<PushRules.Thing> both = List.of(pay, danger);
        assertThat(PushRules.leaves(both, h, null, WEDNESDAY)).isEqualTo(both);
        assertThat(PushRules.leaves(both, h, null, NIGHT)).containsExactly(danger);
        assertThat(PushRules.leaves(both, h, null, SUNDAY)).containsExactly(danger);
        assertThat(PushRules.leaves(both, new PushRules.Hours(h.from(), h.to(), true), null, SUNDAY)).isEqualTo(both);
        assertThat(PushRules.leaves(both, h, new PushRules.Last(WEDNESDAY.minusSeconds(599), false), WEDNESDAY)).containsExactly(danger);
        assertThat(PushRules.leaves(both, h, new PushRules.Last(WEDNESDAY.minusSeconds(599), true), WEDNESDAY)).isEmpty();
        assertThat(PushRules.leaves(both, h, new PushRules.Last(WEDNESDAY.minusSeconds(600), true), WEDNESDAY)).isEqualTo(both);
        assertThat(PushRules.open(h, Instant.parse("2026-12-23T06:00:00Z"))).as("07:00 in Tunis").isTrue();
        assertThat(PushRules.open(h, Instant.parse("2026-12-23T18:00:00Z"))).as("19:00 in Tunis").isFalse();
    }

    @Test
    void theWords() {
        assertThat(PushRules.words(List.of(thing(PushKind.URGENT)))).isEqualTo(new PushRules.Words("Un message urgent attend.", "/a-ecouter"));
        assertThat(PushRules.words(List.of(thing(PushKind.PAYMENT), thing(PushKind.PAYMENT))).text()).isEqualTo("2 paiements attendent votre décision.");
        assertThat(PushRules.words(List.of(thing(PushKind.PAYMENT), thing(PushKind.QUESTION), thing(PushKind.REFUSED)))).isEqualTo(new PushRules.Words("3 choses vous attendent.", "/"));
        assertThat(PushRules.words(List.of(thing(PushKind.PAYMENT), thing(PushKind.DANGER))).text()).isEqualTo("Un danger est signalé. En tout, 2 choses vous attendent.");
        assertThat(DeviceName.of("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/140.0 Mobile Safari/537.36")).isEqualTo("Chrome sur Android");
        assertThat(DeviceName.of("Mozilla/5.0 (Windows NT 10.0) Chrome/140.0 Safari/537.36 Edg/140.0")).isEqualTo("Edge sur Windows");
        assertThat(DeviceName.of(null)).isEqualTo("Navigateur");
    }

    private static PushRules.Thing thing(PushKind k) { return new PushRules.Thing(A, k, UUID.randomUUID(), WEDNESDAY); }
}
