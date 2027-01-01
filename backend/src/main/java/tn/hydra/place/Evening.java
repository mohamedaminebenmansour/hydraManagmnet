package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.field.OtherTeams;
import tn.hydra.field.plan.WeekBlocks;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T249, T257, T258 (docs/modules/place/ce-soir.md): the report of the day, all chantiers on one page, written by nobody: HYDRA reads what the day already left. A chantier that said nothing is said too.
 * No amount. Each line only for who sees it on its own page.
 */
@Service
public class Evening {

    /** exact: written with a quantity. Not exact: seen on a photo or on the line, « environ ». */
    public record Work(String what, BigDecimal quantity, String unit, boolean exact) {}

    /** kind: MACHINE, STOP, REQUEST, DELIVERY, STOCK, PROBLEM, HOLE, SPECIAL, ROCK. days: since how many days it waits; for STOCK and SPECIAL, how many are left. */
    public record Alert(String kind, UUID id, String what, Integer days, boolean late) {}

    /** Somebody of the chantier waits for an answer or for a thing. turn: DECIDE = nobody answered; SERVE = said yes, not brought yet. */
    public record Waiting(UUID id, String who, String what, LocalDate asked, LocalDate answered, LocalDate needed, String turn, int days) {}

    /** lat, lng null: nobody said where the chantier is. lastNews null: never. alerts: three at most, more = how many others. people, hours: ours; teams: the subcontractors, one by one (T353). voices null = this person does not listen to this chantier. */
    public record Site(UUID projectId, String name, boolean news, Instant lastNews, boolean sheet, BigDecimal people, BigDecimal hours, List<OtherTeams.Team> teams, List<Work> works, int photos, List<String> deliveries, Integer voices, List<Alert> alerts,
                       int more, List<Waiting> waiting, BigDecimal lat, BigDecimal lng, Closed closed) {}

    /** T374: who said « fin de journée » last. */
    public record Closed(String by, Instant at) {}

    /** silent: chantiers without any news on that day. */
    public record Report(LocalDate day, boolean today, int total, int silent, boolean background, List<Site> sites) {}

    static final int ALERTS = 3, WORKS = 6, WAITING = 5;

    private record One<T>(UUID site, T value) {}

    private record Crew(boolean sheet, BigDecimal people, BigDecimal hours) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final WeekBlocks blocks;
    private final StockDays stock;
    private final SiteMap map;
    private final LineAlerts lines;
    private final OtherTeams teams;

    public Evening(JdbcTemplate jdbc, PlaceAccess access, WeekBlocks blocks, StockDays stock, SiteMap map, LineAlerts lines, OtherTeams teams) {
        this.jdbc = jdbc;
        this.access = access;
        this.blocks = blocks;
        this.stock = stock;
        this.map = map;
        this.lines = lines;
        this.teams = teams;
    }

