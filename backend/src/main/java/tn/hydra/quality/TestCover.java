package tn.hydra.quality;

import java.math.BigDecimal;
import java.util.List;

/** PF1, PF2, in plain Java: which quantity of an article the test reports cover, and which test its words suggest. */
public final class TestCover {

    /** quantity null: this report covers everything done so far. */
    public record Report(boolean conform, BigDecimal quantity) {}

    private TestCover() {}

    /** The part of done that conform reports cover, at most done. Two reports of 200 ml cover 400 ml. */
    public static BigDecimal covered(List<Report> reports, BigDecimal done) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Report r : reports) {
            if (!r.conform()) continue;
            if (r.quantity() == null) return done;
            sum = sum.add(r.quantity());
        }
        return sum.min(done);
    }

    /** One of the words (separated by commas) is written in the name of the article, as whole words, accents and capitals ignored. */
    public static boolean suggests(String words, String article) {
        if (words == null || article == null) return false;
        String name = " " + plain(article) + " ";
        for (String w : words.split(",")) {
            String p = plain(w);
            if (!p.isEmpty() && (name.contains(" " + p + " ") || name.contains(" " + p + "s "))) return true;
        }
        return false;
    }

    private static String plain(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ").trim();
    }
}
