package tn.hydra.trial;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.period.MonthCompare;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * T189 (docs/modules/trial/spec.md TR1 to TR5) « L'essai »: does this chantier use HYDRA, and does the office answer? By chantier only: no name, no number by person, here or in the answer.
 */
@Service
public class TrialQuery {

    /** state: OK, WATCH, NONE (nothing to measure yet). limit: a part of a hundred; atMost: the limit is not to be passed. more: days, or reasons. */
    public record Measure(String code, long done, long total, Integer limit, boolean atMost, String state, List<String> more) {}

    /** One month compared with the Excel: payments written in both. */
    public record Twice(String month, long payments, BigDecimal hydra, BigDecimal excel, boolean same) {}

    /** T197 (TR13): by which door the messages of the chantier came. A count, never a mark: no limit, no state, no name. */
    public record Doors(long said, long whatsapp, long calls) {}

    public record Page(LocalDate from, LocalDate to, List<Measure> measures, Doors doors, List<Twice> twice, TrialSettings.Limits limits) {}

    private record Count(long done, long total) {}

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final int MAX_DAYS = 186, SHOWN = 6;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final TrialSettings settings;
    private final MonthCompare months;

    public TrialQuery(JdbcTemplate jdbc, AppUserRepository users, TrialSettings settings, MonthCompare months) {
        this.jdbc = jdbc;
        this.users = users;
        this.settings = settings;
        this.months = months;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth, UUID project, LocalDate from, LocalDate to) {
        AppUser me = gerant(auth);
        List<LocalDate> born = jdbc.query("select (created_at at time zone 'Africa/Tunis')::date from project where id = ? and org_id = ?", (rs, i) -> rs.getObject(1, LocalDate.class), project, me.getOrgId());
        if (born.isEmpty()) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        LocalDate today = LocalDate.now(TUNIS);
        if (from == null || to == null || to.isBefore(from) || from.isAfter(today) || ChronoUnit.DAYS.between(from, to) > MAX_DAYS) {
            throw new BadRequestException("TRIAL_DATES", "Choisissez deux dates dans l'ordre, six mois au plus.");
        }
        TrialSettings.Limits l = settings.limits(me.getOrgId());
        LocalDate start = from.isBefore(born.getFirst()) ? born.getFirst() : from;
        List<Measure> all = new ArrayList<>();
        all.add(days(project, start, to.isAfter(today) ? today : to, today, l.daysMin()));
        String since = from.toString(), until = to.plusDays(1).toString();
        all.add(atLeast("HEARD", count("""
                select count(*) filter (where heard <= late), count(*) filter (where heard is not null or late < now())
                  from (select coalesce(m.heard_at, m.ended_at) as heard, m.created_at + make_interval(hours => case when m.urgent then coalesce(s.urgent_hours, 4) else coalesce(s.usual_hours, 24) end) as late
                          from site_message m left join voice_setting s on s.org_id = m.org_id and s.project_id is null
                         where m.project_id = ? and m.source <> 'CALL' and m.created_at >= (?::timestamp at time zone 'Africa/Tunis') and m.created_at < (?::timestamp at time zone 'Africa/Tunis')) x
                """, project, since, until), l.heardMin()));
        all.add(atLeast("ANSWERED", count("""
                select count(*) filter (where answered <= last), count(*) filter (where answered is not null or last < (now() at time zone 'Africa/Tunis')::date)
                  from (select (least(r.accepted_at, r.ended_at, (select min(a.created_at) from site_request_act a where a.request_id = r.id)) at time zone 'Africa/Tunis')::date as answered, hydra_next_work_day(r.created_at) as last
                          from site_request r where r.project_id = ? and r.status <> 'CANCELLED' and r.created_at >= (?::timestamp at time zone 'Africa/Tunis') and r.created_at < (?::timestamp at time zone 'Africa/Tunis')) x
                """, project, since, until), l.answeredMin()));
        all.add(atLeast("DECIDED", count("""
                select count(*) filter (where decided <= last), count(*) filter (where decided is not null or last < (now() at time zone 'Africa/Tunis')::date)
                  from (select (e.decided_at at time zone 'Africa/Tunis')::date as decided, hydra_next_work_day(e.received_at) as last
                          from site_entry e where e.project_id = ? and e.received_at >= (?::timestamp at time zone 'Africa/Tunis') and e.received_at < (?::timestamp at time zone 'Africa/Tunis')) x
                """, project, since, until), l.decidedMin()));
        all.add(refused(project, since, until, l.refusedMax()));
        long open = jdbc.queryForObject("select count(*) from trouble where org_id = ? and done_at is null", Long.class, me.getOrgId());
        all.add(new Measure("TROUBLE", open, open, 0, true, open == 0 ? "OK" : "WATCH", List.of()));
        return new Page(from, to, all, doors(project, since, until), twice(auth, project, from, to), l);
    }

