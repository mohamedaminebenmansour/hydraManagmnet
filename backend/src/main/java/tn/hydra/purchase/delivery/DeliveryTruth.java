package tn.hydra.purchase.delivery;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.stock.HolderPlaces;
import tn.hydra.stock.SitePlaces;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

/** T143: what one delivery said, and the two words that close it: « Confirmer » (MV8) and « C'est réclamé » (MV5). No price here. */
@Service
public class DeliveryTruth {

    public record Share(String place, BigDecimal quantity) {}

    /** above the order (T316). quantity: 0 when the order needs it after all; decision null: the buyer has not decided. */
    public record Surplus(BigDecimal quantity, BigDecimal ordered, String decision, String reason, String by, Instant at, String goneBy, Instant goneAt) {}

    /** counted = accepted + refused. missing: the paper says it and we did not accept it. onPaper null: not said. */
    public record Line(UUID id, String item, String uom, BigDecimal onPaper, BigDecimal counted, BigDecimal refused, String reason, BigDecimal accepted, BigDecimal missing, List<Share> shares, Surplus surplus) {}

    /** waitsForOther: this person typed it and another one can confirm. canDecide, canGiveBack: the two words on what is above the order (T316). */
    public record Truth(LocalDate deliveredOn, Instant typedAt, String typedBy, String signer, String signerParty, String signerName, String place, boolean toConfirm, boolean canConfirm,
                        boolean waitsForOther, String confirmedBy, Instant confirmedAt, boolean missing, boolean canClaim, String claimNote, String claimedBy, Instant claimedAt, boolean canDecide, boolean canGiveBack, List<Line> lines) {}

    /** id null: the store that this delivery will make (F6). */
    public record Place(UUID id, String name, boolean central) {}

    public record Start(List<Place> places, List<HolderPlaces.Holder> holders) {}

    private record Head(UUID project, String status, String signer, UUID typedBy, boolean confirmed, boolean claimed) {}

    /** Two states read by the list, the home page and this page. bl: bon_livraison. GAP: the paper says more than what was accepted, and nobody asked the supplier. */
    public static final String GAP = "bl.status = 'POSTED' and bl.claimed_at is null and exists (select 1 from bon_livraison_line g where g.bon_livraison_id = bl.id and g.on_paper > g.qty_received)";
    /** T42 (MB7): something of this delivery is on no validated invoice. An order is invoiced as a whole, so what is invoiced covers its first deliveries. */
    public static final String TO_INVOICE = """
            bl.status = 'POSTED' and exists (select 1 from bon_livraison_line g where g.bon_livraison_id = bl.id and g.qty_received > 0
              and case when g.bc_line_id is null then g.qty_received > (select coalesce(sum(x.qty), 0) from facture_line x join facture f on f.id = x.facture_id and f.status = 'VALIDATED' where x.bl_line_id = g.id)
                  else (select sum(hydra_delivery_line_due(o.id)) from bon_livraison_line o join bon_livraison b on b.id = o.bon_livraison_id and b.status = 'POSTED'
                         where o.bc_line_id = g.bc_line_id and (b.received_at, o.id) <= (bl.received_at, g.id))
                     > (select coalesce(sum(x.qty), 0) from facture_line x join facture f on f.id = x.facture_id and f.status = 'VALIDATED' where x.bc_line_id = g.bc_line_id) end)
             and not exists (select 1 from facture f where f.bl_id = bl.id and f.status = 'VALIDATED')""";
    /** T316: above the order, and the buyer has not decided; then decided « Rendre », and still here. Counted, not « exists »: only the marked deliveries are looked at (VI-3). */
    public static final String SURPLUS = "bl.status = 'POSTED' and bl.above_order and (select count(*) from delivery_surplus_now n where n.delivery_id = bl.id and n.decision is null and n.quantity > 0) > 0";
    public static final String TO_GIVE_BACK = "bl.status = 'POSTED' and bl.above_order and (select count(*) from delivery_surplus_now n where n.delivery_id = bl.id and n.decision = 'RETURN' and n.gone_at is null) > 0";
    public static final String TO_CONFIRM = "bl.status = 'POSTED' and bl.signer = 'SUB' and bl.confirmed_at is null";

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final HolderPlaces holders;
    private final SitePlaces stores;
    private final EventLogService audit;

    public DeliveryTruth(JdbcTemplate jdbc, AppUserRepository users, HolderPlaces holders, SitePlaces stores, EventLogService audit) {
        this.stores = stores;
        this.jdbc = jdbc;
        this.users = users;
        this.holders = holders;
        this.audit = audit;
    }

