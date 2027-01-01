package tn.hydra.draft;

import tn.hydra.common.Weighed;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * T412 (docs/modules/market/egal.md EG1 to EG7): « Égal » or « pas égal ». Pure: the same figures always give the same answer.
 * Two things are weighed, never more: what was accepted beside the papers, and what the papers ask beside the money.
 */
final class Scales {

    /** DIFFERENT: somebody must look. WAITS: normal, and how much. UNKNOWN: HYDRA cannot compare it, it says so. */
    enum State { DIFFERENT, UNKNOWN, WAITS, EQUAL }

    enum Part { WORK, MONEY, RETENTION }

    /** EQUAL: nothing to look at. PARTLY: nothing different, but something could not be compared. NOTHING: no contract to compare. */
    enum Verdict { EQUAL, DIFFERENT, PARTLY, NOTHING }

    /** left beside right, in unit (TND for money). gap: left − right. amount: the gap in dinars, null when it has no price. contract null: no contract at all. */
    record Row(Part part, State state, UUID contract, boolean client, String name, String label, String unit, BigDecimal left, BigDecimal right, BigDecimal gap, BigDecimal amount, String why) {}

    private static final String TND = "TND";

    private Scales() {}

    static Verdict verdict(List<Row> rows, boolean contracts) {
        if (!contracts && rows.isEmpty()) return Verdict.NOTHING;
        if (rows.stream().anyMatch(r -> r.state() == State.DIFFERENT)) return Verdict.DIFFERENT;
        return rows.stream().anyMatch(r -> r.state() == State.UNKNOWN) ? Verdict.PARTLY : Verdict.EQUAL;
    }

    /** What must be looked at first, the largest amount before. */
    static List<Row> sorted(List<Row> rows) {
        return rows.stream().sorted(Comparator.comparing(Row::state).thenComparing(r -> r.amount() == null ? BigDecimal.ZERO : r.amount().abs(), Comparator.reverseOrder())).toList();
    }

    static List<Row> of(Weighed w) {
        List<Row> out = new ArrayList<>();
        for (Weighed.Line l : w.lines()) work(w, l, out);
        for (String o : w.outside()) out.add(new Row(Part.WORK, State.DIFFERENT, w.id(), w.client(), w.name(), o, null, null, null, null, null, "Accepté sur le chantier, dans aucune ligne du marché : personne ne le paiera tant qu'il n'y est pas."));
        money(w, out);
        return out;
    }

    private static void work(Weighed w, Weighed.Line l, List<Row> out) {
        boolean paper = l.papers().signum() != 0;
        if (l.unnamed() != null && l.unnamed().signum() > 0) out.add(row(w, l, State.DIFFERENT, l.unnamed(), BigDecimal.ZERO, "Accepté sans dire qui l'a fait. Dites-le sur la saisie, sinon ce n'est à personne."));
        if (l.site() == null) {
            if (paper) out.add(new Row(Part.WORK, State.UNKNOWN, w.id(), w.client(), w.name(), l.label(), l.unit(), null, l.papers(), null, null, "Le chantier ne dit rien de cette ligne : pas de saisie acceptée avec cet article et cette unité, ou deux lignes du contrat sur le même article."));
            return;
        }
        int more = l.site().compareTo(l.papers());
        if (more == 0) { if (paper) out.add(row(w, l, State.EQUAL, l.site(), l.papers(), "")); return; }
        String gap = say(l.site().subtract(l.papers()).abs()) + " " + l.unit();
        String paperName = w.client() ? "décompte" : "attachement";
        out.add(row(w, l, State.DIFFERENT, l.site(), l.papers(), more > 0
                ? gap + " acceptés ne sont sur aucun " + paperName + " validé" + (w.draft() == null ? "." : " : le brouillon n°" + w.draft() + " attend.")
                : gap + " de plus sur les papiers que sur le chantier : " + (w.client() ? "demandés au client sans travail accepté." : "payés sans travail accepté.")));
    }

    private static Row row(Weighed w, Weighed.Line l, State state, BigDecimal site, BigDecimal papers, String why) {
        BigDecimal gap = site.subtract(papers);
        return new Row(Part.WORK, state, w.id(), w.client(), w.name(), l.label(), l.unit(), site, papers, gap, l.price() == null ? null : gap.multiply(l.price()).setScale(3, RoundingMode.HALF_UP), why);
    }

    private static void money(Weighed w, List<Row> out) {
        Weighed.Money m = w.money();
        String label = w.client() ? "Demandé au client, et reçu" : "À payer, et payé";
        BigDecimal gap = m.due().subtract(m.moved());
        if (m.toDecideCount() > 0) out.add(cash(w, State.DIFFERENT, "Lié à ce contrat, pas décidé", m.toDecide(), BigDecimal.ZERO, m.toDecideCount() + (m.toDecideCount() == 1 ? " ligne attend" : " lignes attendent") + " : à déduire, ou offert ? Ouvrez son compte."));
        if (m.due().signum() != 0 || m.moved().signum() != 0) {
            State s = m.left().signum() < 0 ? State.DIFFERENT : gap.signum() == 0 ? State.EQUAL : State.WAITS;
            out.add(cash(w, s, label, m.due(), m.moved(), s == State.EQUAL ? "" : s == State.DIFFERENT
                    ? money(m.left().negate()) + (w.client() ? " reçus de plus que les papiers ne demandent." : " payés de plus que le travail sur ses papiers.")
                    : w.client() ? money(m.left()) + " restent à recevoir." : waits(m)));
        }
        if (m.retention().signum() > 0) out.add(cash(w, State.WAITS, w.client() ? "Retenue gardée par le client" : "Retenue que vous gardez", m.retention(), BigDecimal.ZERO, money(m.retention()) + " à rendre à la réception. Elle n'est pas dans ce qui reste."));
    }

    private static String waits(Weighed.Money m) {
        List<String> says = new ArrayList<>();
        if (m.left().signum() > 0) says.add(money(m.left()) + " restent à payer");
        if (m.inCircuit().signum() > 0) says.add(money(m.inCircuit()) + " attendent un accord");
        if (m.ahead().signum() > 0) says.add(money(m.ahead()) + " d'avance pas encore reprise");
        return says.isEmpty() ? "" : String.join(", ", says) + ".";
    }

    static Row cash(Weighed w, State state, String label, BigDecimal left, BigDecimal right, String why) {
        BigDecimal gap = left.subtract(right);
        return new Row(label.startsWith("Retenue") ? Part.RETENTION : Part.MONEY, state, w == null ? null : w.id(), w != null && w.client(), w == null ? "" : w.name(), label, TND, left, right, gap, gap, why);
    }

    static String say(BigDecimal q) { return q.stripTrailingZeros().toPlainString().replace('.', ','); }

    static String money(BigDecimal v) { return new DecimalFormat("#,##0.000", DecimalFormatSymbols.getInstance(Locale.FRANCE)).format(v).replace('\u202f', ' ').replace('\u00a0', ' ') + " " + TND; }
}