    @Transactional(readOnly = true)
    public Report read(AppUser me, LocalDate asked) {
        LocalDate today = PlaceAccess.today(), day = PlaceAccess.day(asked);
        boolean now = day.equals(today);
        List<PlaceAccess.Choice> sites = access.sites(me);
        UUID org = me.getOrgId(), who = me.getId();
        Map<UUID, Instant> last = one("""
                select p.id, greatest((select max(greatest(d.created_at, d.updated_at)) from site_day d where d.org_id = p.org_id and d.project_id = p.id),
                         (select max(e.captured_at) from site_entry e where e.org_id = p.org_id and e.project_id = p.id and e.kind not in ('PAPER', 'CASH') and e.status <> 'REFUSED'),
                         (select max(m.said_at) from site_message m where m.org_id = p.org_id and m.project_id = p.id), (select max(l.created_at) from lin_seen l where l.org_id = p.org_id and l.project_id = p.id and l.cancelled_at is null),
                         (select max(c.created_at) from pce_step c join pce_piece i on i.id = c.piece_id join pce_plan n on n.id = i.plan_id where n.org_id = p.org_id and n.project_id = p.id and c.cancelled_at is null)) as at
                  from project p where p.org_id = ? and p.status = 'ACTIF' and hydra_sees_project(p.id, ?, 'SITE_DAY_READ')
                """, (rs, i) -> rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant(), org, who);
        Map<UUID, Crew> crews = one("""
                select d.project_id, coalesce(sum(l.quantity) filter (where l.hours > 0 and r.kind = 'PEOPLE' and l.contract_id is null), 0),
                       coalesce(sum(l.quantity * l.hours) filter (where r.kind = 'PEOPLE' and l.contract_id is null), 0)
                  from site_day d left join site_day_line l on l.day_id = d.id left join site_resource r on r.id = l.resource_id where d.org_id = ? and d.day = ? group by d.project_id
                """, (rs, i) -> new Crew(true, rs.getBigDecimal(2), rs.getBigDecimal(3)), org, Date.valueOf(day));
        Map<UUID, List<OtherTeams.Team>> his = teams.on(org, day);
        Map<UUID, List<Work>> works = works(org, day);
        Map<UUID, Integer> photos = one("""
                select e.project_id, count(*) from site_media m join site_entry e on e.id = m.entry_id where e.org_id = ? and e.kind = 'WORK' and e.status <> 'REFUSED' and m.kind = 'PHOTO'
                   and (e.captured_at at time zone 'Africa/Tunis')::date = ? group by e.project_id
                """, (rs, i) -> rs.getInt(2), org, Date.valueOf(day));
        Map<UUID, List<String>> deliveries = many("""
                select b.project_id, i.name || ' (' || trim(to_char(sum(l.qty_received), 'FM999999990.999'), '.') || ' ' || l.uom || ')' from bon_livraison b join bon_livraison_line l on l.bon_livraison_id = b.id join stock_item i on i.id = l.item_id
                 where b.org_id = ? and b.status = 'POSTED' and b.project_id is not null and coalesce(b.delivered_on, (b.received_at at time zone 'Africa/Tunis')::date) = ? and hydra_has_permission(?, 'STOCK_VIEW') and hydra_sees_project(b.project_id, ?, 'STOCK_VIEW')
                 group by b.project_id, i.name, l.uom order by i.name
                """, (rs, i) -> rs.getString(2), org, Date.valueOf(day), who, who);
        Map<UUID, Integer> voices = one("select m.project_id, count(*) filter (where m.status = 'OPEN' and m.sender_id is distinct from ?) from site_message m where m.org_id = ? and hydra_sees_message(m.id, ?) group by m.project_id",
                (rs, i) -> rs.getInt(2), who, org, who);
        Map<UUID, List<Waiting>> waiting = now ? waiting(me, today) : Map.of();
        Map<UUID, Closed> closed = one("""
                select distinct on (c.project_id) c.project_id, coalesce(u.full_name, u.email), c.closed_at from site_day_close c join app_user u on u.id = c.closed_by
                 where c.org_id = ? and c.day = ? order by c.project_id, c.closed_at desc
                """, (rs, i) -> new Closed(rs.getString(2), rs.getTimestamp(3).toInstant()), org, Date.valueOf(day));
        SiteMap.Setting set = map.setting(me);
        Map<UUID, List<StockDays.Left>> low = now ? stock.under(me, today, set.stockDays()) : Map.of();
        Map<UUID, List<Alert>> along = now ? lines.of(me, sites.stream().map(PlaceAccess.Choice::id).collect(Collectors.toSet()), today, set) : Map.of();
        Map<UUID, SiteMap.Position> places = one("select id, lat, lng from project where org_id = ? and lat is not null", (rs, i) -> new SiteMap.Position(rs.getBigDecimal(2), rs.getBigDecimal(3)), org);
        Map<UUID, List<Alert>> problems = now ? problems(me, today) : Map.of();
        List<Site> out = new ArrayList<>();
        for (PlaceAccess.Choice s : sites) {
            List<Alert> alerts = new ArrayList<>(problems.getOrDefault(s.id(), List.of()));
            if (now) {
                blocks.of(me, s.id(), today, today).stream().filter(b -> b.late() && !b.kind().equals("REQUEST")).map(b -> new Alert(b.kind(), b.id(), b.what(), b.since() == null ? null : days(b.since(), today), true)).forEach(alerts::add);
                low.getOrDefault(s.id(), List.of()).forEach(l -> alerts.add(new Alert("STOCK", l.itemId(), l.item(), l.left(), l.left() == 0)));
                alerts.addAll(along.getOrDefault(s.id(), List.of()));
            }
            alerts.sort(Comparator.comparingInt(Evening::rank));
            Crew c = crews.getOrDefault(s.id(), new Crew(false, BigDecimal.ZERO, BigDecimal.ZERO));
            List<Work> done = works.getOrDefault(s.id(), List.of());
            Instant at = last.get(s.id());
            SiteMap.Position where = places.getOrDefault(s.id(), new SiteMap.Position(null, null));
            int shots = photos.getOrDefault(s.id(), 0);
            boolean news = c.sheet() || !done.isEmpty() || shots > 0 || now && at != null && LocalDate.ofInstant(at, PlaceAccess.TUNIS).equals(day);
            out.add(new Site(s.id(), s.name(), news, at, c.sheet(), c.people(), c.hours(), his.getOrDefault(s.id(), List.of()), done.stream().limit(WORKS).toList(), shots, deliveries.getOrDefault(s.id(), List.of()), now ? voices.get(s.id()) : null,
                    alerts.stream().limit(ALERTS).toList(), Math.max(0, alerts.size() - ALERTS), waiting.getOrDefault(s.id(), List.of()), where.lat(), where.lng(), closed.get(s.id())));
        }
        out.sort(Comparator.comparing((Site s) -> s.alerts().isEmpty() && s.waiting().isEmpty()).thenComparing(Site::news).thenComparing(Site::name, String.CASE_INSENSITIVE_ORDER));
        return new Report(day, now, out.size(), (int) out.stream().filter(s -> !s.news()).count(), set.background(), out);
    }

