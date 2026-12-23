package tn.hydra.project.article;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * T87 (docs/modules/project/identite-article.md AR3, AR4): which article of the bordereau may be this new line. Fixed rules on the words, no learned
 * model (AI-RULES 17). A rule only proposes: a person answers. Pure calculation.
 */
final class ArticleRules {

    /** A line, or an article that left the bordereau with its last line. id: the line, or the article. */
    record Item(UUID id, String section, String articleNo, String designation, String unit, BigDecimal quantity, BigDecimal unitPrice) {}

    /** The rules, the surest first. sure: the words are the same, only the writing or the place changed; these may be answered together. */
    enum Rule {
        SAME_WORDS(true, "Même numéro et même nom, écrits autrement ou dans une autre section"),
        SAME_NAME(false, "Même nom, autre numéro"),
        SAME_NUMBER(false, "Même numéro dans la même section, autre nom"),
        CLOSE_NAME(false, "Nom proche dans la même section, même unité et mêmes chiffres");

        final boolean sure;
        final String text;

        Rule(boolean sure, String text) {
            this.sure = sure;
            this.text = text;
        }
    }

    /** articles: more than one = the person chooses. */
    record Proposal(Rule rule, List<UUID> articles) {}

    private static final double CLOSE = 0.6;

    private ArticleRules() {}

    /** The proposal of each new line; a line without one is not in the map. An article found by a surer rule is not proposed again. */
    static Map<UUID, Proposal> propose(List<Item> lines, List<Item> articles) {
        Map<UUID, Proposal> out = new LinkedHashMap<>();
        Set<UUID> taken = new HashSet<>();
        for (Rule rule : Rule.values()) {
            Set<UUID> found = new HashSet<>();
            for (Item line : lines) {
                if (out.containsKey(line.id())) continue;
                List<UUID> match = articles.stream().filter(a -> !taken.contains(a.id()) && unitsAgree(line.unit(), a.unit()) && holds(rule, line, a)).map(Item::id).toList();
                if (match.isEmpty()) continue;
                out.put(line.id(), new Proposal(rule, match));
                found.addAll(match);
            }
            taken.addAll(found);
        }
        return out;
    }

    /** Two articles may be the same only when their units agree; an unknown unit does not forbid it. */
    static boolean unitsAgree(String a, String b) {
        return a == null || b == null || a.isBlank() || b.isBlank() || letters(a).equals(letters(b));
    }

    private static boolean holds(Rule rule, Item a, Item b) {
        boolean number = !letters(a.articleNo()).isEmpty() && letters(a.articleNo()).equals(letters(b.articleNo()));
        boolean noNumber = letters(a.articleNo()).isEmpty() && letters(b.articleNo()).isEmpty();
        boolean name = letters(a.designation()).equals(letters(b.designation()));
        boolean section = letters(a.section()).equals(letters(b.section()));
        return switch (rule) {
            case SAME_WORDS -> name && (number || noNumber);
            case SAME_NAME -> name;
            case SAME_NUMBER -> number && section;
            case CLOSE_NAME -> section && a.unit() != null && b.unit() != null && figures(a.designation()).equals(figures(b.designation()))
                    && closeness(a.designation(), b.designation()) >= CLOSE;
        };
    }

    /** Letters and digits only: « Pose PEHD DN 110 » and « pose PEHD, DN110 » are the same words. */
    static String letters(String s) {
        return s == null ? "" : plain(s).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /** The numbers of a name: a pipe DN110 is never proposed as close to a pipe DN160. */
    static List<String> figures(String s) {
        return Arrays.stream(plain(Objects.requireNonNullElse(s, "")).split("[^0-9]+")).filter(x -> !x.isEmpty()).sorted().toList();
    }

    /** Part of the words the two names share, 0 to 1. */
    static double closeness(String a, String b) {
        Set<String> x = words(a), y = words(b), both = new HashSet<>(x), all = new HashSet<>(x);
        both.retainAll(y);
        all.addAll(y);
        return all.isEmpty() ? 0 : (double) both.size() / all.size();
    }

    private static Set<String> words(String s) {
        return new HashSet<>(Arrays.stream(plain(Objects.requireNonNullElse(s, "")).split("[^\\p{L}\\p{N}]+")).filter(w -> w.length() > 2).toList());
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
