package tn.hydra.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** An amount in French words, dinars and millimes, as written on a « bon pour paiement » and on an invoice. The only one in HYDRA (D170). */
public final class AmountInWords {

    private static final String[] SMALL = {"zéro", "un", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf",
            "dix", "onze", "douze", "treize", "quatorze", "quinze", "seize"};
    private static final String[] TENS = {"", "dix", "vingt", "trente", "quarante", "cinquante", "soixante", "soixante",
            "quatre-vingt", "quatre-vingt"};

    private AmountInWords() {}

    public static String of(BigDecimal amount) {
        BigDecimal a = amount.setScale(3, RoundingMode.HALF_UP);
        long dinars = a.longValue();
        int millimes = a.remainder(BigDecimal.ONE).movePointRight(3).intValue();
        String words = number(dinars) + (dinars >= 1_000_000 && dinars % 1_000_000 == 0 ? " de" : "")
                + (dinars > 1 ? " dinars" : " dinar");
        if (millimes > 0) words += " et " + number(millimes) + (millimes > 1 ? " millimes" : " millime");
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    static String number(long n) {
        if (n == 0) return SMALL[0];
        StringBuilder s = new StringBuilder();
        long billions = n / 1_000_000_000, millions = n / 1_000_000 % 1000, thousands = n / 1000 % 1000, rest = n % 1000;
        if (billions > 0) add(s, number(billions) + (billions > 1 ? " milliards" : " milliard"));
        if (millions > 0) add(s, hundreds((int) millions, true) + (millions > 1 ? " millions" : " million"));
        if (thousands > 0) add(s, thousands == 1 ? "mille" : hundreds((int) thousands, false) + " mille");
        if (rest > 0) add(s, hundreds((int) rest, true));
        return s.toString();
    }

    /** plural: « cents » and « quatre-vingts » take an s at the end, but not before « mille ». */
    private static String hundreds(int n, boolean plural) {
        int h = n / 100, r = n % 100;
        if (h == 0) return tens(r, plural);
        String s = h == 1 ? "cent" : SMALL[h] + " cent" + (r == 0 && plural ? "s" : "");
        return r == 0 ? s : s + " " + tens(r, plural);
    }

    private static String tens(int n, boolean plural) {
        if (n < SMALL.length) return SMALL[n];
        int t = n / 10, u = n % 10;
        if (t == 7 || t == 9) u += 10;                              // soixante-dix, quatre-vingt-dix
        if (u == 0) return TENS[t] + (t == 8 && plural ? "s" : "");
        String unit = u < SMALL.length ? SMALL[u] : "dix-" + SMALL[u - 10];
        return TENS[t] + ((u == 1 || u == 11) && t < 8 ? " et " : "-") + unit;
    }

    private static void add(StringBuilder s, String part) {
        if (!s.isEmpty()) s.append(' ');
        s.append(part);
    }
}
