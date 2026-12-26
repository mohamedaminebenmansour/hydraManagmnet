package tn.hydra.common;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** T95 (LR6, LR7), T179 (CM3, CM4): a model text and what HYDRA knows give the text of a letter or of a contract. What it does not know stays visible. Pure. */
public final class TextFill {

    private static final Pattern WORD = Pattern.compile("\\{([^{}\\n]{1,40})\\}");
    private static final Pattern HOLE = Pattern.compile("\\[à compléter : [^\\]]*\\]");

    private TextFill() {}

    /** {chantier} → its value; one that is not known → [à compléter : chantier]; an empty text leaves nothing. */
    public static String fill(String text, Map<String, String> values) {
        Matcher m = WORD.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String v = values.get(name(m));
            m.appendReplacement(out, Matcher.quoteReplacement(v == null ? "[à compléter : " + name(m) + "]" : v));
        }
        return m.appendTail(out).toString();
    }

    /** The first hole left in the text, or null. */
    public static String hole(String text) {
        Matcher m = HOLE.matcher(text == null ? "" : text);
        return m.find() ? m.group() : null;
    }

    /** The places of the text that have no value, once each, in the order of the text. */
    public static List<String> missing(String text, Map<String, String> values) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        Matcher m = WORD.matcher(text);
        while (m.find()) if (values.get(name(m)) == null) out.add(name(m));
        return List.copyOf(out);
    }

    private static String name(Matcher m) { return m.group(1).trim().toLowerCase(java.util.Locale.ROOT); }
}
