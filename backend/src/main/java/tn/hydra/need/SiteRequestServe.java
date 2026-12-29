package tn.hydra.need;

import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.purchase.PurchaseOrderService;
import tn.hydra.stock.StockExitService;
import tn.hydra.stock.SitePlaces;
import tn.hydra.stock.StockService;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * T164 (DM3): a request ends as something: an exit, a transfer, an order, a day of a machine or of people, a word, or a refusal with a reason. Each act is written
 * by the module that owns it, with all its rules (stock never negative, visa of the order). A part may be given: the rest waits, with an owner.
 */
@Service
public class SiteRequestServe {

    /** key: of the screen, so that a second press is the same act. itemId: only when the request has no item yet. locationId: the store it comes from. */
    public record Given(UUID key, UUID itemId, UUID locationId, BigDecimal quantity) {}

    public record Ordered(UUID key, UUID itemId, BigDecimal quantity) {}

    public record Planned(UUID key, LocalDate day, String words) {}

    public record Said(UUID key, String words) {}

    private record Request(UUID id, UUID projectId, String kind, String what, UUID itemId, BigDecimal quantity, BigDecimal served, String unit, LocalDate neededOn, UUID articleId, UUID partyId,
                           String serve, UUID serveBy, String state, UUID draftId, String asker, String stage, boolean taken) {}

    private static final String WORD = "WORD";
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JdbcTemplate jdbc;
    private final SiteRequestQuery query;
    private final StockExitService exits;
    private final StockService stock;
    private final SitePlaces stores;
    private final PurchaseOrderService orders;
    private final EventLogService audit;
    private final EntityManager em;

    public SiteRequestServe(JdbcTemplate jdbc, SiteRequestQuery query, StockExitService exits, StockService stock, SitePlaces stores, PurchaseOrderService orders, EventLogService audit, EntityManager em) {
        this.stores = stores;
        this.jdbc = jdbc;
        this.query = query;
        this.exits = exits;
        this.stock = stock;
        this.orders = orders;
        this.audit = audit;
        this.em = em;
    }

    /** « Donner »: the exit of the store, to the person who asked or to the subcontractor. */
    @Transactional
    public void give(Authentication auth, UUID id, Given g) {
        AppUser me = query.me(auth);
        Request r = serving(me, id, g == null ? null : g.key(), "STORE");
        if (r == null) return;
        r = withItem(me, r, g.itemId());
        BigDecimal quantity = quantity(r, g.quantity());
        exits.post(auth, new StockExitService.NewExit(g.key(), "WORK", g.locationId(), r.projectId(), LocalDate.now(TUNIS), List.of(new StockExitService.NewLine(r.itemId(), quantity)), r.articleId(),
                r.articleId() == null, r.partyId(), cut(r.asker(), 80), null, r.taken() ? "Pris sur le chantier, dit au téléphone" : "Demande du chantier"), List.of());
        UUID move = jdbc.queryForObject("select move_id from stock_exit_line where exit_id = ? and org_id = ?", UUID.class, g.key(), me.getOrgId());
        act(me, r, g.key(), "EXIT", quantity, move, null, null, null);
    }

