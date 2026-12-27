package tn.hydra.document.service;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * T302: the marks of the revisions of one document. By itself HYDRA writes Rev.0, Rev.A … Rev.Z, Rev.AA. A mark typed by a person (« V2.1 »)
 * has its own order: it never moves this row, and it never stops it.
 */
final class RevisionNumbers {

    private static final Pattern OWN = Pattern.compile("REV\\.(0|[A-Z]{1,2})");

    private RevisionNumbers() {}

    /** The mark after the highest one HYDRA would write. A free one, always. */
    static String next(Collection<String> used) {
        if (used.isEmpty()) return "Rev.0";
        int highest = 0;
        for (String label : used) {
            Matcher m = OWN.matcher(label.trim().toUpperCase(Locale.ROOT));
            if (m.matches()) highest = Math.max(highest, rank(m.group(1)));
        }
        String label;
        do label = "Rev." + letters(++highest); while (taken(used, label));
        return label;
    }

    /** « v 2 », « V 2 » and « V_2 » give the same file name: one of them is enough. */
    static boolean taken(Collection<String> used, String label) {
        Set<String> names = used.stream().map(RevisionNumbers::asFile).collect(Collectors.toSet());
        return names.contains(asFile(label));
    }

    private static String asFile(String label) { return label.trim().replace(' ', '_').toUpperCase(Locale.ROOT); }

    private static int rank(String letters) {
        if ("0".equals(letters)) return 0;
        int n = 0;
        for (char c : letters.toCharArray()) n = n * 26 + (c - 'A' + 1);
        return n;
    }

    private static String letters(int rank) {
        StringBuilder b = new StringBuilder();
        for (int n = rank; n > 0; n = (n - 1) / 26) b.insert(0, (char) ('A' + (n - 1) % 26));
        return b.toString();
    }
}
