package tn.hydra.common;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** Fixed comparisons of two names, no learned model (AI-RULES 17). Used for the articles of the bordereau (T87) and the materials of an Excel list (T82). */
public final class WordMatch {

    private WordMatch() {}

    /** Letters and digits only: « Pose PEHD DN 110 » and « pose PEHD, DN110 » are the same words. */
    public static String letters(String s) {
        return s == null ? "" : plain(s).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /** The numbers of a name: a pipe DN110 is never proposed as close to a pipe DN160. */
    public static List<String> figures(String s) {
        return Arrays.stream(plain(Objects.requireNonNullElse(s, "")).split("[^0-9]+")).filter(x -> !x.isEmpty()).sorted().toList();
    }

    /** Part of the words the two names share, 0 to 1. */
    public static double closeness(String a, String b) {
        Set<String> x = words(a), y = words(b), both = new HashSet<>(x), all = new HashSet<>(x);
        both.retainAll(y);
        all.addAll(y);
        return all.isEmpty() ? 0 : (double) both.size() / all.size();
    }

    /** Same letters but one added, missing or changed: « cimment » and « ciment ». Short words are not compared. */
    public static boolean oneLetterApart(String a, String b) {
        String x = letters(a), y = letters(b);
        if (x.length() > y.length()) { String t = x; x = y; y = t; }
        if (x.length() < 6 || y.length() - x.length() > 1) return false;
        int i = 0;
        while (i < x.length() && x.charAt(i) == y.charAt(i)) i++;
        return x.length() == y.length() ? x.substring(Math.min(i + 1, x.length())).equals(y.substring(Math.min(i + 1, y.length()))) : x.substring(i).equals(y.substring(i + 1));
    }

    private static Set<String> words(String s) {
        return new HashSet<>(Arrays.stream(plain(Objects.requireNonNullElse(s, "")).split("[^\\p{L}\\p{N}]+")).filter(w -> w.length() > 2).toList());
    }

    /** Without accents nor capitals. */
    public static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
