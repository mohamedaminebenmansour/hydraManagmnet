package tn.hydra.cash.dashboard;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.NotedEntry;
import tn.hydra.market.MarketPosition.Position;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Array;
import java.sql.Date;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T72 (docs/modules/project/page-du-chantier.md, PC1 to PC5): where a chantier is, and what is wrong on it. Each part needs its own right on this chantier; a part
 * the person may not read is absent, and its code is not in `looked`, so the page never says « no problem » about something it did not read.
 */
@Service
public class SiteStateQuery {

    /**
     * timePercent, daysLate: from the planned dates; null and 0 without them, or on a closed chantier. worksPercent: works of the issued décomptes over the market, HT
     * with HT. articles, started: those of the active bordereau with a quantity, and those with an accepted quantity. lastWork: the last accepted day of work.
     */
    public record Progress(LocalDate start, LocalDate end, Integer timePercent, long daysLate, Integer worksPercent, LocalDate worksAsOf,
                           Integer articles, Integer started, LocalDate lastWork) {}

    /** code: DELAY, MONEY, OVER, TICKETS, ENTRIES. since: the oldest one. names: three at most, the worst first. */
    public record Problem(String code, long count, long late, LocalDate since, List<String> names) {}

    public record State(Progress progress, List<Problem> problems, List<String> looked) {}

    private record Dates(LocalDate start, LocalDate end, boolean open) {}

    private record Works(int articles, int started, LocalDate last, long over, List<String> names) {}

    private static final int NAMES = 3;

    private final JdbcTemplate jdbc;

    public SiteStateQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The caller has checked that this person sees the chantier. position: null without MARKET_READ or without a market. */
    @Transactional(readOnly = true)
    public State read(Authentication auth, AppUser me, UUID project, LocalDate today, Position position, boolean seesMoney, boolean paidTooMuch) {
        List<Problem> problems = new ArrayList<>();
        List<String> looked = new ArrayList<>();
        Dates d = jdbc.queryForObject("select start_date, end_date, status = 'ACTIF' from project where id = ? and org_id = ?",
                (rs, i) -> new Dates(day(rs.getDate(1)), day(rs.getDate(2)), rs.getBoolean(3)), project, me.getOrgId());
        long late = d.open() && d.end() != null && today.isAfter(d.end()) ? ChronoUnit.DAYS.between(d.end(), today) : 0;
        if (d.end() != null) {
            looked.add("DELAY");
            if (late > 0) problems.add(new Problem("DELAY", late, late, d.end(), List.of()));
        }
        if (seesMoney) {
            looked.add("MONEY");
            if (paidTooMuch) problems.add(new Problem("MONEY", 1, 0, null, List.of()));
        }
        boolean checks = sees(auth, me, project, "FIELD_CHECK");
        Works works = checks || sees(auth, me, project, "MARKET_READ") ? works(me, project) : null;
        if (works != null && works.articles() > 0) {
            looked.add("OVER");
            if (works.over() > 0) problems.add(new Problem("OVER", works.over(), 0, null, works.names()));
        }
        if (sees(auth, me, project, "TICKET_READ")) {
            looked.add("TICKETS");
            add(problems, tickets(me, project, today));
        }
        if (checks) {
            looked.add("ENTRIES");
            add(problems, entries(me, project));
        }
        Integer done = position == null || position.asOf() == null || position.marketHt() == null || position.marketHt().signum() <= 0 ? null
                : percent(position.worksHt(), position.marketHt());
        return new State(new Progress(d.start(), d.end(), d.open() ? time(d.start(), d.end(), today) : null, late, done, done == null ? null : position.asOf(),
                works == null || works.articles() == 0 ? null : works.articles(), works == null || works.articles() == 0 ? null : works.started(),
                works == null ? null : works.last()), problems, looked);
    }

    /** PC3: the accepted quantities (« site_work_done ») against the quantities of the active bordereau, one line per article key. */
    private Works works(AppUser me, UUID project) {
        return jdbc.queryForObject("""
                with done as (select article_key, sum(done_quantity) as q from site_work_done where org_id = ? and project_id = ? group by article_key),
                art as (select b.article_key, min(b.article_label) as label, min(b.unit) as unit, sum(b.quantity) as market, coalesce(min(d.q), 0) as q
                          from bordereau_article b left join done d on d.article_key = b.article_key
                         where b.org_id = ? and b.project_id = ? group by b.article_key having sum(b.quantity) > 0)
                select count(*), count(*) filter (where q > 0), count(*) filter (where q > market),
                       (select max((captured_at at time zone 'Africa/Tunis')::date) from site_work_done where org_id = ? and project_id = ?),
                       array(select label from art where q > market order by q / market desc, label limit ?) from art
                """, (rs, i) -> new Works(rs.getInt(1), rs.getInt(2), day(rs.getDate(4)), rs.getLong(3), names(rs.getArray(5))),
                me.getOrgId(), project, me.getOrgId(), project, me.getOrgId(), project, NAMES);
    }

    /** PC4: problems and reserves that nobody has closed. The late ones first. */
    private Problem tickets(AppUser me, UUID project, LocalDate today) {
        String open = " from ticket t where t.org_id = ? and t.project_id = ? and t.type in ('PROBLEME', 'RESERVE') and t.status not in ('CLOSED', 'CANCELLED')";
        return jdbc.queryForObject("select count(*), count(*) filter (where t.due_at < ?), min((t.created_at at time zone 'Africa/Tunis')::date), array(select t.title" + open
                        + " order by t.due_at nulls last, t.created_at limit ?)" + open,
                (rs, i) -> new Problem("TICKETS", rs.getLong(1), rs.getLong(2), day(rs.getDate(3)), names(rs.getArray(4))),
                Date.valueOf(today), me.getOrgId(), project, NAMES, me.getOrgId(), project);
    }

    private Problem entries(AppUser me, UUID project) {
        return jdbc.queryForObject("""
                select count(*), min((received_at at time zone 'Africa/Tunis')::date) from site_entry e where e.org_id = ? and e.project_id = ? and """ + NotedEntry.waits("e") + """
                """, (rs, i) -> new Problem("ENTRIES", rs.getLong(1), 0, day(rs.getDate(2)), List.of()), me.getOrgId(), project);
    }

    /** The permission AND the chantier: being a member is not enough, « hydra_sees_project » alone does not read the permission of a member. */
    private boolean sees(Authentication auth, AppUser me, UUID project, String permission) {
        return CompanyDashboardQuery.can(auth, permission)
                && Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, ?)", Boolean.class, project, me.getId(), permission));
    }

    /** 0 before the first day, 100 from the last one. */
    static Integer time(LocalDate start, LocalDate end, LocalDate today) {
        if (start == null || end == null || !end.isAfter(start)) return null;
        long all = ChronoUnit.DAYS.between(start, end), gone = Math.clamp(ChronoUnit.DAYS.between(start, today), 0, all);
        return percent(BigDecimal.valueOf(gone), BigDecimal.valueOf(all));
    }

    private static Integer percent(BigDecimal part, BigDecimal all) {
        return part.multiply(BigDecimal.valueOf(100)).divide(all, 0, RoundingMode.HALF_UP).intValue();
    }

    private static void add(List<Problem> problems, Problem p) {
        if (p.count() > 0) problems.add(p);
    }

    private static LocalDate day(Date d) { return d == null ? null : d.toLocalDate(); }

    private static List<String> names(Array a) throws java.sql.SQLException { return List.of((String[]) a.getArray()); }
}
