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

    static Line line(BigDecimal left, BigDecimal amount) {
        if (left.signum() <= 0) return new Line("INFO", "money", "Aucun décompte n'attend d'argent de ce client sur ce chantier aujourd'hui. Vérifiez le chantier.");
        BigDecimal more = amount.subtract(left);
        if (more.signum() > 0) return new Line("WARN", "money", "Ce client doit " + tnd(left) + " TND sur ce chantier : vous écrivez " + tnd(more) + " TND de plus. Relisez le montant de la banque.");
        return new Line("INFO", "money", more.signum() == 0 ? "C'est tout ce que ce client doit sur ce chantier : " + tnd(left) + " TND."
                : "Ce client doit " + tnd(left) + " TND sur ce chantier, puis " + tnd(more.negate()) + " TND.");
    }

    private static String tnd(BigDecimal amount) { return OperationPreview.tnd(amount); }
}
