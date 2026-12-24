package tn.hydra.auth.second;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The official examples of RFC 6238 (appendix B, SHA-1, last six digits) and RFC 4648: any authenticator application gives the same code. */
class TotpTest {

    private static final byte[] SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void theExamplesOfTheStandard() {
        assertThat(Totp.code(SECRET, Totp.stepAt(59))).isEqualTo("287082");
        assertThat(Totp.code(SECRET, Totp.stepAt(1111111109))).isEqualTo("081804");
        assertThat(Totp.code(SECRET, Totp.stepAt(1234567890))).isEqualTo("005924");
        assertThat(Totp.code(SECRET, Totp.stepAt(20000000000L))).isEqualTo("353130");
        assertThat(Totp.letters("foobar".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTBOI");
    }

    @Test
    void aPhoneThirtySecondsWrongPasses_aMinuteWrongDoesNot() {
        long now = 1_800_000_000L;
        assertThat(Totp.match(SECRET, Totp.code(SECRET, Totp.stepAt(now) - 1), now)).hasValue(Totp.stepAt(now) - 1);
        assertThat(Totp.match(SECRET, Totp.code(SECRET, Totp.stepAt(now) + 1), now)).isPresent();
        assertThat(Totp.match(SECRET, Totp.code(SECRET, Totp.stepAt(now) - 2), now)).isEmpty();
    }

    @Test
    void aClosedSecretOpensWithItsKeyAndItsPersonOnly() {
        SecretBox box = new SecretBox("a key of the server");
        String closed = box.close(SECRET, "person-1");
        assertThat(closed).startsWith("v1:").isNotEqualTo(box.close(SECRET, "person-1"));
        assertThat(box.open(closed, "person-1")).isEqualTo(SECRET);
        assertThatThrownBy(() -> box.open(closed, "person-2")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretBox("another key").open(closed, "person-1")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretBox("").open(closed, "person-1")).isInstanceOf(IllegalStateException.class);
    }
}
