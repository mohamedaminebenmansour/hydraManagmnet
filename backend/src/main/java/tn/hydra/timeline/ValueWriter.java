package tn.hydra.timeline;

import tn.hydra.common.RibKey;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;

/** T83: one stored value, written as a person reads it: « 1 250,000 TND », « 05/01/2027 », « Oui », the name of a supplier. */
final class ValueWriter {

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final BiFunction<String, String, String> names;
    private final RecordReader reader;

    /** names: (table, id) → the name of that record. */
    ValueWriter(BiFunction<String, String, String> names, RecordReader reader) {
        this.names = names;
        this.reader = reader;
    }

    /** Null and the empty text are the same thing for a person: nothing. */
    String write(HistoryWords.Word word, String raw) {
        if (raw == null || raw.isBlank()) return null;
        return switch (word.kind()) {
            case "money" -> number(raw, "#,##0.000") + " TND";
            case "number" -> number(raw, "#,##0.######");
            case "percent" -> number(raw, "#,##0.######") + " %";
            case "date" -> LocalDate.parse(raw).format(DAY);
            case "time" -> OffsetDateTime.parse(raw).atZoneSameInstant(TUNIS).format(TIME);
            case "clock" -> raw.length() > 5 ? raw.substring(0, 5) : raw;
            case "bool" -> "true".equals(raw) ? "Oui" : "Non";
            case "list" -> list(raw);
            case "file" -> "Joint";
            case "changed" -> "enregistré, non affiché";
            case "rib" -> seesWhole(word.detail()) ? raw : RibKey.masked(raw);
            case "ref" -> names.apply(word.detail(), raw);
            case "code" -> word.codes().get(raw);
            default -> raw;
        };
    }

    private boolean seesWhole(String rights) {
        return rights != null && Arrays.stream(rights.split("\\+")).anyMatch(reader::has);
    }

    private static String list(String raw) {
        List<?> values = JSON.readValue(raw, List.class);
        return values.isEmpty() ? null : String.join(", ", values.stream().map(String::valueOf).toList());
    }

    private static String number(String raw, String pattern) {
        return new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(Locale.FRANCE)).format(new BigDecimal(raw));
    }
}
