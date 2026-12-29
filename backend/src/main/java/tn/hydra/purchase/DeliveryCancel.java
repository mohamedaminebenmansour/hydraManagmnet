package tn.hydra.purchase;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.stock.StockService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;
import java.util.UUID;

/**
 * D248 (docs/modules/purchase/annuler-reception.md): a delivery typed wrong is cancelled whole, then typed again. A draft just stops. A received one gives its articles
 * back from the stock with the opposite moves, and the order waits for them again: nothing is erased.
 */
@Service
public class DeliveryCancel {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final StockService stock;
    private final ControlGate gate;
    private final EventLogService audit;

    @PersistenceContext
    private EntityManager em;

    public DeliveryCancel(JdbcTemplate jdbc, AppUserRepository users, StockService stock, ControlGate gate, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.stock = stock;
        this.gate = gate;
        this.audit = audit;
    }

    /** bl: read just before by the service of deliveries, which refuses who may not see it. */
    @Transactional
    public void cancel(Authentication auth, BonLivraisonService.BlResponse bl, String reason) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
        String why = reason == null || reason.isBlank() ? null : reason.trim();
        if (why != null && why.length() > 300) throw new BadRequestException("BL_REASON_TOO_LONG", "Le motif a 300 caractères au plus.");
        // Two people at once: the second waits, then learns it is already cancelled.
        String status = jdbc.queryForObject("select status::text from bon_livraison where id = ? and org_id = ? for update", String.class, bl.id(), me.getOrgId());
        if ("CANCELLED".equals(status)) throw new BusinessRuleException("BL_CANCELLED", "Ce bon de livraison est déjà annulé.");
        if ("POSTED".equals(status)) {
            if (why == null || why.length() < 3) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi cette réception est annulée.");
            giveBack(auth, me, bl, why);
        }
        jdbc.update("update bon_livraison set status = 'CANCELLED', cancel_reason = ?, cancelled_by = ?, cancelled_at = now(), updated_at = now() where id = ?", why, me.getId(), bl.id());
        em.flush();
        em.clear();        // written beside JPA: the answer reads the delivery again
        audit.log("STOCK_BL_CANCELLED", "bon_livraison", bl.id(), "{\"received\":" + "POSTED".equals(status) + "}");
    }

    private void giveBack(Authentication auth, AppUser me, BonLivraisonService.BlResponse bl, String why) {
        if (bl.bcId() != null && "CLOSED".equals(jdbc.queryForObject("select status::text from purchase_order where id = ?", String.class, bl.bcId()))) {
            throw new BusinessRuleException("BL_ORDER_CLOSED", "La commande de cette réception est clôturée : la réception ne s'annule plus. Corrigez le stock par une sortie, avec sa cause.");
        }
        gate.pass(me, "bon_livraison", bl.id(), bl.projectId(), invoiced(me, bl), why);
        List<UUID> moves = jdbc.queryForList("""
                select m.id from stock_move m join bon_livraison_line l on l.id = m.bl_line_id
                 where l.bon_livraison_id = ? and m.reverses_id is null and not exists (select 1 from stock_move r where r.reverses_id = m.id)
                 order by m.move_type = 'IN', case when m.move_type = 'IN' then m.created_at end, m.created_at desc, m.id   -- what went back to the supplier returns first (T316)
                """, UUID.class, bl.id());
        try {
            for (UUID move : moves) stock.reverse(auth, move, new StockService.ReverseRequest("Réception annulée : " + why));
        } catch (BusinessRuleException e) {
            throw "STOCK_NEGATIVE_BALANCE".equals(e.getCode()) ? new BusinessRuleException("BL_ALREADY_USED",
                    "Des articles de cette réception sont déjà sortis du stock. Annulez d'abord leurs sorties, puis la réception. " + e.getMessage()) : e;
        }
    }

    /** The invoices already validated on the lines of this order would ask for more than what stays received. */
    private List<Found> invoiced(AppUser me, BonLivraisonService.BlResponse bl) {
        List<String> numbers = jdbc.queryForList("""
                select distinct coalesce(f.reference, 'sans numéro') from facture_line x join facture f on f.id = x.facture_id and f.status::text not in ('DRAFT', 'CANCELLED')
                  join bon_livraison_line l on l.bon_livraison_id = ? and (l.id = x.bl_line_id or l.bc_line_id = x.bc_line_id) where f.org_id = ? order by 1
                """, String.class, bl.id(), me.getOrgId());
        return numbers.isEmpty() ? List.of() : List.of(new Found(Control.DELIVERY_INVOICED, null, "Déjà facturé : " + String.join(", ", numbers)
                + ". Saisissez la bonne réception tout de suite, ou demandez un avoir au fournisseur."));
    }
}
