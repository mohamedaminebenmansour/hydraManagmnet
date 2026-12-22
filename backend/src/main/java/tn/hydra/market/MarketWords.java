package tn.hydra.market;

/** T27: the words of the market states, the same as the screens (`market-words.ts`) so the Excel says what the page says. */
final class MarketWords {

    private MarketWords() {}

    static String state(String code) {
        return switch (code == null ? "" : code) {
            case "TO_COLLECT" -> "À encaisser";
            case "RECEIVED_MORE" -> "Reçu en plus";
            case "UP_TO_DATE" -> "À jour";
            default -> "";
        };
    }
}
