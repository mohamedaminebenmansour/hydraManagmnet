package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * T391 (docs/modules/field/arrivee.md AR9): who answers when the site says « il manque » or « abîmé ». A named person each time: who ordered, the storekeeper
 * of the chantier, else who may order. Only somebody who is there today, may act on the signalements of this chantier, and is not the person who said it.
 */
@Service
public class DeliveryPeople {

    /** answers: ORDERER or STORE has it first. tellOther: the other one is told too. */
    public record Settings(String answers, boolean tellOther) {}

    /** has: null when nobody may; the signalement then waits in « À confier ». told: the other one, or null. */
    public record Named(UUID has, UUID told) {}

    private static final Set<String> FIRST = Set.of("ORDERER", "STORE");
    private static final String ABLE = """
            select u.id from app_user u where u.id = ? and u.org_id = ? and u.id <> ? and u.is_active and (u.absent_until is null or u.absent_until < current_date)
               and hydra_has_permission(u.id, 'TICKET_WRITE') and hydra_sees_project(?, u.id, 'TICKET_READ')
            """;

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public DeliveryPeople(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Settings of(UUID org) {
        return jdbc.query("select answers, tell_other from delivery_setting where org_id = ?", (rs, i) -> new Settings(rs.getString(1), rs.getBoolean(2)), org).stream().findFirst().orElse(new Settings("ORDERER", true));
    }

    @Transactional
    public Settings change(AppUser me, Settings s) {
        if (s == null || s.answers() == null || !FIRST.contains(s.answers())) throw new BadRequestException("DELIVERY_ANSWERS", "Choisissez qui répond en premier.");
        jdbc.update("""
                insert into delivery_setting (org_id, answers, tell_other, updated_by) values (?, ?, ?, ?)
                on conflict (org_id) do update set answers = excluded.answers, tell_other = excluded.tell_other, updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), s.answers(), s.tellOther(), me.getId());
        audit.log("DELIVERY_SETTING", "delivery_setting", me.getOrgId(), "{}");
        return of(me.getOrgId());
    }

    /** author: who said it on site; the storekeeper who receives the truck does not answer to himself. */
    @Transactional(readOnly = true)
    public Named named(AppUser author, UUID project, UUID order) {
        Settings s = of(author.getOrgId());
        UUID orderer = orderer(author, project, order), store = able(author, project, turns(project, "STORE", true));
        boolean storeFirst = "STORE".equals(s.answers());
        UUID has = storeFirst ? store == null ? orderer : store : orderer == null ? store : orderer;
        UUID other = Objects.equals(has, orderer) ? store : orderer;
        return new Named(has, s.tellOther() && !Objects.equals(has, other) ? other : null);
    }

    /** Who wrote this order; no order named, who wrote the last ones here; else who orders for this chantier. */
    private UUID orderer(AppUser author, UUID project, UUID order) {
        Set<UUID> people = new LinkedHashSet<>(jdbc.queryForList("select created_by from purchase_order where id = ? and org_id = ?", UUID.class, order, author.getOrgId()));
        if (people.isEmpty()) people.addAll(jdbc.queryForList("select created_by from purchase_order where org_id = ? and project_id = ? and status in ('CONFIRMED', 'CLOSED') order by created_at desc limit 5", UUID.class, author.getOrgId(), project));
        people.addAll(turns(project, "BUY", false));
        return able(author, project, List.copyOf(people));
    }

    /** onlyRole: the storekeeper himself. Without one, nobody is « the store »: everybody who may move the stock is too many people. */
    private List<UUID> turns(UUID project, String what, boolean onlyRole) {
        return jdbc.queryForList("select t.id from hydra_request_turns(?, ?, null) t(id) where not ? or hydra_holds_role(?, t.id, 'MAGASIN') order by t.id", UUID.class, project, what, onlyRole, project);
    }

    private UUID able(AppUser author, UUID project, List<UUID> people) {
        for (UUID p : people) if (!jdbc.queryForList(ABLE, p, author.getOrgId(), author.getId(), project).isEmpty()) return p;
        return null;
    }
}