    /** What a person must see first: what stops the work, then what is going to stop it. */
    private static int rank(Alert a) {
        return switch (a.kind()) { case "PROBLEM" -> 0; case "MACHINE" -> 1; case "STOP" -> 2; case "STOCK" -> a.late() ? 1 : 4; case "DELIVERY" -> 3; case "SPECIAL" -> a.late() ? 1 : 3; default -> 5; };
    }

    /** T374: the same words on the phone of the chantier, for « Fin de journée ». */
    public List<Work> worksOf(UUID org, UUID project, LocalDate day) { return works(org, day).getOrDefault(project, List.of()); }

    /** Exact quantities first, then what was only seen. Metres of a line: only what that day added. */
    private Map<UUID, List<Work>> works(UUID org, LocalDate day) {
        Map<UUID, List<Work>> out = many("""
                select e.project_id, l.label, sum(coalesce(e.done_quantity, e.quantity)), coalesce(e.done_uom, e.uom) from site_entry e
                  cross join lateral (select coalesce(e.article_label, (select b.article_label from bordereau_article b where b.org_id = e.org_id and b.project_id = e.project_id and b.article_key = e.asked_article_id::text limit 1)) as label) l
                 where e.org_id = ? and e.kind = 'WORK' and e.status <> 'REFUSED' and coalesce(e.done_quantity, e.quantity) is not null and l.label is not null and (e.captured_at at time zone 'Africa/Tunis')::date = ?
                   and not exists (select 1 from site_entry c where c.corrects_id = e.id and c.status <> 'REFUSED') and not e.cancels group by e.project_id, l.label, coalesce(e.done_uom, e.uom) order by count(*) desc, l.label
                """, (rs, i) -> new Work(rs.getString(2), rs.getBigDecimal(3), rs.getString(4), true), org, Date.valueOf(day));
        record Said(UUID line, String name, String step, LocalDate on, LineMath.Span span) {}
        Map<UUID, List<Said>> seen = many("""
                select s.project_id, s.line_id, l.name, s.step, s.seen_on, s.from_pk, s.to_pk from lin_seen s join lin_line l on l.id = s.line_id where s.org_id = ? and s.cancelled_at is null and s.implied_by is null and s.seen_on <= ? and s.id not in (select hydra_seen_away(?))
                   and exists (select 1 from lin_seen t where t.line_id = s.line_id and t.step = s.step and t.org_id = s.org_id and t.seen_on = ? and t.cancelled_at is null and t.implied_by is null) order by l.name, s.step
                """, (rs, i) -> new Said(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getDate(5).toLocalDate(), new LineMath.Span(rs.getDouble(6), rs.getDouble(7))), org, Date.valueOf(day), org, Date.valueOf(day));
        seen.forEach((site, said) -> said.stream().collect(Collectors.groupingBy(x -> x.name() + " — " + x.step(), java.util.LinkedHashMap::new, Collectors.toList())).forEach((what, all) -> {
            double added = LineMath.added(all.stream().filter(x -> x.on().isBefore(day)).map(Said::span).toList(), all.stream().filter(x -> x.on().equals(day)).map(Said::span).toList());
            if (added >= 1) out.computeIfAbsent(site, k -> new ArrayList<>()).add(new Work(what, BigDecimal.valueOf(Math.round(added)), "m", false));
        }));
        many("""
                select p.project_id, o.name || ' — ' || i.label, array_to_string(array_agg(s.step order by array_position(array['STEEL', 'FORM', 'POUR', 'DONE'], s.step)), ',') from pce_step s join pce_piece i on i.id = s.piece_id join pce_plan p on p.id = i.plan_id join ouvrage o on o.id = p.ouvrage_id
                 where s.org_id = ? and s.done_on = ? and s.cancelled_at is null and s.id not in (select hydra_step_away(?)) group by p.project_id, o.name, i.id, i.label, i.position order by o.name, i.position
                """, (rs, i) -> new Work(rs.getString(2) + " : " + java.util.Arrays.stream(rs.getString(3).split(",")).map(Pieces::word).collect(Collectors.joining(", ")), null, null, false), org, Date.valueOf(day), org)
                .forEach((site, list) -> out.computeIfAbsent(site, k -> new ArrayList<>()).addAll(list));
        return out;
    }

