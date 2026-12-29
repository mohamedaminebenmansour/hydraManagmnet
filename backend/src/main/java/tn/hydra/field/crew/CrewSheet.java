package tn.hydra.field.crew;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * T216 (docs/modules/field/pointage.md PT-10 to PT-12): the names of one sheet. They make their own lines by trade (« named »), so a number is never typed beside a name;
 * somebody of ours whose name is not known yet stays an ordinary line.
 */
@Service
public class CrewSheet {

    /** mark: PRESENT, HALF or ABSENT. hours null: the usual ones. idleReason: BREAKDOWN, WAITING or RAIN; there and zero hours needs one (PT-4b). */
    public record NewWorker(String name, String trade, String mark, BigDecimal hours, UUID articleId, String idleReason) {
        public NewWorker(String name, String trade, String mark, BigDecimal hours, UUID articleId) { this(name, trade, mark, hours, articleId, null); }
    }

    public record Worker(UUID id, String name, String trade, String mark, BigDecimal hours, UUID articleId, String idleReason) {}

    /** on: the company uses names. people: proposed for this sheet, those of the last one first. */
    public record Offer(boolean on, List<Worker> people) {}

    private static final int MAX = 100;
    private static final BigDecimal DAY = BigDecimal.valueOf(8), HALF = BigDecimal.valueOf(4);

    private final JdbcTemplate jdbc;
    private final CrewNames names;

    public CrewSheet(JdbcTemplate jdbc, CrewNames names) {
        this.jdbc = jdbc;
        this.names = names;
    }

    /** The names on a sheet; an erased one is counted without its name. Nothing when the company does not use names. */
    public List<Worker> of(UUID org, UUID day) {
        if (!names.on(org)) return List.of();
        return jdbc.query("""
                select x.worker_id, coalesce(n.name, ?), r.name, x.mark, x.hours, x.article_id, x.idle_reason from site_day_worker x join site_resource r on r.id = x.resource_id
                  left join site_worker_name n on n.worker_id = x.worker_id where x.org_id = ? and x.day_id = ? order by lower(n.name) nulls last, x.id
                """, (rs, i) -> new Worker(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getObject(6, UUID.class), rs.getString(7)), CrewNames.GONE, org, day);
    }

