package tn.hydra.purchase;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T103 (docs/modules/purchase/controles-commande.md OC4): what a chantier needs of an item, typed by a person: a quantity, or so much per unit of an article
 * of the marché (then it follows the bordereau). Nothing typed = nothing compared.
 */
@Service
public class ItemNeeds {

    /** quantity: the need in the unit of the item. ordered: every order waiting for a visa, confirmed or closed, written in that unit. */
    public record Row(UUID id, UUID itemId, String item, String unit, UUID articleId, String article, String articleUnit, BigDecimal articleQuantity, BigDecimal perUnit,
                      BigDecimal quantity, BigDecimal ordered) {}

    public record Request(UUID projectId, UUID itemId, UUID articleId, BigDecimal perUnit, BigDecimal quantity) {}

    public record Choice(UUID id, String label, String unit) {}

    public record Page(List<Row> rows, List<Choice> items, List<Choice> articles) {}

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    /** The orders that count: a draft is not an order, a cancelled one is none. Another unit than the item's cannot be added. */
    private static final String ORDERED = """
            select l.item_id, sum(l.qty_ordered) as qty from purchase_order_line l join purchase_order p on p.id = l.purchase_order_id join stock_item i on i.id = l.item_id
             where p.org_id = ? and p.project_id = ? and p.status in ('PENDING_APPROVAL', 'CONFIRMED', 'CLOSED') and lower(trim(l.uom)) = lower(trim(i.uom)) and p.id is distinct from ?
             group by l.item_id
            """;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;

    public ItemNeeds(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth, UUID projectId) {
        AppUser me = me(auth);
        seen(me, projectId);
        Map<UUID, BigDecimal> ordered = ordered(me.getOrgId(), projectId, null);
        List<Row> rows = jdbc.query("""
                select n.id, n.item_id, i.name, i.uom, n.article_id, b.article_label, b.unit, b.quantity, n.per_unit, coalesce(n.quantity, round(n.per_unit * coalesce(b.quantity, 0), 4))
                  from item_need n join stock_item i on i.id = n.item_id
                  left join bordereau_article b on b.org_id = n.org_id and b.project_id = n.project_id and b.article_key = n.article_id::text
                 where n.org_id = ? and n.project_id = ? order by i.name, b.sort_order nulls first
                """, (rs, x) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6),
                rs.getString(7), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getBigDecimal(10), ordered.getOrDefault(rs.getObject(2, UUID.class), BigDecimal.ZERO)), me.getOrgId(), projectId);
        return new Page(rows,
                jdbc.query("select id, name, uom from stock_item where org_id = ? and active order by name", (rs, x) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), me.getOrgId()),
                jdbc.query("select article_key::uuid, article_label, unit from bordereau_article where org_id = ? and project_id = ? and quantity is not null and not stopped order by sort_order",
                        (rs, x) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), me.getOrgId(), projectId));
    }

    @Transactional
    public UUID add(Authentication auth, Request r) {
        AppUser me = me(auth);
        if (r == null || r.projectId() == null || r.itemId() == null) throw new BadRequestException("ITEM_NEED_EMPTY", "Choisissez l'article du stock.");
        seen(me, r.projectId());
        BigDecimal typed = r.articleId() == null ? r.quantity() : r.perUnit();
        if (typed == null || typed.signum() <= 0 || typed.compareTo(MAX) >= 0 || typed.stripTrailingZeros().scale() > (r.articleId() == null ? 4 : 6)) {
            throw new BadRequestException("ITEM_NEED_QTY", r.articleId() == null ? "Écrivez la quantité nécessaire." : "Écrivez combien il en faut pour une unité de l'article.");
        }
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from stock_item where id = ? and org_id = ?) and (?::uuid is null or exists (select 1 from project_article where id = ? and org_id = ? and project_id = ?))
                """, Boolean.class, r.itemId(), me.getOrgId(), r.articleId(), r.articleId(), me.getOrgId(), r.projectId()))) {
            throw new BadRequestException("ITEM_NEED_UNKNOWN", "Article inconnu : rechargez la page.");
        }
        try {
            UUID id = jdbc.queryForObject("""
                    insert into item_need (org_id, project_id, item_id, article_id, per_unit, quantity, created_by) values (?, ?, ?, ?, ?, ?, ?) returning id
                    """, UUID.class, me.getOrgId(), r.projectId(), r.itemId(), r.articleId(), r.articleId() == null ? null : typed, r.articleId() == null ? typed : null, me.getId());
            audit.log("ITEM_NEED_ADDED", "item_need", id, "{}");
            return id;
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("ITEM_NEED_EXISTS", "Ce besoin est déjà écrit : retirez l'ancien d'abord.");
        }
    }

    @Transactional
    public void remove(Authentication auth, UUID id) {
        AppUser me = me(auth);
        UUID project = jdbc.queryForList("select project_id from item_need where id = ? and org_id = ?", UUID.class, id, me.getOrgId())
                .stream().findFirst().orElseThrow(ItemNeeds::notFound);
        seen(me, project);
        jdbc.update("delete from item_need where id = ? and org_id = ?", id, me.getOrgId());
        audit.log("ITEM_NEED_REMOVED", "item_need", id, "{}");
    }

    /** The need of each item of this chantier; an item nobody described is not in the answer. */
    public Map<UUID, BigDecimal> needs(UUID orgId, UUID projectId) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        jdbc.query("""
                select n.item_id, sum(coalesce(n.quantity, n.per_unit * coalesce(b.quantity, 0)))
                  from item_need n left join bordereau_article b on b.org_id = n.org_id and b.project_id = n.project_id and b.article_key = n.article_id::text
                 where n.org_id = ? and n.project_id = ? group by n.item_id
                """, rs -> { out.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2).setScale(4, RoundingMode.HALF_UP)); }, orgId, projectId);
        return out;
    }

    /** except: this order is left out, so that its own lines are not counted twice. */
    public Map<UUID, BigDecimal> ordered(UUID orgId, UUID projectId, UUID except) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        jdbc.query(ORDERED, rs -> { out.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2)); }, orgId, projectId, except);
        return out;
    }

    private void seen(AppUser me, UUID projectId) {
        boolean ok = Boolean.TRUE.equals(me.getIsOwner())
                ? Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project where id = ? and org_id = ?)", Boolean.class, projectId, me.getOrgId()))
                : Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, 'PURCHASE_WRITE')", Boolean.class, projectId, me.getId()));
        if (!ok) throw notFound();
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("ITEM_NEED_NOT_FOUND", "Chantier ou besoin introuvable.");
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }
}
