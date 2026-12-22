package tn.hydra.audit;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Every code written in {@code event_log} has French words in the journal screen (audit-words.ts): a new one without words fails here. */
class AuditWordsTest {

    private static final Path SOURCES = Path.of("src/main/java");
    private static final Path WORDS = Path.of("../frontend/src/app/features/audit/audit-words.ts");
    /** One call up to its details (JSON) or its end. */
    private static final Pattern CALL = Pattern.compile("\\b\\w*(?:audit|event|log)\\w*\\.log(?:As)?\\(([^;{]*)", Pattern.CASE_INSENSITIVE);
    private static final Pattern CODE = Pattern.compile("\"([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+|LOGOUT)\"");
    private static final Pattern ENTITY = Pattern.compile("\"([a-z]+(?:_[a-z]+)*)\"\\s*,");

    @Test
    void everyActionAndEntityOfTheBackendHasWords() throws IOException {
        Set<String> actions = new TreeSet<>(), entities = new TreeSet<>();
        for (String source : sources()) {
            for (Matcher call = CALL.matcher(source); call.find(); ) {
                for (Matcher m = CODE.matcher(call.group(1)); m.find(); ) actions.add(m.group(1));
                for (Matcher m = ENTITY.matcher(call.group(1)); m.find(); ) entities.add(m.group(1));
            }
        }
        assertThat(actions).as("the pattern still finds the calls").hasSizeGreaterThan(180).contains("CASH_MOVEMENT_POSTED", "FOLDER_ACCESS_SEEDED");
        assertThat(entities).contains("cash_movement", "purchase_order");

        String words = Files.readString(WORDS);
        assertThat(actions).as("codes without words in audit-words.ts").allMatch(a -> words.matches("(?s).*\\b" + a + ": .*"));
        assertThat(entities).as("entities without words in audit-words.ts").allMatch(e -> words.matches("(?s).*\\b" + e + ": \\{.*"));
    }

    private static List<String> sources() throws IOException {
        try (Stream<Path> files = Files.walk(SOURCES)) {
            return files.filter(f -> f.toString().endsWith(".java")).map(AuditWordsTest::read)
                    .filter(s -> s.contains("EventLogService")).toList();
        }
    }

    private static String read(Path f) {
        try {
            return Files.readString(f);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
