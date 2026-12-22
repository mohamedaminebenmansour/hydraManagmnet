package tn.hydra.market;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * T40 (spec MK8, MK9): the client's cumul against the market (W-05) and against the quantities accepted on site (W-04).
 * Pure calculation: written rules only, nothing is blocked, every message names its two figures.
 */
public final class MarketChecks {

    /** TODO: someone must act. URGENT: act before going on. INFO: nothing can be compared, said so that it is not read as « all right ». */
    public enum Level { URGENT, TODO, INFO }

    /** code: MARKET_ARTICLE, MARKET_TOTAL, SITE, SITE_NONE. key: the article, null when the check is about several. */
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

    /** What someone must act on; INFO only says what could not be compared. */
    static int toDo(List<Check> checks) {
        return (int) checks.stream().filter(c -> c.level() != Level.INFO).count();
    }
}