    private Doors doors(UUID project, String since, String until) {
        return jdbc.queryForObject("""
                select count(*) filter (where source = 'SAID'), count(*) filter (where source = 'WHATSAPP'), count(*) filter (where source = 'CALL') from site_message
                 where project_id = ? and created_at >= (?::timestamp at time zone 'Africa/Tunis') and created_at < (?::timestamp at time zone 'Africa/Tunis')
                """, (rs, i) -> new Doors(rs.getLong(1), rs.getLong(2), rs.getLong(3)), project, since, until);
    }

    /** Sunday off; today counts from its first entry. The days without anything are named, so that somebody asks why on the chantier. */
    private Measure days(UUID project, LocalDate from, LocalDate to, LocalDate today, int limit) {
        List<LocalDate> empty = new ArrayList<>();
        Count c = jdbc.query("""
                with used as (
                  select day from site_day where project_id = ?
                  union select (captured_at at time zone 'Africa/Tunis')::date from site_entry where project_id = ?
                  union select (said_at at time zone 'Africa/Tunis')::date from site_message where project_id = ?
                  union select (captured_at at time zone 'Africa/Tunis')::date from site_request where project_id = ?
                  union select (created_at at time zone 'Africa/Tunis')::date from bon_livraison where project_id = ?)
                select d::date, exists (select 1 from used u where u.day = d::date) from generate_series(?::date, ?::date, interval '1 day') d where extract(isodow from d) <> 7 order by 1
                """, rs -> {
            long done = 0, total = 0;
            while (rs.next()) {
                LocalDate day = rs.getObject(1, LocalDate.class);
                boolean used = rs.getBoolean(2);
                if (!used && day.equals(today)) continue;
                total++;
                if (used) done++;
                else empty.add(day);
            }
            return new Count(done, total);
        }, project, project, project, project, project, from.toString(), to.toString());
        List<String> more = new ArrayList<>(empty.stream().limit(SHOWN).map(DAY::format).toList());
        if (empty.size() > SHOWN) more.add("et " + (empty.size() - SHOWN) + " autres");
        Measure m = atLeast("DAYS", Objects.requireNonNull(c), limit);
        return new Measure(m.code(), m.done(), m.total(), m.limit(), false, m.state(), more);
    }

    /** The reasons of the list only: a reason written by hand may hold a name. */
    private Measure refused(UUID project, String since, String until, int limit) {
        String from = " from site_entry e where e.project_id = ? and e.decided_at is not null and e.received_at >= (?::timestamp at time zone 'Africa/Tunis') and e.received_at < (?::timestamp at time zone 'Africa/Tunis')";
        Count c = count("select count(*) filter (where e.status = 'REFUSED'), count(*)" + from, project, since, until);
        List<String> why = jdbc.query("select case when e.refuse_code is null then 'Autre raison' else split_part(e.refuse_reason, ' : ', 1) end as why, count(*)" + from + " and e.status = 'REFUSED' group by 1 order by 2 desc, 1 limit 3",
                (rs, i) -> rs.getString(1) + " (" + rs.getLong(2) + ")", project, since, until);
        String state = c.total() == 0 ? "NONE" : c.done() * 100 <= c.total() * limit ? "OK" : "WATCH";
        return new Measure("REFUSED", c.done(), c.total(), limit, true, state, why);
    }

    /** TR3: only the months somebody compared with the Excel: before that, nobody knows if the Excel goes on. */
    private List<Twice> twice(Authentication auth, UUID project, LocalDate from, LocalDate to) {
        List<Twice> all = new ArrayList<>();
        for (YearMonth m = YearMonth.from(from); !m.isAfter(YearMonth.from(to)); m = m.plusMonths(1)) {
            LocalDate first = m.atDay(1);
            for (MonthCompare.Line line : months.page(auth, m.toString()).lines()) {
                if (!"SITE_OUT".equals(line.kind()) || !project.equals(line.refId()) || line.excel() == null) continue;
                all.add(new Twice(m.toString(), months.payments(auth, project, first), line.hydra(), line.excel(), line.gap().signum() == 0));
            }
        }
        return all;
    }

    private Count count(String sql, Object... args) { return jdbc.queryForObject(sql, (rs, i) -> new Count(rs.getLong(1), rs.getLong(2)), args); }

    private static Measure atLeast(String code, Count c, int limit) {
        return new Measure(code, c.done(), c.total(), limit, false, c.total() == 0 ? "NONE" : c.done() * 100 >= c.total() * limit ? "OK" : "WATCH", List.of());
    }

    AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    AppUser gerant(Authentication auth) {
        AppUser me = me(auth);
        if (!TroubleService.owner(me)) throw new AccessDeniedException("Page réservée au gérant.");
        return me;
    }
}
