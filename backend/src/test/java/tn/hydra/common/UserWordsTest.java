package tn.hydra.common;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T321: what a person reads is French, writes an amount « 1 500,000 TND », and never names a document of the makers of HYDRA. */
class UserWordsTest {

    @Test
    void noAmountAsTheMachineWritesIt() throws IOException {
        assertThat(found("src/main/java", ".java", "toPlainString\\(\\) \\+ \"[ \\u00a0]TND")).isEmpty();
    }

    @Test
    void noEnglishInARefusal() throws IOException {
        assertThat(found("src/main/java", ".java", "Exception\\(\"[A-Z_]+\",\\s*\"[^\"]*\\b(the|not|must|cannot|already|required|missing|found)\\b[^\"]*\"")).isEmpty();
        assertThat(found("src/main/java/tn/hydra/cash/movement", ".java", "process rejected")).isEmpty();
    }

    @Test
    void noNumberOfOurOwnDocumentsOnAScreen() throws IOException {
        assertThat(found("../frontend/src/app/features", ".ts", "liste 52")).isEmpty();
        assertThat(found("../frontend/src/app/features", ".html", "liste 52")).isEmpty();
    }

    private static List<String> found(String folder, String ending, String words) throws IOException {
        Pattern p = Pattern.compile(words, Pattern.UNICODE_CHARACTER_CLASS);
        List<String> out = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of(folder))) {
            for (Path f : files.filter(x -> x.toString().endsWith(ending)).toList()) {
                Matcher m = p.matcher(Files.readString(f));
                while (m.find()) out.add(f.getFileName() + ": " + m.group());
            }
        }
        return out;
    }
}
