package tn.hydra.common;

import java.math.BigInteger;

/**
 * Tunisian RIB (20 digits: bank 2 + branch 3 + account 13 + key 2). The key is checked like the French RIB key:
 * {@code 97 − ((first 18 digits × 100) mod 97)}. Research of 17/12/2026 (`39` §9.1): the formula was checked on one
 * published example only, so a wrong key is a <b>warning</b>, never a refusal (D139).
 */
public final class RibKey {

    private RibKey() {}

    /** True when the text is exactly 20 digits. */
    public static boolean wellFormed(String rib) {
        return rib != null && rib.matches("[0-9]{20}");
    }

    /** The expected key of a well-formed RIB (00–97). */
    public static int expectedKey(String rib) {
        if (!wellFormed(rib)) throw new IllegalArgumentException("RIB must be 20 digits");
        BigInteger first18 = new BigInteger(rib.substring(0, 18)).multiply(BigInteger.valueOf(100));
        return 97 - first18.mod(BigInteger.valueOf(97)).intValue();
    }

    /** True when the last two digits match the expected key. */
    public static boolean keyMatches(String rib) {
        return wellFormed(rib) && expectedKey(rib) == Integer.parseInt(rib.substring(18));
    }

    /** « •••• 1234 »: the last four digits only, for users without CASH_POT_MANAGE. */
    public static String masked(String rib) {
        if (rib == null || rib.length() < 4) return null;
        return "•••• " + rib.substring(rib.length() - 4);
    }
}
