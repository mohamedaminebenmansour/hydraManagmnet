package tn.hydra.trial;

import tn.hydra.common.WordMatch;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** T189 (docs/modules/trial/spec.md TR9): the words of a person without the figures, and without the names that HYDRA knows. Fixed rules; a misspelled name stays, so the gérant reads before copying. */
final class SupportText {

    private static final Pattern FIGURE = Pattern.compile("\\p{N}(?:[\\p{N}\\s.,/'’]*\\p{N})?"), WORD = Pattern.compile("\\p{L}+"), TWICE = Pattern.compile("\\[nom](?:[\\s-]+\\[nom])+");
    /** Words that are in the names of companies and chantiers, and in every sentence: they say nothing of who. */
    private static final Set<String> USUAL = Set.of("banque", "caisse", "compte", "chantier", "depot", "societe", "entreprise", "etablissements", "travaux", "conduite", "reseau", "station", "projet",
            "materiel", "transport", "location", "fournisseur", "tube", "tubes", "tuyaux", "pose", "avec", "dans", "pour", "sans", "nord", "lot", "les", "des", "sur", "une", "est", "que", "qui", "pas", "tout", "avance",
            "chef", "gerant", "gerante", "finance", "achat", "achats", "magasin", "bureau", "conducteur");

    private final Set<String> names = new HashSet<>();
    /** A name of several words goes whole, usual words too: « Finance Un », « PRJ-A Conduite nord ». */
    private final Set<List<String>> whole = new HashSet<>();
    private int longest;

    SupportText(Collection<String> known) {
        for (String name : known) {
            List<String> said = new ArrayList<>();
            Matcher m = WORD.matcher(name == null ? "" : name);
            while (m.find()) {
                String w = WordMatch.plain(m.group());
                said.add(w);
                if (w.length() > 2 && !USUAL.contains(w)) names.add(w);
            }
            if (said.size() > 1) { whole.add(said); longest = Math.max(longest, said.size()); }
        }
    }

    String clean(String words) {
        List<int[]> at = new ArrayList<>();
        List<String> said = new ArrayList<>();
        Matcher m = WORD.matcher(words);
        while (m.find()) { at.add(new int[] {m.start(), m.end()}); said.add(WordMatch.plain(m.group())); }
        StringBuilder s = new StringBuilder();
        int from = 0;
        for (int i = 0; i < said.size(); ) {
            int n = Math.min(longest, said.size() - i);
            while (n > 1 && !whole.contains(said.subList(i, i + n))) n--;
            if (n > 1 || names.contains(said.get(i))) {
                s.append(words, from, at.get(i)[0]).append("[nom]");
                from = at.get(i + Math.max(n, 1) - 1)[1];
            }
            i += Math.max(n, 1);
        }
        s.append(words.substring(from));
        return FIGURE.matcher(TWICE.matcher(s).replaceAll("[nom]")).replaceAll("#");
    }
}
