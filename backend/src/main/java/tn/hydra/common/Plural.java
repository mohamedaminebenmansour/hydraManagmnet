package tn.hydra.common;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** T223: « 1 paiement(s) » is a form, not French. The words after a count follow it: « 1 paiement », « 6 dépenses ». A form without a count stays as written. */
public final class Plural {

    private static final Pattern COUNT = Pattern.compile("(?<![\\d,.\\u00a0\\u202f])(\\d+)( [^\\d(]*\\(s\\)(?:[^\\d(]*\\(s\\))*)");

    private Plural() {}

    public static String say(String text) {
        if (text == null || !text.contains("(s)")) return text;
        Matcher m = COUNT.matcher(text);
        return m.replaceAll(r -> Matcher.quoteReplacement(r.group(1) + r.group(2).replace("(s)", r.group(1).matches("0*[01]") ? "" : "s")));
    }
}
