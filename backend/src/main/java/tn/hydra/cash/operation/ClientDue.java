package tn.hydra.cash.operation;

import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tn.hydra.cash.operation.OperationPreview.Ask;
import tn.hydra.cash.operation.OperationPreview.Line;
import tn.hydra.market.MarketQuery;
import tn.hydra.user.AppUser;

/**
 * T200 (INVENTED-MONTH.md F3): what the client still owes on this chantier, said before his money is written. 11 331,562 was typed for 11 313,562 and nobody was told.
 * The figure is the one of his market (MK3), never calculated here. It never stops the money: the bank is right, not HYDRA.
 */
@Component
class ClientDue {

    private final MarketQuery markets;

    ClientDue(MarketQuery markets) {
        this.markets = markets;
    }

    Optional<Line> before(AppUser me, Ask a) {
        return a.partyId() == null || a.projectId() == null ? Optional.empty() : markets.left(me, a.projectId(), a.partyId()).map(left -> line(left, a.amount()));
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