    /** CS6: facts with their days, for both sides: when it was asked, when it was answered, how long it waits. Never who is wrong. */
    private Map<UUID, List<Waiting>> waiting(AppUser me, LocalDate today) {
        Map<UUID, List<Waiting>> all = many("""
                select q.project_id, q.id, coalesce(y.name, u.full_name, u.email), q.what || coalesce(' : ' || trim(to_char(q.quantity, 'FM999999990.999'), '.') || coalesce(' ' || q.unit, ''), ''), (q.captured_at at time zone 'Africa/Tunis')::date,
                       (q.accepted_at at time zone 'Africa/Tunis')::date, q.needed_on, q.state from site_request_now q join app_user u on u.id = q.asked_by left join party y on y.id = q.party_id
                 where q.org_id = ? and q.state in ('DECIDE', 'SERVE') and hydra_sees_request(q.id, ?) and (q.waits_long or q.captured_at < now() - interval '1 day') order by q.captured_at
                """, (rs, i) -> {
            LocalDate asked = rs.getDate(5).toLocalDate();
            return new Waiting(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), asked, rs.getDate(6) == null ? null : rs.getDate(6).toLocalDate(), rs.getDate(7) == null ? null : rs.getDate(7).toLocalDate(), rs.getString(8),
                    days(asked, today));
        }, me.getOrgId(), me.getId());
        all.replaceAll((site, list) -> list.stream().limit(WAITING).toList());
        return all;
    }

    private Map<UUID, List<Alert>> problems(AppUser me, LocalDate today) {
        return many("""
                select t.project_id, t.id, t.title, (t.created_at at time zone 'Africa/Tunis')::date, t.due_at < ? from ticket t where t.org_id = ? and t.type = 'PROBLEME' and t.status not in ('RESOLVED', 'CLOSED', 'CANCELLED') and t.project_id is not null
                   and (t.priority = 'HIGH' or t.due_at < ?) and hydra_has_permission(?, 'TICKET_READ') and hydra_sees_project(t.project_id, ?, 'TICKET_READ') order by t.priority = 'HIGH' desc, t.created_at
                """, (rs, i) -> new Alert("PROBLEM", rs.getObject(2, UUID.class), rs.getString(3), days(rs.getDate(4).toLocalDate(), today), rs.getBoolean(5)), Date.valueOf(today), me.getOrgId(), Date.valueOf(today), me.getId(), me.getId());
    }

    private static int days(LocalDate from, LocalDate to) { return (int) Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(from, to)); }

    /** The first column is the chantier. */
    private <T> Map<UUID, List<T>> many(String sql, RowMapper<T> row, Object... args) {
        return jdbc.query(sql, (rs, i) -> new One<>(rs.getObject(1, UUID.class), row.mapRow(rs, i)), args).stream().collect(Collectors.groupingBy(One::site, java.util.HashMap::new, Collectors.mapping(One::value, Collectors.toCollection(ArrayList::new))));
    }

    private <T> Map<UUID, T> one(String sql, RowMapper<T> row, Object... args) {
        Map<UUID, T> out = new java.util.HashMap<>();
        jdbc.query(sql, (rs, i) -> new One<>(rs.getObject(1, UUID.class), row.mapRow(rs, i)), args).forEach(o -> { if (o.value() != null) out.put(o.site(), o.value()); });
        return out;
    }
}
