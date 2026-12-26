package tn.hydra.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * T179 (CK-8): an amount in Arabic words, dinars and millimes, the sister of {@link AmountInWords}. Pure, no library, no model.
 * « دينار » and « مليم » are masculine: 3 to 10 take ة and a plural, 11 to 99 a singular with ا, a round hundred the plain singular.
 */
public final class AmountInArabic {

    private static final String[] ONES = {"", "واحد", "اثنان", "ثلاثة", "أربعة", "خمسة", "ستة", "سبعة", "ثمانية", "تسعة", "عشرة", "أحد عشر", "اثنا عشر", "ثلاثة عشر", "أربعة عشر", "خمسة عشر",
            "ستة عشر", "سبعة عشر", "ثمانية عشر", "تسعة عشر"};
    private static final String[] TENS = {"", "", "عشرون", "ثلاثون", "أربعون", "خمسون", "ستون", "سبعون", "ثمانون", "تسعون"};
    private static final String[] HUNDREDS = {"", "مائة", "مائتان", "ثلاثمائة", "أربعمائة", "خمسمائة", "ستمائة", "سبعمائة", "ثمانمائة", "تسعمائة"};

    private AmountInArabic() {}

    public static String of(BigDecimal amount) {
        BigDecimal exact = amount.setScale(3, RoundingMode.UNNECESSARY);
        if (exact.signum() < 0 || exact.compareTo(new BigDecimal("1000000000000")) >= 0) throw new IllegalArgumentException("amount out of range: " + amount);
        long millimes = exact.movePointRight(3).longValueExact(), dinars = millimes / 1000;
        int rest = (int) (millimes % 1000);
        String d = counted(dinars, "دينار", "ديناران", "دنانير", "دينارا"), m = counted(rest, "مليم", "مليمان", "مليمات", "مليما");
        return rest == 0 ? d : dinars == 0 ? m : d + " و" + m;
    }

    /** one: singular; two: dual; few: 3 to 10; many: 11 to 99. */
    private static String counted(long n, String one, String two, String few, String many) {
        if (n == 0) return "صفر " + one;
        if (n == 1) return one + " واحد";
        if (n == 2) return two;
        int end = (int) (n % 100);
        // « مائة ودينار واحد », « ألف وديناران »: after a hundred, one and two are said by the noun itself
        if (end == 1) return words(n - 1) + " و" + one + " واحد";
        if (end == 2) return words(n - 2) + " و" + two;
        String said = words(n);
        if (end == 0 && said.endsWith("ان")) said = said.substring(0, said.length() - 1);                  // مائتان → مائتا دينار, ألفان → ألفا دينار
        else if (end == 0 && (said.endsWith("ألفا") || said.endsWith("مليونا") || said.endsWith("مليارا"))) said = said.substring(0, said.length() - 1);     // خمسون ألفا → خمسون ألف دينار
        return said + " " + (end == 0 ? one : end <= 10 ? few : many);
    }

    private static String words(long n) {
        StringBuilder out = new StringBuilder();
        long billions = n / 1_000_000_000, millions = n / 1_000_000 % 1000, thousands = n / 1000 % 1000, rest = n % 1000;
        group(out, billions, "مليار", "ملياران", "مليارات", "مليارا");
        group(out, millions, "مليون", "مليونان", "ملايين", "مليونا");
        group(out, thousands, "ألف", "ألفان", "آلاف", "ألفا");
        if (rest > 0) join(out, below(rest));
        return out.toString();
    }

    private static void group(StringBuilder out, long n, String one, String two, String few, String many) {
        if (n == 0) return;
        if (n == 1) { join(out, one); return; }
        if (n == 2) { join(out, two); return; }
        int end = (int) (n % 100);
        String said = below(n);
        if (n == 200) said = "مائتا";
        join(out, said + " " + (end == 0 || end == 1 || end == 2 ? one : end <= 10 ? few : many));
    }

    private static String below(long n) {
        StringBuilder out = new StringBuilder();
        int h = (int) (n / 100), r = (int) (n % 100);
        if (h > 0) out.append(HUNDREDS[h]);
        if (r > 0) join(out, r < 20 ? ONES[r] : r % 10 == 0 ? TENS[r / 10] : ONES[r % 10] + " و" + TENS[r / 10]);
        return out.toString();
    }

    private static void join(StringBuilder out, String s) { out.append(out.isEmpty() ? "" : " و").append(s); }
}
