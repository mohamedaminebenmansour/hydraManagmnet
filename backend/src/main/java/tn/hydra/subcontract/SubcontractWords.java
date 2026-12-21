package tn.hydra.subcontract;

/** T24: the French words of the states and decisions, the same as the screens (`subcontract-words.ts`). */
final class SubcontractWords {

    private SubcontractWords() {}

    static String state(String code) {
        return switch (code) {
            case "TOO_MUCH_CAP" -> "Trop payé, avance haute";
            case "TOO_MUCH" -> "Trop payé";
            case "TO_DECIDE" -> "À décider";
            case "TO_PAY" -> "À payer";
            default -> "À jour";
        };
    }

    static String decision(String code) {
        return switch (code) {
            case "DEDUCT" -> "Déduit";
            case "OFFERED" -> "Offert";
            default -> "À décider";
        };
    }

    static String source(String code) {
        return "STOCK".equals(code) ? "Fourni par nous" : "Payé à sa place";
    }
}