    /** PT-10: who was on the last sheet of this team, or this chantier, in the thirty days before. Everybody is proposed present: the person touches who is missing. */
    public Offer offer(UUID org, UUID project, UUID team, LocalDate day) {
        if (!names.on(org)) return new Offer(false, List.of());
        return new Offer(true, jdbc.query("""
                select distinct on (lower(n.name)) w.id, n.name, r.name from site_day d join site_day_worker x on x.day_id = d.id join site_worker w on w.id = x.worker_id and w.archived_at is null
                  join site_worker_name n on n.worker_id = w.id join site_resource r on r.id = w.resource_id
                 where d.org_id = ? and d.project_id = ? and d.team_id is not distinct from ? and d.day < ? and d.day >= ? order by lower(n.name)
                """, (rs, i) -> new Worker(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), "PRESENT", DAY, null, null), org, project, team, java.sql.Date.valueOf(day), java.sql.Date.valueOf(day.minusDays(30))));
    }

    public boolean hasNames(UUID org, UUID day) { return !jdbc.queryForList("select 1 from site_day_worker where org_id = ? and day_id = ? limit 1", org, day).isEmpty(); }

    /** asked null: the sender does not know the names (an older phone): those written stay (PT-12). Then the lines of these people are made again from the names. */
    public void write(AppUser me, UUID day, List<NewWorker> asked) {
        if (asked != null && (!asked.isEmpty() || names.on(me.getOrgId()))) {
            names.requireOn(me);
            if (asked.size() > MAX) throw new BadRequestException("DAY_TOO_LONG", "La fiche a trop de personnes (100 au plus).");
            keepErased(me, day);
            Set<UUID> seen = new HashSet<>();
            for (NewWorker w : asked) if (!CrewNames.GONE.equals(w.name())) add(me, day, w, seen);
        }
        lines(me, day);
    }

    /** A name erased since cannot be sent again: its day stays as it was written. */
    private void keepErased(AppUser me, UUID day) {
        jdbc.update("delete from site_day_worker x where x.org_id = ? and x.day_id = ? and exists (select 1 from site_worker_name n where n.worker_id = x.worker_id)", me.getOrgId(), day);
    }

    private void add(AppUser me, UUID day, NewWorker w, Set<UUID> seen) {
        String name = CrewNames.clean(w.name());
        if (w.mark() == null || !Set.of("PRESENT", "HALF", "ABSENT").contains(w.mark())) throw new BadRequestException("PERSON_MARK", "« " + name + " » : présent, demi-journée ou absent.");
        BigDecimal hours = "ABSENT".equals(w.mark()) ? BigDecimal.ZERO : w.hours() != null ? w.hours() : "HALF".equals(w.mark()) ? HALF : DAY;
        String idle = "ABSENT".equals(w.mark()) || w.idleReason() == null || w.idleReason().isBlank() ? null : w.idleReason();
        if (idle != null && !Set.of("BREAKDOWN", "WAITING", "RAIN").contains(idle)) throw new BadRequestException("LINE_REASON", "« " + name + " » : panne, attente ou pluie.");
        if (!"ABSENT".equals(w.mark()) && hours.signum() == 0 && idle == null) throw new BadRequestException("LINE_REASON", "« " + name + " » était là et n'a pas travaillé : choisissez pourquoi.");
        if (!"ABSENT".equals(w.mark()) && (hours.signum() < 0 || hours.compareTo(BigDecimal.valueOf(24)) > 0)) throw new BadRequestException("LINE_HOURS", "« " + name + " » : indiquez ses heures (24 au plus).");
        UUID resource = names.trade(me, name, w.trade()), id = names.named(me, name, resource);
        if (!seen.add(id)) throw new BadRequestException("PERSON_TWICE", "« " + name + " » est deux fois sur la fiche.");
        jdbc.queryForObject("select id from site_worker where id = ? for update", UUID.class, id);
        jdbc.update("insert into site_day_worker (org_id, day_id, worker_id, resource_id, mark, hours, article_id, idle_reason) values (?, ?, ?, ?, ?, ?, ?, ?)", me.getOrgId(), day, id, resource, w.mark(), hours, w.articleId(), idle);
        BigDecimal all = jdbc.queryForObject("""
                select coalesce(sum(case x.mark when 'PRESENT' then 1 when 'HALF' then 0.5 else 0 end), 0) from site_day_worker x join site_day d on d.id = x.day_id
                 where x.org_id = ? and x.worker_id = ? and d.day = (select day from site_day where id = ?)
                """, BigDecimal.class, me.getOrgId(), id, day);
        if (all.compareTo(BigDecimal.ONE) > 0) throw new BusinessRuleException("PERSON_ELSEWHERE", "« " + name + " » est déjà pointé ce jour sur une autre fiche. Mettez une demi-journée sur chacune, ou « Absent » ici.");
    }

    private void lines(AppUser me, UUID day) {
        jdbc.update("""
                insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours, article_id, idle_reason, named)
                select ?, ?, (select coalesce(max(position), 0) from site_day_line where day_id = ?) + row_number() over (order by min(r.name), x.hours desc), x.resource_id, count(*), x.hours, x.article_id, x.idle_reason, true
                  from site_day_worker x join site_resource r on r.id = x.resource_id where x.org_id = ? and x.day_id = ? and x.mark <> 'ABSENT' group by x.resource_id, x.hours, x.article_id, x.idle_reason
                """, me.getOrgId(), day, day, me.getOrgId(), day);
    }
}
