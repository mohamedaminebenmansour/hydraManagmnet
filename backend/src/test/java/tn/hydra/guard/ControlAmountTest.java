package tn.hydra.guard;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** T346: « À partir de (TND) » is offered for a control that finds an amount, and only for it. Read in the code of the modules. */
class ControlAmountTest {

    private static final Pattern FOUND = Pattern.compile("new Found\\(Control\\.([A-Z_]+),\\s*(null)?");

    @Test
    void theSettings_offerAnAmount_onlyWhereItDoesSomething() throws IOException {
        Set<Control> with = EnumSet.noneOf(Control.class), without = EnumSet.noneOf(Control.class);
        try (var files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                Matcher m = FOUND.matcher(Files.readString(p));
                while (m.find()) (m.group(2) == null ? with : without).add(Control.valueOf(m.group(1)));
            }
        }
        // MonthChecks counts papers, whatever the control.
        without.addAll(List.of(Control.MONTH_DELIVERY, Control.MONTH_ATTACHMENT, Control.MONTH_MESSAGE));
        without.removeAll(with);
        assertThat(Control.WITHOUT_AMOUNT).containsExactlyInAnyOrderElementsOf(without);
        assertThat(with).hasSizeGreaterThan(20).doesNotContainAnyElementsOf(Control.WITHOUT_AMOUNT);
    }
}