    /** « Livré où ? »: the store of the chantier first, the depot, then who has a contract there. */
    @Transactional(readOnly = true)
    public Start start(Authentication auth, UUID project) {
        AppUser me = me(auth);
        require(me, project, "STOCK_MOVE");
        List<Place> places = new ArrayList<>();
        if (stores.none(me, project)) places.add(new Place(null, SitePlaces.NEW, false));
        places.addAll(jdbc.query("select id, name, type = 'CENTRAL' from stock_location where org_id = ? and active and (type = 'CENTRAL' or type = 'SITE' and project_id = ?) order by type = 'CENTRAL', created_at",
                (rs, i) -> new Place(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3)), me.getOrgId(), project));
        return new Start(places, holders.of(me, project));
    }

    @Transactional(readOnly = true)
    public Truth read(Authentication auth, UUID id) {
        AppUser me = me(auth);
        boolean confirms = can(auth, "PERM_STOCK_CONFIRM"), claims = can(auth, "PERM_PURCHASE_WRITE");
        Head h = head(me, id, "STOCK_VIEW", false);
        Map<UUID, List<Share>> shares = new HashMap<>();
        jdbc.query("select s.line_id, p.name, s.quantity from bon_livraison_share s join bon_livraison_line l on l.id = s.line_id join stock_location p on p.id = s.location_id where l.bon_livraison_id = ? order by p.name",
                rs -> { shares.computeIfAbsent(rs.getObject(1, UUID.class), x -> new ArrayList<>()).add(new Share(rs.getString(2), rs.getBigDecimal(3))); }, id);
        Map<UUID, Surplus> above = new HashMap<>();
        jdbc.query("""
                select n.line_id, n.quantity, n.qty_ordered, n.decision, n.reason, coalesce(u.full_name, u.email), n.decided_at, coalesce(g.full_name, g.email), n.gone_at
                  from delivery_surplus_now n left join app_user u on u.id = n.decided_by left join app_user g on g.id = n.gone_by where n.delivery_id = ?
                """, rs -> { above.put(rs.getObject(1, UUID.class), new Surplus(rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getString(4), rs.getString(5), rs.getString(6), instant(rs.getTimestamp(7)),
                rs.getString(8), instant(rs.getTimestamp(9)))); }, id);
        boolean decides = claims && above.values().stream().anyMatch(s -> s.goneAt() == null && s.quantity().signum() > 0) && sees(me, h.project(), "PURCHASE_WRITE"),
                gives = can(auth, "PERM_STOCK_MOVE") && above.values().stream().anyMatch(s -> "RETURN".equals(s.decision()) && s.goneAt() == null) && sees(me, h.project(), "STOCK_MOVE");
        List<Line> lines = jdbc.query("""
                select l.id, i.name, l.uom, l.on_paper, l.qty_received + l.refused, l.refused, l.refuse_reason, l.qty_received, greatest(coalesce(l.on_paper, 0) - l.qty_received, 0)
                  from bon_livraison_line l join stock_item i on i.id = l.item_id where l.bon_livraison_id = ? order by l.created_at, i.name, l.id
                """, (rs, i) -> new Line(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getString(7),
                rs.getBigDecimal(8), rs.getBigDecimal(9), shares.getOrDefault(rs.getObject(1, UUID.class), List.of()), above.get(rs.getObject(1, UUID.class))), id);
        boolean toConfirm = "POSTED".equals(h.status()) && "SUB".equals(h.signer()) && !h.confirmed(), missing = "POSTED".equals(h.status()) && lines.stream().anyMatch(l -> l.missing().signum() > 0);
        boolean mayConfirm = toConfirm && confirms && sees(me, h.project(), "STOCK_CONFIRM"), other = mayConfirm && ownWork(me, h);
        return jdbc.queryForObject("""
                select b.delivered_on, b.created_at, coalesce(a.full_name, a.email), b.signer, t.name, b.signer_name, p.name, coalesce(c.full_name, c.email), b.confirmed_at,
                       b.claim_note, coalesce(k.full_name, k.email), b.claimed_at
                  from bon_livraison b join app_user a on a.id = b.created_by join stock_location p on p.id = b.location_id left join party t on t.id = b.signer_party_id
                  left join app_user c on c.id = b.confirmed_by left join app_user k on k.id = b.claimed_by where b.id = ?
                """, (rs, i) -> new Truth(rs.getObject(1, LocalDate.class), rs.getTimestamp(2).toInstant(), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                toConfirm, mayConfirm && !other, other, rs.getString(8), instant(rs.getTimestamp(9)), missing,
                missing && !h.claimed() && claims && sees(me, h.project(), "PURCHASE_WRITE"), rs.getString(10), rs.getString(11),
                instant(rs.getTimestamp(12)), decides, gives, lines), id);
    }

    /** MV8: the subcontractor signed alone for a quantity we pay and he uses. One of ours looks, then says it is right. */
    @Transactional
    public void confirm(Authentication auth, UUID id) {
        AppUser me = me(auth);
        Head h = head(me, id, "STOCK_CONFIRM", true);
        if (!"POSTED".equals(h.status()) || !"SUB".equals(h.signer())) throw new BusinessRuleException("DELIVERY_NOTHING_TO_CONFIRM", "Cette livraison n'attend pas de confirmation.");
        if (h.confirmed()) throw new BusinessRuleException("DELIVERY_CONFIRMED", "Cette livraison est déjà confirmée.");
        if (ownWork(me, h)) throw new BusinessRuleException("DELIVERY_CONFIRM_SELF", "Vous avez saisi cette livraison : une autre personne la confirme, après avoir regardé le matériel.");
        jdbc.update("update bon_livraison set confirmed_by = ?, confirmed_at = now(), updated_at = now() where id = ?", me.getId(), id);
        audit.log("STOCK_BL_CONFIRMED", "bon_livraison", id, "{}");
    }

    @Transactional
    public void claimed(Authentication auth, UUID id, String note) {
        AppUser me = me(auth);
        Head h = head(me, id, "PURCHASE_WRITE", true);
        String said = note == null || note.isBlank() ? null : note.trim();
        if (said != null && said.length() > 300) throw new BadRequestException("CLAIM_NOTE", "300 lettres au plus.");
        if (jdbc.update("update bon_livraison bl set claimed_by = ?, claimed_at = now(), claim_note = ?, updated_at = now() where bl.id = ? and " + GAP, me.getId(), said, id) == 0) {
            throw new BusinessRuleException("DELIVERY_NOTHING_TO_CLAIM", h.claimed() ? "C'est déjà réclamé au fournisseur." : "Rien ne manque dans cette livraison.");
        }
        audit.log("STOCK_BL_CLAIMED", "bon_livraison", id, "{}");
    }

    /** MV8: the invoice pays a delivery that only the subcontractor signed. The company chooses what happens (« Contrôles »). */
    public List<Found> notConfirmed(AppUser me, UUID factureId, BigDecimal ttc) {
        List<String> found = jdbc.queryForList("""
                select coalesce(bl.reference, 'sans numéro') || ' (' || t.name || ')' from bon_livraison bl join party t on t.id = bl.signer_party_id join facture f on f.id = ? and f.org_id = bl.org_id
                 where bl.org_id = ? and\s""" + TO_CONFIRM + """
                   and (f.bl_id = bl.id or f.bc_id = bl.bc_id
                     or exists (select 1 from facture_line x join bon_livraison_line l on l.bon_livraison_id = bl.id and (l.id = x.bl_line_id or l.bc_line_id = x.bc_line_id) where x.facture_id = f.id))
                 order by bl.created_at
                """, String.class, factureId, me.getOrgId());
        return found.isEmpty() ? List.of() : List.of(new Found(Control.DELIVERY_TO_CONFIRM, ttc, "Livraison signée par le sous-traitant seul, pas encore confirmée par nous : " + String.join(", ", found) + "."));
    }

    /** Alone with this right, a person confirms their own work: a small company is not blocked. */
    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(() -> new AccessDeniedException("Unknown user")); }

    private static Instant instant(java.sql.Timestamp t) { return t == null ? null : t.toInstant(); }

    private static boolean can(Authentication auth, String right) { return auth.getAuthorities().stream().anyMatch(a -> right.equals(a.getAuthority())); }

    private boolean ownWork(AppUser me, Head h) {
        return me.getId().equals(h.typedBy()) && Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from app_user u where u.org_id = ? and u.is_active and u.id <> ? and hydra_has_permission(u.id, 'STOCK_CONFIRM') and hydra_sees_project(?, u.id, 'STOCK_CONFIRM'))
                """, Boolean.class, me.getOrgId(), me.getId(), h.project()));
    }

    private Head head(AppUser me, UUID id, String right, boolean lock) {
        Head h = jdbc.query("select project_id, status, signer, created_by, confirmed_at is not null, claimed_at is not null from bon_livraison where id = ? and org_id = ?" + (lock ? " for update" : ""),
                (rs, i) -> new Head(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getBoolean(5), rs.getBoolean(6)), id, me.getOrgId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("BL_NOT_FOUND", "Bon de livraison introuvable"));
        if (!sees(me, h.project(), right)) throw new ResourceNotFoundException("BL_NOT_FOUND", "Bon de livraison introuvable");
        return h;
    }

    private void require(AppUser me, UUID project, String right) {
        if (jdbc.queryForList("select 1 from project where id = ? and org_id = ?", project, me.getOrgId()).isEmpty() || !sees(me, project, right)) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        }
    }

    private boolean sees(AppUser me, UUID project, String right) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, ?)", Boolean.class, project, me.getId(), right));
    }
}
