package tn.hydra.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** V1.1 (D139): RIB of 20 digits, key modulo 97 (a warning only), masked for users without CASH_POT_MANAGE. */
class RibKeyTest {

    @Test
    void keyIsNinetySevenMinusTheRestOfTheFirst18DigitsTimes100() {
        String first18 = "010203000000012345";
        int key = 97 - new java.math.BigInteger(first18 + "00").mod(java.math.BigInteger.valueOf(97)).intValue();
        String rib = first18 + String.format("%02d", key);
        assertThat(RibKey.wellFormed(rib)).isTrue();
        assertThat(RibKey.expectedKey(rib)).isEqualTo(key);
        assertThat(RibKey.keyMatches(rib)).isTrue();
        String wrong = first18 + String.format("%02d", (key + 1) % 98);
        assertThat(RibKey.keyMatches(wrong)).isFalse();
    }

    @Test
    void onlyTwentyDigitsAreWellFormed_andTheMaskKeepsFourDigits() {
        assertThat(RibKey.wellFormed("1234")).isFalse();
        assertThat(RibKey.wellFormed("0102030000000123456X")).isFalse();
        assertThat(RibKey.keyMatches(null)).isFalse();
        assertThat(RibKey.masked("01020300000001234567")).isEqualTo("•••• 4567");
        assertThat(RibKey.masked(null)).isNull();
    }
}
