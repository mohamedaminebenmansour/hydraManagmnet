package tn.hydra.purchase.delivery;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.domain.BonLivraison;
import tn.hydra.purchase.domain.BonLivraisonLine;
import tn.hydra.purchase.repository.BonLivraisonLineRepository;

/**
 * T316 (docs/modules/purchase/livre-en-trop.md, D358): what arrives above the order. A wrong key is still refused; once the person says « c'est bien compté », all of it
 * enters the stock and the part above waits for the buyer ({@link SurplusDecision}).
 */
@Component
public class AboveOrder {

    /** kept: what the buyer already accepted above the order; it no longer is a surplus. */
    private record Ordered(BigDecimal quantity, BigDecimal received, BigDecimal kept) {}

    private final JdbcTemplate jdbc;
    private final BonLivraisonLineRepository lines;

    public AboveOrder(JdbcTemplate jdbc, BonLivraisonLineRepository lines) {
        this.jdbc = jdbc;
        this.lines = lines;
    }

    /** More than the order, all received deliveries together: 409 BL_OVER_RECEIVE, unless this delivery says it was counted. exclude: the line being changed, not counted twice. */
    public void refuse(BonLivraison bl, UUID orderLine, BigDecimal quantity, UUID exclude) {
        Ordered o = ordered(bl.getOrgId(), orderLine);
        if (bl.isAboveOrder()) return;
        // The delivery is a draft: its lines are not in the received sum. The same order line written twice here counts twice.
        BigDecimal here = lines.findByBonLivraisonIdAndOrgIdOrderByCreatedAt(bl.getId(), bl.getOrgId()).stream()
                .filter(l -> orderLine.equals(l.getBcLineId()) && !l.getId().equals(exclude))
                .map(BonLivraisonLine::getQtyReceived).reduce(quantity, BigDecimal::add);
        if (o.received().add(here).compareTo(o.quantity().add(o.kept())) > 0) {
            throw new BusinessRuleException("BL_OVER_RECEIVE", "Quantité reçue supérieure à la quantité commandée. Commandé : " + number(o.quantity()) + ", déjà reçu : " + number(o.received())
                    + ", cette réception : " + number(here) + ", restant possible : " + number(o.quantity().add(o.kept()).subtract(o.received()).max(BigDecimal.ZERO)) + ".");
        }
    }

    /** Before the delivery is received, its order locked: the part of each line that is above the order waits for the buyer. */
    public void write(BonLivraison bl, List<BonLivraisonLine> received) {
        if (!bl.isAboveOrder()) return;
        Map<UUID, BigDecimal> before = new HashMap<>();
        for (BonLivraisonLine l : received) {
            if (l.getBcLineId() == null || l.getQtyReceived().signum() == 0) continue;
            Ordered o = ordered(bl.getOrgId(), l.getBcLineId());
            BigDecimal total = before.getOrDefault(l.getBcLineId(), o.received()).add(l.getQtyReceived());
            before.put(l.getBcLineId(), total);
            // Another surplus of this line may already wait: only what is above it belongs to this delivery.
            BigDecimal above = total.subtract(o.quantity()).subtract(o.kept()).min(l.getQtyReceived());
            if (above.signum() > 0) jdbc.update("insert into delivery_surplus (line_id, org_id, quantity) values (?, ?, ?)", l.getId(), bl.getOrgId(), above);
        }
    }

    private Ordered ordered(UUID org, UUID line) {
        return jdbc.query("select qty_ordered, hydra_line_received(id), hydra_line_surplus(id, 'KEEP') from purchase_order_line where id = ? and org_id = ?",
                (rs, i) -> new Ordered(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3)), line, org).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("BC_LINE_NOT_FOUND", "Ligne de bon de commande introuvable pour la réception"));
    }

    static String number(BigDecimal q) { return q.stripTrailingZeros().toPlainString().replace('.', ','); }
}
