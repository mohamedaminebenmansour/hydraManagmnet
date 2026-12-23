package tn.hydra.market;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * T40 (spec MK8, MK9): the client's cumul against the market (W-05) and against the quantities accepted on site (W-04).
 * Pure calculation: written rules only, nothing is blocked, every message names its two figures.
 */
public final class MarketChecks {

    /** TODO: someone must act. URGENT: act before going on. INFO: nothing can be compared, said so that it is not read as « all right ». */
    public enum Level { URGENT, TODO, INFO }

    /** code: MARKET_ARTICLE, MARKET_TOTAL, SITE, SITE_NONE, ARTICLE_GONE, PRICE_CHANGED, PRICE_PROVISIONAL. key: the article, null when the check is about several. */
    public record Check(String code, Level level, String key, String text) {}

    /** One article: its market quantity and the client's cumul. */
    record Cumul(String key, String designation, String unit, BigDecimal market, BigDecimal client) {}

    /** W-05: above this part of the market quantity the overrun is urgent. */
    static final BigDecimal URGENT = new BigDecimal("1.10");
    /** W-04: a measurement on site and one for the client are never equal; 5 % until the owner answers J-05 (`52`). */
    static final BigDecimal SITE_TOLERANCE = new BigDecimal("1.05");

    private MarketChecks() {}

    /** site: accepted quantities by article key; empty when this chantier enters no work, and then nothing is compared with it. */
    static List<Check> of(List<Cumul> lines, Map<String, BigDecimal> site, BigDecimal marketHt, BigDecimal worksHt) {
        List<Check> urgent = new ArrayList<>(), todo = new ArrayList<>();
        List<String> unseen = new ArrayList<>();
        if (worksHt.compareTo(marketHt) > 0) {
            todo.add(new Check("MARKET_TOTAL", Level.TODO, null, "Le total des travaux dépasse le marché de "
                    + MarketWords.money(worksHt.subtract(marketHt)) + " TND HT : avenant à demander au client."));
        }
        for (Cumul l : lines) {
            if (l.client().signum() <= 0) continue;
            if (l.client().compareTo(l.market()) > 0) {
                boolean far = l.client().compareTo(l.market().multiply(URGENT)) > 0;
                (far ? urgent : todo).add(new Check("MARKET_ARTICLE", far ? Level.URGENT : Level.TODO, l.key(), "« " + l.designation()
                        + " » dépasse le marché de " + MarketWords.qty(l.client().subtract(l.market())) + " " + l.unit() + " ("
                        + MarketWords.qty(l.client()) + " sur " + MarketWords.qty(l.market()) + ") : "
                        + (far ? "plus de 10 %, avenant à signer avant de continuer." : "avenant à prévoir.")));
            }
            if (site.isEmpty()) continue;
            BigDecimal laid = site.get(l.key());
            if (laid == null) unseen.add(l.designation());
            else if (l.client().compareTo(laid.multiply(SITE_TOLERANCE)) > 0) {
                todo.add(new Check("SITE", Level.TODO, l.key(), "« " + l.designation() + " » : " + MarketWords.qty(l.client()) + " " + l.unit()
                        + " décomptés au client, " + MarketWords.qty(laid) + " acceptés sur le chantier. Vérifiez l'attachement ou les saisies de chantier."));
            }
        }
        if (!unseen.isEmpty()) {
            todo.add(new Check("SITE_NONE", Level.INFO, null, (unseen.size() == 1 ? "1 article décompté n'a" : unseen.size() + " articles décomptés n'ont")
                    + " aucune saisie de chantier, donc pas de comparaison : " + String.join(", ", unseen.subList(0, Math.min(3, unseen.size())))
                    + (unseen.size() > 3 ? "…" : ".")));
        }
        urgent.addAll(todo);
        return urgent;
    }

    /** T86 (MK11): what a new version of the bordereau changed for work already billed. The amounts are right; the change is never silent. */
    static List<Check> versions(List<MarketQuery.Line> lines) {
        List<Check> out = new ArrayList<>();
        for (MarketQuery.Line l : lines) {
            if (l.gone()) {
                if (l.done().signum() != 0) {
                    out.add(new Check("ARTICLE_GONE", Level.TODO, l.key(), "« " + l.designation() + " » n'est plus dans le bordereau : " + MarketWords.qty(l.done())
                            + " " + l.unit() + " déjà décomptés restent comptés. S'il a seulement changé de nom, reliez-le : Chantier, onglet Bordereau, « Articles à confirmer »."));
                } else {
                    out.add(new Check("ARTICLE_GONE", Level.TODO, l.key(), "« " + l.designation() + " » n'est plus dans le bordereau, mais le brouillon le compte : "
                            + MarketWords.qty(l.draft()) + " " + l.unit() + ". Effacez cette quantité, ou saisissez-la sur le nouvel article."));
                }
                continue;
            }
            if (l.provisional()) {
                boolean billed = l.done().signum() != 0 || l.draft().signum() != 0;
                out.add(new Check("PRICE_PROVISIONAL", billed ? Level.TODO : Level.INFO, l.key(), "« " + l.designation() + " » : prix provisoire, pas signé par le client. "
                        + MarketWords.money(Decompte.money(l.quantity().multiply(l.unitPrice()))) + " TND HT restent hors du marché."
                        + (billed ? " Il est déjà dans un décompte : faites signer le prix." : "")));
            }
            List<WorkDone.Part> old = l.parts().stream().filter(p -> p.price().compareTo(l.unitPrice()) != 0).toList();
            if (!old.isEmpty()) {
                out.add(new Check("PRICE_CHANGED", Level.INFO, l.key(), "« " + l.designation() + " » : le prix est maintenant " + MarketWords.money(l.unitPrice()) + ". Déjà décompté, au prix d'avant : "
                        + String.join(", ", old.stream().map(p -> MarketWords.qty(p.quantity()) + " " + l.unit() + " à " + MarketWords.money(p.price())).toList())
                        + ". Vérifiez dans l'avenant que le nouveau prix ne vaut que pour la suite."));
            }
        }
        return out;
    }

    /** Both lists, the most urgent first. */
    static List<Check> with(List<Check> a, List<Check> b) {
        List<Check> out = new ArrayList<>(a);
        out.addAll(b);
        out.sort(Comparator.comparing(Check::level));
        return out;
    }

    /** What someone must act on; INFO only says what could not be compared. */
    static int toDo(List<Check> checks) {
        return (int) checks.stream().filter(c -> c.level() != Level.INFO).count();
    }
}