    /** « Envoyer au chantier »: from the central store or another chantier to the store of this one. */
    @Transactional
    public void move(Authentication auth, UUID id, Given g) {
        AppUser me = query.me(auth);
        Request r = serving(me, id, g == null ? null : g.key(), "STORE");
        if (r == null) return;
        gone(r);
        r = withItem(me, r, g.itemId());
        BigDecimal quantity = quantity(r, g.quantity());
        UUID to = jdbc.queryForList("select id from stock_location where org_id = ? and project_id = ? and active and type = 'SITE' order by created_at limit 1", UUID.class, me.getOrgId(), r.projectId())
                .stream().findFirst().orElse(null);
        if (to == null) to = stores.only(me, r.projectId());
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 129))", String.valueOf(g.locationId()));
        UUID move = stock.postMove(auth, new StockService.PostMoveRequest("TRANSFER", quantity, null, LocalDate.now(TUNIS), g.locationId(), to, r.itemId(), null, null, null,
                "Demande du chantier : " + cut(r.asker(), 80), null, null, null, r.projectId())).id();
        em.flush();
        act(me, r, g.key(), "TRANSFER", quantity, move, null, null, null);
    }

    /** « Commander »: a draft order with this line. The buyer adds the supplier and the price; its visa stays the visa of any order. */
    @Transactional
    public UUID order(Authentication auth, UUID id, Ordered o) {
        AppUser me = query.me(auth);
        if (o != null && o.key() != null) {
            List<UUID> before = jdbc.queryForList("select order_id from site_request_act where id = ? and org_id = ? and request_id = ? and order_id is not null", UUID.class, o.key(), me.getOrgId(), id);
            if (!before.isEmpty()) return before.getFirst();
        }
        Request r = serving(me, id, o == null ? null : o.key(), "BUY");
        gone(r);
        if (r.draftId() != null) return r.draftId();
        if ("MATERIAL".equals(r.kind())) r = withItem(me, r, o.itemId());
        BigDecimal quantity = "MATERIAL".equals(r.kind()) ? quantity(r, o.quantity()) : null;
        LocalDate today = LocalDate.now(TUNIS);
        UUID order = orders.create(auth, new PurchaseOrderService.CreateBcRequest(r.projectId(), null, null, today, r.neededOn() == null || r.neededOn().isBefore(today) ? null : r.neededOn(),
                "Demande du chantier : " + r.what() + ", " + r.asker(), null,
                r.itemId() == null ? List.of() : List.of(new PurchaseOrderService.CreateBcLineRequest(r.itemId(), quantity, null, null, null)))).id();
        em.flush();
        act(me, r, o.key(), "ORDER", quantity, null, order, null, null);
        return order;
    }

    /** The store does not have it: the buyer has it now. */
    @Transactional
    public void toBuy(Authentication auth, UUID id) {
        AppUser me = query.me(auth);
        Request r = locked(me, id);
        if ("BUY".equals(r.serve())) return;
        requireServing(me, r, "STORE");
        gone(r);
        jdbc.update("update site_request set serve = 'BUY', serve_by = null where id = ?", id);
        audit.log("SITE_REQUEST_TO_BUY", "site_request", id, "{}");
    }

    /** « C'est prévu »: a machine or people for a day. The page of that day shows it, and the sheet of the day says what really worked. */
    @Transactional
    public void plan(Authentication auth, UUID id, Planned p) {
        AppUser me = query.me(auth);
        Request r = serving(me, id, p == null ? null : p.key(), null);
        if (r == null) return;
        if ("MATERIAL".equals(r.kind())) throw new BadRequestException("PLAN_KIND", "Le matériel se donne, s'envoie ou se commande.");
        LocalDate today = LocalDate.now(TUNIS);
        if (p.day() == null || p.day().isBefore(today) || p.day().isAfter(today.plusYears(1))) throw new BadRequestException("PLAN_DAY", "Dites pour quel jour, à partir d'aujourd'hui.");
        act(me, r, p.key(), "DAY", null, null, null, p.day(), words(p.words(), false));
    }

    /** « C'est fait »: what is neither a store, an order nor a day; or the rest is no longer needed. */
    @Transactional
    public void say(Authentication auth, UUID id, Said s) {
        AppUser me = query.me(auth);
        Request r = serving(me, id, s == null ? null : s.key(), WORD);
        if (r == null) return;
        act(me, r, s.key(), "WORD", null, null, null, null, words(s.words(), true));
    }

    @Transactional
    public void refuse(Authentication auth, UUID id, String reason) {
        AppUser me = query.me(auth);
        Request r = locked(me, id);
        requireServing(me, r, null);
        String why = SiteRequestAsk.blank(reason);
        if (why == null || why.length() > 500) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi : la personne sur le chantier doit comprendre.");
        if (r.served().signum() > 0 || r.draftId() != null) throw new BusinessRuleException("REQUEST_STARTED", "Une partie est déjà servie : terminez avec un mot, ou annulez d'abord la sortie ou la commande.");
        jdbc.update("update site_request set status = 'REFUSED', serve = null, serve_by = null, end_reason = ?, ended_by = ?, ended_at = now() where id = ?", why, me.getId(), id);
        audit.log("SITE_REQUEST_REFUSED", "site_request", id, "{}");
    }

    // ── the same start for each act ─────────────────────────────────────────────────────────────────────────────────

    /** The request, locked, when this person may serve it; null when this act is already written (second press). */
    private Request serving(AppUser me, UUID id, UUID key, String need) {
        if (key == null) throw new BadRequestException("ENTRY_ID_REQUIRED", "L'action n'a pas d'identifiant.");
        Request r = locked(me, id);
        if (!jdbc.queryForList("select 1 from site_request_act where id = ? and org_id = ? and request_id = ?", key, me.getOrgId(), id).isEmpty()) return null;
        requireServing(me, r, need);
        return r;
    }

    private Request locked(AppUser me, UUID id) {
        query.requireSeen(me, id);
        jdbc.queryForList("select id from site_request where id = ? and org_id = ? for update", UUID.class, id, me.getOrgId());
        return jdbc.queryForObject("""
                select r.id, r.project_id, r.kind, r.what, r.item_id, r.quantity, r.served, r.unit, r.needed_on, r.article_id, r.party_id, r.serve, r.serve_by, r.state, r.draft_id, coalesce(a.full_name, a.email), r.stage, q.taken
                  from site_request_now r join site_request q on q.id = r.id join app_user a on a.id = r.asked_by where r.id = ? and r.org_id = ?
                """, (rs, i) -> new Request(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getBigDecimal(6), rs.getBigDecimal(7),
                rs.getString(8), rs.getObject(9, LocalDate.class), rs.getObject(10, UUID.class), rs.getObject(11, UUID.class), rs.getString(12), rs.getObject(13, UUID.class), rs.getString(14),
                rs.getObject(15, UUID.class), rs.getString(16), rs.getString(17), rs.getBoolean(18)), id, me.getOrgId());
    }

    /** need: STORE or BUY for an act of the store or of the buyer, whoever has it now; null: the person who has it; WORD: the same person, who may also say that what was ordered came (T335). */
    private void requireServing(AppUser me, Request r, String need) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select hydra_serves_request(?, ?, ?, ?)", Boolean.class, r.projectId(), need == null || WORD.equals(need) ? r.serve() : need, need == null || WORD.equals(need) ? r.serveBy() : null, me.getId()))) {
            throw new AccessDeniedException("Cette demande attend une autre personne.");
        }
        if (!"SERVE".equals(r.state())) {
            throw new BusinessRuleException("REQUEST_NOT_OPEN", "DECIDE".equals(r.state()) ? "Cette demande n'est pas encore acceptée." : "Cette demande est déjà terminée : rechargez la page.");
        }
        if (r.stage() != null && !WORD.equals(need)) throw new BusinessRuleException("REQUEST_ORDERED", "Cette demande est déjà commandée : elle attend sa livraison.");
    }

    /** T371: what is already taken is not sent nor bought: only its exit is missing. */
    private static void gone(Request r) {
        if (r.taken()) throw new BusinessRuleException("REQUEST_TAKEN", "Ce matériel est déjà pris : écrivez sa sortie, ou refusez avec une raison.");
    }

    /** Asked in words or with a photo: the person who serves says which item it is. */
    private Request withItem(AppUser me, Request r, UUID chosen) {
        if (r.itemId() != null) return r;
        if (!"MATERIAL".equals(r.kind())) throw new BadRequestException("PLAN_KIND", "Seul le matériel sort du dépôt.");
        if (chosen == null) throw new BadRequestException("ITEM_REQUIRED", "Dites de quel matériel il s'agit.");
        query.requireItem(me, chosen);
        return new Request(r.id(), r.projectId(), r.kind(), r.what(), chosen, null, r.served(), r.unit(), r.neededOn(), r.articleId(), r.partyId(), r.serve(), r.serveBy(), r.state(), r.draftId(), r.asker(), r.stage(), r.taken());
    }

    private static BigDecimal quantity(Request r, BigDecimal typed) {
        BigDecimal left = r.quantity() == null ? null : r.quantity().subtract(r.served());
        BigDecimal q = typed == null ? left : typed;
        if (q == null || q.signum() <= 0 || q.stripTrailingZeros().scale() > 3) throw new BadRequestException("QUANTITY_REQUIRED", "Écrivez une quantité plus grande que 0.");
        if (left != null && q.compareTo(left) > 0) {
            throw new BadRequestException("MORE_THAN_ASKED", "Il reste " + SiteRequestAnswers.number(left) + " " + r.unit() + " à servir dans cette demande.");
        }
        return q;
    }

    private void act(AppUser me, Request r, UUID key, String kind, BigDecimal quantity, UUID move, UUID order, LocalDate day, String words) {
        jdbc.update("insert into site_request_act (id, org_id, request_id, kind, quantity, move_id, order_id, day, words, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                key, me.getOrgId(), r.id(), kind, quantity, move, order, day, words, me.getId());
        audit.log("SITE_REQUEST_SERVED", "site_request", r.id(), "{\"kind\":\"" + kind + "\"}");
    }

    private static String words(String s, boolean required) {
        String text = SiteRequestAsk.blank(s);
        if (required && text == null) throw new BadRequestException("WORDS_REQUIRED", "Dites en quelques mots ce qui est fait.");
        if (text != null && text.length() > 500) throw new BadRequestException("WORDS_REQUIRED", "500 lettres au plus.");
        return text;
    }

    private static String cut(String s, int most) { return s.length() > most ? s.substring(0, most) : s; }
}
