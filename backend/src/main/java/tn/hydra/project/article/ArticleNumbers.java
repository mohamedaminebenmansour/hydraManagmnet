package tn.hydra.project.article;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** T91 (docs/modules/project/articles-a-la-main.md AM2): the number proposed for the next article of a series. Pure calculation; the person can write another one. */
final class ArticleNumbers {

    private static final Pattern FIGURES_AT_END = Pattern.compile("^(.*?)(\\d{1,9})$");
    private static final Pattern LETTER_AT_END = Pattern.compile("^(.*\\d)([a-yA-Y])$");

    private ArticleNumbers() {}

    /** « 2.14 » after « 2.13 », « 101b » after « 101a », « Prix N°8 » after « Prix N°7 »; null when the last number has no clear next. numbers: in the order of the series. */
    static String next(List<String> numbers) {
        List<String> given = numbers.stream().filter(n -> n != null && !n.isBlank()).map(String::trim).toList();
        if (given.isEmpty()) return null;
        Set<String> taken = new HashSet<>(given.stream().map(n -> n.toLowerCase(Locale.ROOT)).toList());
        String next = after(given.getLast());
        while (next != null && taken.contains(next.toLowerCase(Locale.ROOT))) next = after(next);
        return next;
    }

    private static String after(String no) {
        Matcher figures = FIGURES_AT_END.matcher(no);
        if (figures.matches()) {
            String was = figures.group(2), now = String.valueOf(Long.parseLong(was) + 1);
            return figures.group(1) + "0".repeat(Math.max(0, was.length() - now.length())) + now;
        }
        Matcher letter = LETTER_AT_END.matcher(no);
        return letter.matches() ? letter.group(1) + (char) (letter.group(2).charAt(0) + 1) : null;
    }
}
