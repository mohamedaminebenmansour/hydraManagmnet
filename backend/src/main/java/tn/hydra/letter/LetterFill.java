package tn.hydra.letter;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** T95 (LR6, LR7): a model text and what HYDRA knows give the text of a letter. What it does not know stays visible, and a letter with such a hole takes no number. Pure. */
public final class LetterFill {

    private static final Pattern WORD = Pattern.compile("\\{([^{}\\n]{1,40})\\}");
    private static final Pattern HOLE = Pattern.compile("\\[à compléter : [^\\]]*\\]");

    private LetterFill() {}

    /** {chantier} → its value; one that is not known → [à compléter : chantier]; an empty text leaves nothing. */
    public static String fill(String text, Map<String, String> values) {
        Matcher m = WORD.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String name = m.group(1).trim().toLowerCase(java.util.Locale.ROOT), v = values.get(name);
            m.appendReplacement(out, Matcher.quoteReplacement(v == null ? "[à compléter : " + name + "]" : v));
        }
        return m.appendTail(out).toString();
    }

    /** The first hole left in the text, or null. */
    public static String hole(String text) {
        Matcher m = HOLE.matcher(text == null ? "" : text);
        return m.find() ? m.group() : null;
    }
}
