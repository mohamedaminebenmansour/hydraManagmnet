package tn.hydra.letter;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** T95: the French words of the register, the same in the screens (letter-words.ts) and in Excel. */
final class LetterWords {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private LetterWords() {}

    static String day(LocalDate d) {
        return d == null ? "" : d.format(DAY);
    }

    static LocalDate today() {
        return LocalDate.now(TUNIS);
    }

    static String state(LetterRules.State s) {
        return switch (s) {
            case DRAFT -> "Brouillon";
            case TO_SEND -> "À envoyer";
            case TO_PROVE -> "À faire tamponner";
            case WAITING -> "Réponse attendue";
            case TO_ANSWER -> "À répondre";
            case DONE -> "Terminé";
        };
    }

    static String channel(String c) {
        return switch (c) {
            case "POST" -> "Poste, avec accusé";
            case "EMAIL" -> "E-mail";
            case "WHATSAPP" -> "WhatsApp";
            case "TUNEPS" -> "TUNEPS";
            default -> "Remis en main propre";
        };
    }
}
