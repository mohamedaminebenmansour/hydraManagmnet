package tn.hydra.purchase.delivery;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.purchase.domain.BonLivraison;
import tn.hydra.purchase.domain.BonLivraisonLine;
import tn.hydra.stock.StockService;

/**
 * What a delivery puts in the stock: one IN per line and per place (T143, MV7). A part that goes straight to a subcontractor enters his place; the rest is at the
 * place of the delivery. Always inside the transaction of the reception: everything enters, or nothing.
 */
@Component
public class DeliveryMoves {

    private final JdbcTemplate jdbc;
    private final StockService stock;

    public DeliveryMoves(JdbcTemplate jdbc, StockService stock) {
        this.jdbc = jdbc;
        this.stock = stock;
    }

    /** The day of the ledger is the day of the delivery, not the day it was typed (MV29). Gives the number of moves. */
    public int enter(Authentication auth, BonLivraison bl, List<BonLivraisonLine> lines) {
        LocalDate day = jdbc.queryForObject("select delivered_on from bon_livraison where id = ?", LocalDate.class, bl.getId());
        Map<UUID, Map<UUID, BigDecimal>> shares = new LinkedHashMap<>();
        jdbc.query("select s.line_id, s.location_id, s.quantity from bon_livraison_share s join bon_livraison_line l on l.id = s.line_id where l.bon_livraison_id = ? order by s.id",
                rs -> { shares.computeIfAbsent(rs.getObject(1, UUID.class), x -> new LinkedHashMap<>()).put(rs.getObject(2, UUID.class), rs.getBigDecimal(3)); }, bl.getId());
        int moves = 0;
        for (BonLivraisonLine line : lines) {
            BigDecimal rest = line.getQtyReceived();
            for (Map.Entry<UUID, BigDecimal> s : shares.getOrDefault(line.getId(), Map.of()).entrySet()) {
                in(auth, bl, line, s.getKey(), s.getValue(), day);
                rest = rest.subtract(s.getValue());
                moves++;
            }
            if (rest.signum() < 0) throw new BusinessRuleException("BL_SHARED_TOO_MUCH", "Une ligne partage plus que ce qui est accepté : corrigez le partage.");
            if (rest.signum() == 0) continue;            // all of it went elsewhere, or nothing was accepted
            in(auth, bl, line, bl.getLocationId(), rest, day);
            moves++;
        }
        return moves;
    }

    /** postMove joins this transaction and checks the place, the right and the document. */
    private void in(Authentication auth, BonLivraison bl, BonLivraisonLine line, UUID place, BigDecimal quantity, LocalDate day) {
        stock.postMove(auth, new StockService.PostMoveRequest("IN", quantity, line.getUom(), day, null, place, line.getItemId(), bl.getDocumentId(), bl.getSupplierPartyId(), null,
                bl.getReference() != null ? "BL " + bl.getReference() : "Livraison sans numéro", line.getBcLineId(), line.getId(), null, null));
    }
}
