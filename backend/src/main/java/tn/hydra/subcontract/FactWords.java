package tn.hydra.subcontract;

import tn.hydra.subcontract.ContractFacts.Fact;
import tn.hydra.subcontract.ContractFacts.Kind;

import java.math.BigDecimal;

/** T177: the facts of a contract in French, the same words on the tab, in the avenants and in the messages. */
final class FactWords {

    private FactWords() {}

    static String label(Kind k) {
        return switch (k) {
            case PRICE -> "Prix";
            case START -> "Début des travaux";
            case DAYS -> "Délai";
            case DAYS_OFF -> "Jours qui ne comptent pas";
            case LATE -> "S'il est en retard";
            case LATE_CAP -> "Plafond du retard";
            case NOTICE -> "Préavis pour demander le matériel";
            case OUR_LATE -> "Si nous sommes en retard";
            case PAY -> "Quand il est payé";
            case ACCEPTS -> "Qui accepte l'attachement";
            case PAPERS -> "Papiers à donner avec chaque paiement";
            case LOSSES -> "Pertes de matériel acceptées";
            case MEASURES -> "Qui mesure le travail";
        };
    }

    static String said(Fact f) {
        if (f.nothing()) return "Rien n'est écrit";
        return switch (f.kind()) {
            case START -> "DAY".equals(f.choice()) ? "Le " + SubcontractWords.day(f.day()) : "À l'ordre de commencer";
            case DAYS -> days(f.days());
            case NOTICE -> days(f.days()) + " avant";
            case LATE -> switch (f.choice()) {
                case "DAY_AMOUNT" -> SubcontractWords.tnd(f.number()) + " par jour";
                case "DAY_RATE" -> ContractProofs.rate(f.number()) + " ‰ du contrat par jour";
                default -> f.levels() + " de la garantie";
            };
            case LATE_CAP -> ContractProofs.rate(f.number()) + " % du contrat au plus";
            case LOSSES -> ContractProofs.rate(f.number()) + " %";
            case PAY -> pay(f);
            default -> capital(f.kind().said(f.choice()));
        };
    }

    private static String pay(Fact f) {
        String when = f.days() == 0 ? "Tout de suite" : days(f.days());
        if (!f.chose("CLIENT")) return when + " après l'attachement";
        if (f.share() == null || f.share().compareTo(new BigDecimal("100")) == 0) return when + " après le paiement du client";
        return ContractProofs.rate(f.share()) + " % : " + when.toLowerCase(java.util.Locale.FRANCE) + " après le paiement du client. Le reste : " + when.toLowerCase(java.util.Locale.FRANCE) + " après l'attachement";
    }

    static String days(long n) { return n + (n == 1 ? " jour" : " jours"); }

    static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
