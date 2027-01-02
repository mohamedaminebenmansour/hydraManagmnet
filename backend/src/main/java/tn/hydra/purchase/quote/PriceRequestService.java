package tn.hydra.purchase.quote;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import tn.hydra.common.PressOnce;

/** « Besoin »: the materials and OUR quantities that the quotes are compared on (docs/modules/purchase/devis.md §3, DV7). */
@Service
public class PriceRequestService {

    public record Line(UUID itemId, BigDecimal quantity) {}

    /** projectId: read once, when the need is created. */
    public record Need(UUID projectId, String object, LocalDate neededOn, List<Line> lines, Integer version) {}

    private static final int MAX_LINES = 100;

    private final JdbcTemplate jdbc;
    private final QuoteAccess access;
    private final PriceRequestQuery query;
    private final EventLogService audit;

    public PriceRequestService(JdbcTemplate jdbc, QuoteAccess access, PriceRequestQuery query, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.audit = audit;
    }

    @Transactional
    public UUID create(AppUser me, Need n) {
        if (n == null) throw new BadRequestException("NEED_EMPTY", "Écrivez le besoin.");
        access.requireProject(me, n.projectId());
        PressOnce.check(jdbc, me.getOrgId(), me.getId());
        check(me, n);
        UUID id = jdbc.queryForObject("insert into price_request (org_id, project_id, object, needed_on, created_by) values (?, ?, ?, ?, ?) returning id", UUID.class,
                me.getOrgId(), n.projectId(), n.object().trim(), n.neededOn(), me.getId());
        lines(me, id, n.lines());
        audit.log("PRICE_REQUEST_CREATED", "price_request", id, "{}");
        return id;
    }

    @Transactional
    public void save(AppUser me, UUID id, Need n) {
        open(me, id, n == null ? null : n.version());
        check(me, n);
        jdbc.update("update price_request set object = ?, needed_on = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                n.object().trim(), n.neededOn(), me.getId(), id, me.getOrgId());
        lines(me, id, n.lines());
        audit.log("PRICE_REQUEST_CHANGED", "price_request", id, "{}");
    }

    /** The quotes received stay: they are prices really offered. */
    @Transactional
    public void cancel(AppUser me, UUID id, Integer version) {
        open(me, id, version);
        jdbc.update("update price_request set cancelled_at = now(), version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?", me.getId(), id, me.getOrgId());
        audit.log("PRICE_REQUEST_CANCELLED", "price_request", id, "{}");
    }

    private void lines(AppUser me, UUID id, List<Line> lines) {
        UUID[] items = lines.stream().map(Line::itemId).toArray(UUID[]::new);
        jdbc.update("delete from price_request_line where request_id = ? and org_id = ? and item_id <> all(?)", id, me.getOrgId(), items);
        for (int i = 0; i < lines.size(); i++) {
            jdbc.update("""
                    insert into price_request_line (org_id, request_id, item_id, quantity, position) values (?, ?, ?, ?, ?)
                    on conflict (request_id, item_id) do update set quantity = excluded.quantity, position = excluded.position
                     where (price_request_line.quantity, price_request_line.position) is distinct from (excluded.quantity, excluded.position)
                    """, me.getOrgId(), id, lines.get(i).itemId(), lines.get(i).quantity(), i);
        }
    }

    private void check(AppUser me, Need n) {
        String object = QuoteAccess.text(n.object(), 120, "Le nom du besoin");
        if (object == null || object.length() < 3) throw new BadRequestException("NEED_OBJECT", "Donnez un nom au besoin, par exemple « Conduites de la zone nord ».");
        if (n.lines() == null || n.lines().isEmpty()) throw new BadRequestException("NEED_LINES", "Ajoutez au moins un article.");
        if (n.lines().size() > MAX_LINES) throw new BadRequestException("NEED_LINES", MAX_LINES + " articles au maximum.");
        Set<UUID> items = new HashSet<>();
        for (Line l : n.lines()) {
            if (l.itemId() == null) throw new BadRequestException("NEED_ITEM", "Une ligne n'a pas d'article.");
            if (l.quantity() == null) throw new BadRequestException("NEED_QUANTITY", "Une ligne n'a pas de quantité.");
            QuoteAccess.number(l.quantity(), 4, false, "La quantité");
            if (!items.add(l.itemId())) throw new BadRequestException("NEED_ITEM_TWICE", "Un article est écrit deux fois : mettez la quantité totale sur une seule ligne.");
        }
        Integer known = jdbc.queryForObject("select count(*) from stock_item where org_id = ? and id = any(?)", Integer.class, me.getOrgId(), items.toArray(UUID[]::new));
        if (known == null || known != items.size()) throw new BadRequestException("NEED_ITEM", "Article inconnu : rechargez la page.");
    }

    private void open(AppUser me, UUID id, Integer version) {
        jdbc.queryForList("select id from price_request where id = ? and org_id = ? for no key update", UUID.class, id, me.getOrgId());
        PriceRequestQuery.Request r = query.one(me, id);
        if (!access.sees(me, r.projectId(), QuoteAccess.WRITE)) throw PriceRequestQuery.notFound();
        if (r.cancelled()) throw new BusinessRuleException("NEED_CANCELLED", "Ce besoin est annulé.");
        if (version == null || version != r.version()) throw new BusinessRuleException("NEED_CHANGED", "Quelqu'un a modifié ce besoin pendant que vous l'aviez ouvert : rouvrez-le.");
    }
}
