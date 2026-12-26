package tn.hydra.audit;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** T222: the words of the journal, for Excel and for the search. A copy of audit-words.ts, made by tools/audit/words.py. */
final class JournalWords {

    private static final Map<String, String> ACTIONS = new LinkedHashMap<>(), ENTITIES = new LinkedHashMap<>(), FACTS = new LinkedHashMap<>();
    private static final Set<String> MONEY = Set.of("amount", "claimedAmount", "assessedAmount", "received", "counted", "expected", "gap", "net", "selfPostLimit");
    private static final ObjectMapper JSON = new ObjectMapper();

    static {
        try (var in = JournalWords.class.getResourceAsStream("/audit/words.txt")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                int is = line.indexOf(" = ");
                if (is < 0) continue;
                (switch (line.charAt(0)) { case 'A' -> ACTIONS; case 'E' -> ENTITIES; default -> FACTS; }).put(line.substring(2, is), line.substring(is + 3));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private JournalWords() {}

    static String action(String code) { return ACTIONS.getOrDefault(code, readable(code)); }

    static String entity(String code) { return ENTITIES.getOrDefault(code, readable(code)); }

    /** The codes whose words hold this text: a person searches « virement », not a code. */
    static List<String> actionsSaying(String text) {
        String t = text.trim().toLowerCase(Locale.ROOT);
        return ACTIONS.entrySet().stream().filter(e -> e.getValue().toLowerCase(Locale.ROOT).contains(t)).map(Map.Entry::getKey).toList();
    }

    /** The facts worth reading, never a technical id. Same line as on the screen. */
    static String details(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (!s.startsWith("{") && !s.startsWith("[")) return s;
        JsonNode o;
        try { o = JSON.readTree(s); } catch (RuntimeException e) { return ""; }
        List<String> out = new ArrayList<>();
        FACTS.forEach((key, word) -> {
            JsonNode v = o.get(key);
            if (v == null || !(v.isString() || v.isNumber())) return;
            String text = fact(key, v.asString());
            if (text != null) out.add(word + (word.endsWith("n°") || word.equals("N°") ? " " : " : ") + text);
        });
        return String.join(" · ", out);
    }

    private static String fact(String key, String text) {
        if (text.isEmpty() || text.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-.*")) return null;
        if (MONEY.contains(key) && text.matches("-?\\d+(\\.\\d+)?")) return new DecimalFormat("#,##0.000", DecimalFormatSymbols.getInstance(Locale.FRANCE)).format(new BigDecimal(text)) + " TND";
        if (text.equals("process rejected")) return "refusé dans le circuit";
        return text.matches("\\d{4}-\\d{2}-\\d{2}") ? LocalDate.parse(text).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) : text;
    }

    private static String readable(String code) {
        if (code == null || code.isBlank()) return "—";
        String s = code.replace('_', ' ').toLowerCase(Locale.ROOT).trim();
        return s.isEmpty() ? "—" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
