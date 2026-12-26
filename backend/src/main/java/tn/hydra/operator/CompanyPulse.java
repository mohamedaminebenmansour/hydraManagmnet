package tn.hydra.operator;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T206 (SU1 to SU4): which company works in HYDRA and which one is stopping. Numbers only: nothing here says a chantier, a supplier, a person or an amount. */
@Service
public class CompanyPulse {

    /** acts: what people saved in seven days, and in the seven days before. One press = one act. troubles: « Un souci » not answered. until: end of the plan. */
    public record Line(UUID id, String company, LocalDate since, int people, int came, LocalDate lastDay, long acts, long actsBefore, int troubles, long megabytes, String plan, LocalDate until, List<String> why) {}

    /** Under this, half less means nothing: a small company has quiet weeks. */
    static final int ENOUGH = 10;
    static final int QUIET_DAYS = 7, NEVER_DAYS = 3;

    private final JdbcTemplate system;

    public CompanyPulse(@Qualifier("system") JdbcTemplate system) { this.system = system; }

    /** The ones to call first. */
    public List<Line> read() {
        List<Line> all = new ArrayList<>(system.query("""
                select o.id, o.name, o.created_at::date as since, p.people, p.came, greatest(p.last_in, w.last_act)::date as last_day, coalesce(w.now_acts, 0) as acts, coalesce(w.old_acts, 0) as before,
                       (select count(*) from trouble t where t.org_id = o.id and t.done_at is null) as troubles,
                       ((select coalesce(sum(size_bytes), 0) from document_revision r join document d on d.id = r.document_id where d.org_id = o.id) + (select coalesce(sum(size_bytes), 0) from site_message_part r where r.org_id = o.id)) / 1048576 as mb,
                       case when c.kind = 'TRIAL' then 'essai' when c.kind = 'STOPPED' then 'arrêté' when c.kind = 'ACTIVE' then 'abonné' else 'sans fin' end as plan, c.ends_on,
                       coalesce(hydra_plan_state(c), 'OPEN') as state
                  from organization o left join company_plan c on c.org_id = o.id
                  cross join lateral (select count(*) filter (where u.is_active) as people, count(*) filter (where u.is_active and u.last_login_at > now() - interval '7 days') as came, max(u.last_login_at) as last_in
                                        from app_user u where u.org_id = o.id and not u.is_support) p
                  left join lateral (select count(distinct l.tx_id) filter (where l.occurred_at > now() - interval '7 days') as now_acts,
                                            count(distinct l.tx_id) filter (where l.occurred_at <= now() - interval '7 days') as old_acts, max(l.occurred_at) as last_act
                                       from change_log l where l.org_id = o.id and l.user_id is not null and l.table_name <> 'app_user' and l.occurred_at > now() - interval '14 days') w on true
                """, (rs, i) -> {
            LocalDate since = rs.getObject("since", LocalDate.class), last = rs.getObject("last_day", LocalDate.class), until = rs.getObject("ends_on", LocalDate.class);
            long acts = rs.getLong("acts"), before = rs.getLong("before");
            return new Line(rs.getObject("id", UUID.class), rs.getString("name"), since, rs.getInt("people"), rs.getInt("came"), last, acts, before, rs.getInt("troubles"), rs.getLong("mb"),
                    rs.getString("plan"), until, why(rs.getString("state"), since, last, until, acts, before, rs.getInt("troubles"), LocalDate.now()));
        }));
        all.sort(java.util.Comparator.comparing((Line l) -> l.why().isEmpty()).thenComparing(l -> l.lastDay() == null ? LocalDate.MIN : l.lastDay()).thenComparing(Line::company));
        return all;
    }

    /** Why somebody should call this company today. Empty: all is well. */
    static List<String> why(String state, LocalDate since, LocalDate last, LocalDate until, long acts, long before, int troubles, LocalDate today) {
        List<String> why = new ArrayList<>();
        if (state.equals("READ_ONLY")) return why;                                                     // decided by us: nothing to discover
        if (last == null) { if (!since.plusDays(NEVER_DAYS).isAfter(today)) why.add("personne n'est jamais entré"); }
        else if (last.plusDays(QUIET_DAYS).isBefore(today)) why.add("personne depuis le " + last);
        else if (before >= ENOUGH && acts * 2 < before) why.add("deux fois moins de travail que la semaine d'avant");
        if (troubles > 0) why.add(troubles + (troubles > 1 ? " soucis sans réponse" : " souci sans réponse"));
        if (state.equals("ENDING") && until != null) why.add("se termine le " + until);
        if (state.equals("GRACE")) why.add("terminé, bientôt en lecture seule");
        return why;
    }
}
