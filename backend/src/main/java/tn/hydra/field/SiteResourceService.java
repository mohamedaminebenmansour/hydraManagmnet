package tn.hydra.field;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** T59 (FJ8): the trades and the machines of the company, with what one hour costs. Only who sees the costs and places them comes here. */
@Service
public class SiteResourceService {

    /** used: written in a sheet; it is then put away, never deleted.
     *  picture, nameAr, nameEn: what the company chose for the phone, null = the rule; byRule: what the rule gives, null for a machine (T140). */
    public record Resource(UUID id, String kind, String name, BigDecimal hourCost, long sheets, String origin, UUID supplierId, String supplier,
                           String picture, String nameAr, String nameEn, WorkPictures.Trade byRule) {}

    /** hourCost null = not known; it counts from the day « from » (empty: today), the hours before keep their cost. archived: no longer proposed in the sheets.
     *  origin: a machine is OWN or HIRED, null = not said; supplierId only when it is hired (FJ12). picture, nameAr, nameEn: for a trade, null = the rule. */
    public record Change(String name, BigDecimal hourCost, LocalDate from, boolean archived, String origin, UUID supplierId, String picture, String nameAr, String nameEn) {}

    /** A machine or a trade written before the first sheet that names it. */
    public record NewResource(String kind, String name) {}

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public SiteResourceService(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public List<Resource> list(AppUser me) {
        return jdbc.query("""
                select r.id, r.kind, r.name, hydra_hour_cost(r.org_id, r.id, ?), (select count(distinct l.day_id) from site_day_line l where l.org_id = r.org_id and l.resource_id = r.id),
                       r.origin, r.supplier_id, t.name, r.picture, r.name_ar, r.name_en
                  from site_resource r left join party t on t.id = r.supplier_id where r.org_id = ? and r.archived_at is null order by r.kind desc, lower(r.name)
                """, (rs, i) -> new Resource(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getLong(5),
                rs.getString(6), rs.getObject(7, UUID.class), rs.getString(8),
                rs.getString(9), rs.getString(10), rs.getString(11), "PEOPLE".equals(rs.getString(2)) ? WorkPictures.trade(rs.getString(3)) : null), Date.valueOf(today()), me.getOrgId());
    }

    @Transactional
    public void change(AppUser me, UUID id, Change c) {
        String name = c == null ? null : SiteEntryService.blank(c.name());
        if (name == null || name.length() < 2 || name.length() > 60) throw new BadRequestException("RESOURCE_NAME", "Le nom a 2 à 60 lettres.");
        if (c.hourCost() != null && (c.hourCost().signum() < 0 || c.hourCost().compareTo(BigDecimal.valueOf(100_000)) > 0 || c.hourCost().stripTrailingZeros().scale() > 3)) {
            throw new BadRequestException("RESOURCE_COST", "Le coût d'une heure est un montant en TND, sans signe moins.");
        }
        if (c.origin() != null && !List.of("OWN", "HIRED").contains(c.origin()) || c.supplierId() != null && !"HIRED".equals(c.origin())) {
            throw new BadRequestException("RESOURCE_ORIGIN", "Dites si l'engin est à nous ou en location. Le fournisseur est celui d'un engin en location.");
        }
        if (c.supplierId() != null && jdbc.queryForList("select 1 from party where id = ? and org_id = ?", c.supplierId(), me.getOrgId()).isEmpty()) {
            throw new BadRequestException("RESOURCE_SUPPLIER", "Fournisseur introuvable.");
        }
        if (c.picture() != null && !WorkPictures.TRADES.contains(c.picture())) throw new BadRequestException("PICTURE_UNKNOWN", "Choisissez une image de la liste.");
        LocalDate from = c.from() == null ? today() : c.from();
        if (from.isAfter(today())) throw new BadRequestException("RESOURCE_COST_DAY", "Le nouveau coût commence aujourd'hui ou avant.");
        try {
            int done = jdbc.update("""
                    update site_resource set name = ?, origin = case when kind = 'MACHINE' then ? end, supplier_id = case when kind = 'MACHINE' then ?::uuid end,
                           picture = case when kind = 'PEOPLE' then ? end, name_ar = case when kind = 'PEOPLE' then ? end, name_en = case when kind = 'PEOPLE' then ? end, archived_at = case when ? then now() end, updated_by = ?, updated_at = now()
                     where id = ? and org_id = ? and archived_at is null
                    """, name, c.origin(), c.supplierId(), c.picture(), word(c.nameAr()), word(c.nameEn()), c.archived(), me.getId(), id, me.getOrgId());
            if (done == 0) throw new ResourceNotFoundException("RESOURCE_NOT_FOUND", "Métier ou engin introuvable.");
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("RESOURCE_EXISTS", "Ce nom existe déjà dans la liste.");
        }
        // A cost that is already the one of this day writes nothing.
        jdbc.update("""
                insert into site_resource_rate (org_id, resource_id, starts_on, hour_cost, created_by)
                select ?, ?, ?, x.cost, ? from (select ?::numeric(18,3) as cost) x where x.cost is distinct from hydra_hour_cost(?, ?, ?)
                on conflict (org_id, resource_id, starts_on) do update set hour_cost = excluded.hour_cost
                """, me.getOrgId(), id, Date.valueOf(from), me.getId(), c.hourCost(), me.getOrgId(), id, Date.valueOf(from));
        audit.log("SITE_RESOURCE_CHANGED", "site_resource", id, "{}");
    }

    @Transactional
    public void add(AppUser me, NewResource r) {
        String name = r == null ? null : SiteEntryService.blank(r.name());
        if (name == null || name.length() < 2 || name.length() > 60 || !List.of("PEOPLE", "MACHINE").contains(String.valueOf(r.kind()))) {
            throw new BadRequestException("RESOURCE_NAME", "Le nom a 2 à 60 lettres.");
        }
        try {
            UUID id = jdbc.queryForObject("insert into site_resource (org_id, kind, name, created_by) values (?, ?, ?, ?) returning id", UUID.class, me.getOrgId(), r.kind(), name, me.getId());
            audit.log("SITE_RESOURCE_ADDED", "site_resource", id, "{}");
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("RESOURCE_EXISTS", "Ce nom existe déjà dans la liste.");
        }
    }

    /** The trade or the machine of this name; a new name is added to the list of the company (FJ4). */
    public UUID named(AppUser me, String kind, String name) {
        jdbc.update("""
                insert into site_resource (org_id, kind, name, created_by) values (?, ?, ?, ?)
                on conflict (org_id, kind, lower(name)) where archived_at is null do nothing
                """, me.getOrgId(), kind, name, me.getId());
        return jdbc.queryForObject("select id from site_resource where org_id = ? and kind = ? and lower(name) = lower(?) and archived_at is null", UUID.class,
                me.getOrgId(), kind, name);
    }

    private static String word(String s) {
        String name = SiteEntryService.blank(s);
        if (name != null && (name.length() < 2 || name.length() > 60)) throw new BadRequestException("RESOURCE_NAME", "Le nom a 2 à 60 lettres.");
        return name;
    }

    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Tunis")); }
}
