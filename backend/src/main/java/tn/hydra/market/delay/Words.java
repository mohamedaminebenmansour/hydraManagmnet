package tn.hydra.market.delay;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** T94: small words shared by this package, the same as `delay-words.ts`. */
final class Words {

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private Words() {}

    static String day(LocalDate d) {
        return d == null ? "" : d.format(DAY);
    }

    static LocalDate today() {
        return LocalDate.now(TUNIS);
    }

    static String stop(StopRules.State s) {
        return switch (s) {
            case TO_REQUEST -> "À demander au client";
            case WAITING -> "Sans réponse du client";
            case ACCEPTED -> "Accepté";
            case REFUSED -> "Refusé par le client";
            case OURS -> "À notre charge";
        };
    }
}
