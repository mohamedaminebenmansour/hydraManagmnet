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

    /** used: written in a sheet; it is then put away, never deleted. */
    public record Resource(UUID id, String kind, String name, BigDecimal hourCost, long sheets) {}

    /** hourCost null = not known; it counts from the day « from » (empty: today), the hours before keep their cost. archived: no longer proposed in the sheets. */
    public record Change(String name, BigDecimal hourCost, LocalDate from, boolean archived) {}

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public SiteResourceService(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public List<Resource> list(AppUser me) {
        return jdbc.query("""
                select r.id, r.kind, r.name, hydra_hour_cost(r.org_id, r.id, ?), (select count(distinct l.day_id) from site_day_line l where l.org_id = r.org_id and l.resource_id = r.id)
                  from site_resource r where r.org_id = ? and r.archived_at is null order by r.kind desc, lower(r.name)
                """, (rs, i) -> new Resource(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getLong(5)), Date.valueOf(today()), me.getOrgId());
    }

    @Transactional
    public void change(AppUser me, UUID id, Change c) {
        String name = c == null ? null : SiteEntryService.blank(c.name());
        if (name == null || name.length() < 2 || name.length() > 60) throw new BadRequestException("RESOURCE_NAME", "Le nom a 2 à 60 lettres.");
        if (c.hourCost() != null && (c.hourCost().signum() < 0 || c.hourCost().compareTo(BigDecimal.valueOf(100_000)) > 0 || c.hourCost().stripTrailingZeros().scale() > 3)) {
            throw new BadRequestException("RESOURCE_COST", "Le coût d'une heure est un montant en TND, sans signe moins.");
        }
        LocalDate from = c.from() == null ? today() : c.from();
        if (from.isAfter(today())) throw new BadRequestException("RESOURCE_COST_DAY", "Le nouveau coût commence aujourd'hui ou avant.");
        try {
            int done = jdbc.update("""
                    update site_resource set name = ?, archived_at = case when ? then now() end, updated_by = ?, updated_at = now()
                     where id = ? and org_id = ? and archived_at is null
                    """, name, c.archived(), me.getId(), id, me.getOrgId());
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

    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Tunis")); }
}
