package tn.hydra.cash.operation;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tn.hydra.cash.operation.OperationPreview.Ask;
import tn.hydra.cash.operation.OperationPreview.Line;
import tn.hydra.market.MarketBills;
import tn.hydra.market.MarketQuery;
import tn.hydra.user.AppUser;

/**
 * T200 (INVENTED-MONTH.md F3): what the client still owes on this chantier, said before his money is written. 11 331,562 was typed for 11 313,562 and nobody was told.
 * The figure is the one of his market (MK3), never calculated here. It never stops the money: the bank is right, not HYDRA.
 */
@Component
class ClientDue {

    /** A difference under one dinar is a rounding of the bank. */
    private static final BigDecimal ROUNDING = BigDecimal.ONE;

    private final MarketQuery markets;
    private final MarketBills bills;

    ClientDue(MarketQuery markets, MarketBills bills) {
        this.bills = bills;
        this.markets = markets;
    }

    List<Line> before(AppUser me, Ask a) {
        if (a.partyId() == null || a.projectId() == null) return List.of();
        List<MarketBills.Waiting> all = bills.waiting(me, a.partyId());
        Optional<BigDecimal> left = markets.left(me, a.projectId(), a.partyId());
        // CF8: the right client on the wrong chantier.
        List<String> elsewhere = all.stream().filter(w -> !w.projectId().equals(a.projectId())).collect(java.util.stream.Collectors.groupingBy(MarketBills.Waiting::projectName, java.util.TreeMap::new,
                java.util.stream.Collectors.reducing(BigDecimal.ZERO, MarketBills.Waiting::left, BigDecimal::add))).entrySet().stream().map(e -> tnd(e.getValue()) + " TND sur " + e.getKey()).toList();
        if ((left.isEmpty() || left.get().signum() <= 0) && !elsewhere.isEmpty()) {
            return List.of(new Line("WARN", "money", "Ce client ne doit rien sur ce chantier. Il doit " + String.join(", ", elsewhere) + ". Vérifiez le chantier."));
        }
        if (left.isEmpty()) return List.of();
        List<Line> out = new ArrayList<>(List.of(line(left.get(), a.amount())));
        if (left.get().signum() > 0 && a.amount().compareTo(left.get()) < 0) out.addAll(paid(all.stream().filter(w -> w.projectId().equals(a.projectId())).toList(), a.amount()));
        return out;
    }

    /** CF6, CF7: the papers this money pays, the oldest first as the page of the market does (CB4), and the one it does not finish. A client often pays in parts: said, never a warning (F3 of the month). */
    static List<Line> paid(List<MarketBills.Waiting> bills, BigDecimal amount) {
        List<Line> out = new ArrayList<>();
        List<String> words = new ArrayList<>();
        BigDecimal rest = amount;
        for (MarketBills.Waiting w : bills) {
            if (rest.signum() <= 0) break;
            BigDecimal part = rest.min(w.left()), missing = w.left().subtract(part);
            rest = rest.subtract(part);
            words.add(w.name() + " : " + tnd(part));
            if (missing.compareTo(ROUNDING) > 0) out.add(new Line("INFO", "money", "Il manque " + tnd(missing) + " TND sur le " + w.name()
                    + ". Écrivez pourquoi sur ce décompte : pénalité, retenue ou erreur du client."));
        }
        // One paper needs no answer. Several: only the client knows how he shared it, so it is asked (CB5).
        if (words.size() == 1) out.add(0, new Line("INFO", "money", "Cet argent paie : " + words.get(0) + " TND."));
        if (words.size() > 1) out.add(0, new Line("WARN", "money", "Cet argent paie : " + String.join(" ; ", words) + " TND. Le client a dit autre chose ? Changez-le après dans « Encaissements » du marché."));
        return out;
    }

    /** T295 (AR5): money that leaves to a client is money given back, unless a nature, an invoice or an order says what it paid. Said before it leaves. */
    Optional<Line> givingBack(AppUser me, Ask a) {
        if (a.partyId() == null || a.projectId() == null || a.factureId() != null || a.order() || a.forPartyId() != null || a.nature() != null && !a.nature().isBlank()) return Optional.empty();
        return markets.left(me, a.projectId(), a.partyId()).map(left -> back(left, a.amount()));
    }

    static Line back(BigDecimal left, BigDecimal amount) {
        String what = " Ce n'est pas un coût du chantier. Si vous payez un frais ou un achat, choisissez sa nature.";
        BigDecimal after = left.add(amount);
        return after.signum() > 0
                ? new Line("WARN", "money", "Argent rendu à ce client : après, il vous devra " + tnd(after) + " TND sur ce chantier." + what)
                : new Line("INFO", "money", "Argent rendu à ce client, qui a versé " + tnd(left.negate()) + " TND de trop." + what);
    }

    static Line line(BigDecimal left, BigDecimal amount) {
        if (left.signum() <= 0) return new Line("INFO", "money", "Aucun décompte n'attend d'argent de ce client sur ce chantier aujourd'hui. Vérifiez le chantier.");
        BigDecimal more = amount.subtract(left);
        if (more.signum() > 0) return new Line("WARN", "money", "Ce client doit " + tnd(left) + " TND sur ce chantier : vous écrivez " + tnd(more) + " TND de plus. Relisez le montant de la banque.");
        return new Line("INFO", "money", more.signum() == 0 ? "C'est tout ce que ce client doit sur ce chantier : " + tnd(left) + " TND."
                : "Ce client doit " + tnd(left) + " TND sur ce chantier, puis " + tnd(more.negate()) + " TND.");
    }

    private static String tnd(BigDecimal amount) { return OperationPreview.tnd(amount); }
}
