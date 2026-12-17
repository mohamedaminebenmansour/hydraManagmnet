package tn.hydra.cash;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * F4 (CEN-01, CEN-05): how HYDRA decides that two third-party names are the same company.
 * Pure Java, no database. {@link #nameKey} must give the same result as the SQL function
 * {@code hydra_party_name_key} (V62); PartyDuplicateTest compares them.
 */
public final class PartyIdentity {

    private PartyIdentity() { }

    /** Same letters, same order as V62 (both cases, so the SQL result does not depend on the locale). */
    private static final String ACCENTS = "àâäáãåçéèêëíìîïñóòôöõúùûüýÿÀÂÄÁÃÅÇÉÈÊËÍÌÎÏÑÓÒÔÖÕÚÙÛÜÝŸ";
    private static final String PLAIN   = "aaaaaaceeeeiiiinooooouuuuyyaaaaaaceeeeiiiinooooouuuuyy";

    /** Legal forms and small words that do not identify a company. Same list as V62. */
    private static final Set<String> NOISE = Set.of(
            "ste", "societe", "sarl", "suarl", "sa", "sas", "ets", "etablissement", "etablissements",
            "entreprise", "ent", "cie", "compagnie", "et", "fils", "freres",
            "de", "des", "du", "la", "le", "les", "d", "l");

    /** « STE BEN SALAH SARL » → « ben salah ». Only noise words → the cleaned name itself. */
    public static String nameKey(String name) {
        if (name == null) return "";
        String s = name.toLowerCase(Locale.ROOT)
                .replace("Œ", "oe").replace("œ", "oe").replace("Æ", "ae").replace("æ", "ae");
        StringBuilder plain = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) {
            int i = ACCENTS.indexOf(ch);
            plain.append(i >= 0 ? PLAIN.charAt(i) : ch);
        }
        String base = plain.toString().replaceAll("[^a-z0-9]+", " ").trim();
        List<String> kept = new ArrayList<>();
        for (String w : base.split(" ")) {
            if (!w.isEmpty() && !NOISE.contains(w)) kept.add(w);
        }
        return kept.isEmpty() ? base : String.join(" ", kept);
    }

    /**
     * Why two keys look like the same company, or null. Rules, in order:
     * same key; all words of the shorter name are in the longer one (at least 2 words, or one word of 5+ letters);
     * a small typo (at most 2 letters apart on names of 8+ letters).
     */
    public static String similarity(String keyA, String keyB) {
        if (keyA == null || keyB == null || keyA.isBlank() || keyB.isBlank()) return null;
        if (keyA.equals(keyB)) return "Même nom";
        Set<String> a = words(keyA), b = words(keyB);
        Set<String> small = a.size() <= b.size() ? a : b, big = small == a ? b : a;
        boolean meaningful = small.size() >= 2 || small.iterator().next().length() >= 5;
        if (meaningful && big.containsAll(small)) return "Nom proche";
        if (Math.min(keyA.length(), keyB.length()) >= 8 && distance(keyA, keyB) <= 2) return "Nom proche";
        return null;
    }

    private static Set<String> words(String key) {
        return new HashSet<>(List.of(key.split(" ")));
    }

    /** Levenshtein distance, stopped early above 2. */
    private static int distance(String x, String y) {
        if (Math.abs(x.length() - y.length()) > 2) return 3;
        int[] prev = new int[y.length() + 1], cur = new int[y.length() + 1];
        for (int j = 0; j <= y.length(); j++) prev[j] = j;
        for (int i = 1; i <= x.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= y.length(); j++) {
                int cost = x.charAt(i - 1) == y.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[y.length()];
    }
}
