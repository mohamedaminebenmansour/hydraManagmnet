package tn.hydra.cash.forecast;

import tn.hydra.cash.dashboard.DashboardWords;
import tn.hydra.cash.forecast.ForecastQuery.Line;
import tn.hydra.cash.forecast.ForecastQuery.Low;
import tn.hydra.cash.forecast.ForecastQuery.Plan;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** T31: the words of the forecast, by written rules only (D160): the same figures always give the same words. */
public final class ForecastWords {

    private ForecastWords() {}

    /** PV7 and what is missing for the forecast to be right (PV3, PV4, PV5). */
    static List<String> sentence(Plan p) {
        List<String> words = new ArrayList<>();
        if (p.countFirst()) {
            words.add("Comptez d'abord votre caisse : sans elle, la prévision n'a pas de point de départ.");
        } else if (p.low() != null) {
            words.add(low(p.low()));
        }
        if (p.late() > 0) words.add(many(p.late(), "facture ou paiement en retard, compté", "factures ou paiements en retard, comptés") + " cette semaine.");
        if (p.taxesWithoutAmount() > 0) words.add(many(p.taxesWithoutAmount(), "échéance fiscale sans montant, comptée", "échéances fiscales sans montant, comptées") + " 0 : à saisir.");
        if (p.assumed() > 0) words.add(many(p.assumed(), "montant à payer sans échéance", "montants à payer sans échéance") + " : date supposée à " + ForecastQuery.ASSUMED_DAYS + " jours.");
        List<Line> orders = p.lines().stream().filter(l -> "ORDER".equals(l.source())).toList();
        if (!orders.isEmpty()) {
            words.add(many(orders.size(), "commande signée sans facture, comptée", "commandes signées sans facture, comptées") + " : " + DashboardWords.money(orders.stream().map(Line::out).reduce(BigDecimal.ZERO, BigDecimal::add))
                    + " TND, à la date supposée du paiement.");
        }
        if (p.pastTyped() > 0) words.add(many(p.pastTyped(), "ligne à la main dont la date est passée", "lignes à la main dont la date est passée") + " : à mettre à jour.");
        if (!p.undated().isEmpty()) {
            words.add(many(p.undated().size(), "somme attendue n'a pas de date", "sommes attendues n'ont pas de date") + " : "
                    + DashboardWords.money(ForecastQuery.undatedSum(p)) + " TND, pas " + (p.undated().size() == 1 ? "comptée" : "comptées") + " dans les semaines.");
        }
        if (p.twice() > 0) {
            words.add(many(p.twice(), "entrée prévue à la main est sur un chantier dont les décomptes sont déjà lus", "entrées prévues à la main sont sur un chantier dont les décomptes sont déjà lus")
                    + " : vérifiez que ce n'est pas compté deux fois.");
        }
        if (p.noMarkets()) words.add("Vous ne voyez pas les marchés clients : l'argent attendu des clients manque ici.");
        else if (!p.anyIn() && p.undated().isEmpty()) words.add("Aucune entrée d'argent prévue : ajoutez l'argent attendu des clients.");
        return words;
    }

    /** One sentence for the point bas, also used by the dashboard. */
    public static String low(Low l) {
        String where = switch (l.state()) {
            case "BELOW" -> l.minimum().signum() == 0 ? "sous zéro" : "sous le minimum des comptes (" + DashboardWords.money(l.minimum()) + " TND)";
            case "NEAR" -> l.minimum().signum() == 0 ? "proche de zéro" : "proche du minimum des comptes (" + DashboardWords.money(l.minimum()) + " TND)";
            default -> l.minimum().signum() == 0 ? "aucun minimum n'est fixé sur les comptes" : "au-dessus du minimum des comptes";
        };
        return "Point bas prévu : " + DashboardWords.money(l.amount()) + " TND la semaine du " + DashboardWords.day(l.from()) + ", " + where + ".";
    }

    static String source(String code) {
        return switch (code) {
            case "FACTURE" -> "Facture";
            case "SUBCONTRACT" -> "Travail d'un sous-traitant";
            case "ORDER" -> "Commande sans facture";
            case "CIRCUIT" -> "Paiement en circuit";
            case "DATED" -> "Déjà saisi, daté plus tard";
            case "CLIENT" -> "Décompte client";
            case "GUARANTEE" -> "Retenue ou caution";
            case "TAX" -> "Impôts et CNSS";
            default -> "Prévu à la main";
        };
    }

    static String note(Line l) {
        List<String> n = new ArrayList<>();
        if (l.late()) n.add("TYPED".equals(l.source()) ? "date passée : à mettre à jour" : "CIRCUIT".equals(l.source()) ? "en attente du visa" : "en retard");
        if (l.assumed()) n.add("échéance supposée");
        if (l.noAmount()) n.add("montant à saisir");
        if (l.rule() != null) n.add(l.rule());
        return n.isEmpty() ? null : String.join(", ", n);
    }

    private static String many(int n, String one, String more) {
        return n == 1 ? "1 " + one : n + " " + more;
    }
}
