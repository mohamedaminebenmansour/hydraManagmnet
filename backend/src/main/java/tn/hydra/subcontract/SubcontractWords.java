package tn.hydra.subcontract;

/** T24: the French words of the states and decisions, the same as the screens (`subcontract-words.ts`). */
final class SubcontractWords {

    private SubcontractWords() {}

    static String state(String code) {
        return switch (code) {
            case "TOO_MUCH_CAP" -> "Trop payé";
            case "ADVANCE" -> "Avance en cours";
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

    static String tnd(java.math.BigDecimal v) {
        var f = new java.text.DecimalFormat("#,##0.000", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.FRANCE));
        return f.format(v).replace('\u202f', ' ').replace('\u00a0', ' ') + " TND";
    }

    static String day(java.time.LocalDate d) {
        return d == null ? "" : d.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    /** ST17: « libérée le 21/12/2026 (réception définitive, PV n° 12) ». */
    static String released(java.time.LocalDate on, String basis, String ref) {
        return "libérée le " + day(on) + " (" + ("CAUTION".equals(basis) ? "caution bancaire" : "réception définitive")
                + (ref == null ? "" : ("CAUTION".equals(basis) ? " n° " : ", PV ") + ref) + ")";
    }

    /** « 12,500 ». */
    static String amount(java.math.BigDecimal v) {
        return v.setScale(3, java.math.RoundingMode.HALF_UP).toPlainString().replace('.', ',');
    }

    /** FF3: what a payment made for him was for, as he may read it. Null when nobody said it. The same words as the form of a payment (MovementNature). */
    static String nature(String code) {
        return code == null ? null : switch (code) {
            case "SOUS_TRAITANCE" -> "Sous-traitance";
            case "MATERIEL" -> "Matériel";
            case "TRANSPORT" -> "Transport";
            case "MAIN_OEUVRE" -> "Main d'œuvre";
            case "LOCATION" -> "Location";
            case "LABO" -> "Laboratoire";
            case "CARBURANT" -> "Carburant";
            case "DIVERS" -> "Divers";
            default -> null;
        };
    }

    static String source(String code) {
        return switch (code) {
            case "STOCK" -> "Fourni par nous";
            case "LENT" -> "Prêté par nous";
            case "LATE" -> "Retard";
            default -> "Payé à sa place";
        };
    }

    /** AS5, as the account and the statement say it: « reprise 10 % de chaque situation ». */
    static String way(String way, java.math.BigDecimal share, java.math.BigDecimal fixed) {
        return switch (way) {
            case "SHARE" -> "reprise " + share.stripTrailingZeros().toPlainString().replace('.', ',') + " % de chaque situation";
            case "FIXED" -> "reprise " + ContractDetail.Money.text(fixed) + " par situation";
            default -> "reprise en une fois";
        };
    }
}
