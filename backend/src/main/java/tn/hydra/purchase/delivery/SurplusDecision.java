package tn.hydra.purchase.delivery;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.OrderPrices;
import tn.hydra.stock.SitePlaces;
import tn.hydra.stock.StockService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

/**
 * T316 (SU3 to SU6): the buyer says « Garder » or « Rendre au fournisseur »; who keeps the store says « C'est reparti », and only then the stock goes down.
 * The paper of the order never changes: what is kept is added to it here.
 */
@Service
public class SurplusDecision {

    /** decision: KEEP or RETURN. */
    public record Decision(String decision, String reason) {}

    private record Waiting(UUID delivery, UUID order, UUID project, BigDecimal quantity, String decision, boolean gone) {}

    private record Leaving(UUID item, String uom, UUID place, boolean his, UUID supplier, UUID orderLine) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final OrderPrices prices;
    private final StockService stock;
    private final SitePlaces stores;
    private final EventLogService audit;
    private final EntityManager em;

    public SurplusDecision(JdbcTemplate jdbc, AppUserRepository users, OrderPrices prices, StockService stock, SitePlaces stores, EventLogService audit, EntityManager em) {
        this.em = em;
        this.jdbc = jdbc;
        this.users = users;
        this.prices = prices;
        this.stock = stock;
        this.stores = stores;
        this.audit = audit;
    }

    /** The delivery it belongs to. A decision can change until the goods left. */
    @Transactional
    public UUID decide(Authentication auth, UUID line, Decision d) {
        AppUser me = me(auth);
        if (d == null || !List.of("KEEP", "RETURN").contains(d.decision())) throw new BadRequestException("SURPLUS_DECISION", "Dites si vous gardez le matériel ou si vous le rendez.");
        String why = d.reason() == null || d.reason().isBlank() ? null : d.reason().trim();
        if (why != null && (why.length() < 3 || why.length() > 300)) throw new BadRequestException("SURPLUS_REASON", "La raison a de 3 à 300 lettres.");
        Waiting w = held(me, line, "PURCHASE_WRITE");
        if (w.gone()) throw new BusinessRuleException("SURPLUS_GONE", "Ce matériel est déjà reparti chez le fournisseur.");
        if (d.decision().equals(w.decision())) throw new BusinessRuleException("SURPLUS_DECIDED", "C'est déjà décidé.");
        if (w.quantity().signum() == 0) throw new BusinessRuleException("SURPLUS_NOTHING", "La commande a maintenant besoin de ce matériel : il n'y a plus rien en trop.");
        jdbc.update("update delivery_surplus set decision = ?, reason = ?, quantity = ?, decided_by = ?, decided_at = now() where line_id = ?", d.decision(), why, w.quantity(), me.getId(), line);
        if ("KEEP".equals(d.decision())) prices.priced(auth, me, line);        // the order costs more: its approval is asked again when the company wants one (D354)
        audit.log("STOCK_BL_SURPLUS_" + d.decision(), "bon_livraison", w.delivery(), "{\"line\":\"" + line + "\"}");
        return w.delivery();
    }

    /** « C'est reparti »: the goods leave the place they came to. What a subcontractor holds goes back to our store first, so his account is right. */
    @Transactional
    public UUID gone(Authentication auth, UUID line) {
        AppUser me = me(auth);
        Waiting w = held(me, line, "STOCK_MOVE");
        if (w.gone()) throw new BusinessRuleException("SURPLUS_GONE", "Ce matériel est déjà reparti chez le fournisseur.");
        if (!"RETURN".equals(w.decision())) throw new BusinessRuleException("SURPLUS_NOT_RETURNED", "L'acheteur n'a pas demandé de rendre ce matériel.");
        Leaving l = leaving(line, w.quantity());
        String note = "Livré en trop, rendu au fournisseur";
        UUID from = l.place();
        if (l.his()) {
            from = stores.only(me, w.project());
            move(auth, "TRANSFER", w, l, line, l.place(), from, null, note);
        }
        UUID move = move(auth, "OUT", w, l, line, from, null, l.supplier(), note);
        em.flush();                 // the line below names this move
        jdbc.update("update delivery_surplus set gone_by = ?, gone_at = now(), move_id = ? where line_id = ?", me.getId(), move, line);
        audit.log("STOCK_BL_SURPLUS_GONE", "bon_livraison", w.delivery(), "{\"line\":\"" + line + "\"}");
        return w.delivery();
    }

    private UUID move(Authentication auth, String type, Waiting w, Leaving l, UUID line, UUID from, UUID to, UUID party, String note) {
        return stock.postMove(auth, new StockService.PostMoveRequest(type, w.quantity(), l.uom(), LocalDate.now(), from, to, l.item(), null, party, null, note, l.orderLine(), line, null, w.project())).id();
    }

    /** A place this line really entered and that still has enough; the place of the delivery first. None has enough: the stock says what is left there. */
    private Leaving leaving(UUID line, BigDecimal quantity) {
        return jdbc.query("""
                select x.item_id, x.uom, p.id, p.type = 'HOLDER', coalesce(b.supplier_party_id, o.supplier_party_id), x.bc_line_id
                  from bon_livraison_line x join bon_livraison b on b.id = x.bon_livraison_id left join purchase_order o on o.id = b.bc_id
                  join stock_move m on m.bl_line_id = x.id and m.move_type = 'IN' and m.reverses_id is null join stock_location p on p.id = m.to_location_id
                  left join stock_balance a on a.location_id = p.id and a.item_id = x.item_id and a.org_id = x.org_id
                 where x.id = ? order by coalesce(a.balance_qty, 0) >= ? desc, p.id = b.location_id desc, m.qty desc, p.id limit 1
                """, (rs, i) -> new Leaving(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getBoolean(4), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class)),
                line, quantity).getFirst();
    }

    /** Locks the delivery, then its order: a decision, a cancellation and another delivery wait for each other. */
    private Waiting held(AppUser me, UUID line, String right) {
        jdbc.queryForList("select b.id from bon_livraison b join bon_livraison_line x on x.bon_livraison_id = b.id where x.id = ? and b.org_id = ? for update of b", line, me.getOrgId());
        jdbc.queryForList("select o.id from purchase_order o join purchase_order_line l on l.purchase_order_id = o.id join bon_livraison_line x on x.bc_line_id = l.id where x.id = ? and o.org_id = ? for update of o",
                line, me.getOrgId());
        return jdbc.query("""
                select n.delivery_id, n.order_id, b.project_id, n.quantity, n.decision, n.gone_at is not null from delivery_surplus_now n join bon_livraison b on b.id = n.delivery_id
                 where n.line_id = ? and n.org_id = ? and hydra_sees_project(b.project_id, ?, ?)
                """, (rs, i) -> new Waiting(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBigDecimal(4), rs.getString(5), rs.getBoolean(6)),
                line, me.getOrgId(), me.getId(), right).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("SURPLUS_NOT_FOUND", "Rien n'est en trop dans cette livraison."));
    }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user")); }
}
