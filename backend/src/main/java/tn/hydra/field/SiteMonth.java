package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.NotedEntry;
import tn.hydra.common.PhotoProof;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T245, T376 (docs/modules/field/rapport-du-mois.md): one day or one month of one chantier on one page to print: what was made, with whom, what stopped it, the tests, the photos.
 * It reads what the site already sent. No amount; nothing about one person. The total of an article is the sum of its days: there is no second calculation.
 */
@Service
public class SiteMonth {

    /** month: accepted in this period (a day, a month); since: accepted since the first day, this period in it; planned: of the bordereau, null = not in it. number: its number in the bordereau. */
    public record Work(String article, String unit, BigDecimal month, BigDecimal since, BigDecimal planned, String number) {}

    /** One quantity accepted or, apart, one that waits. where: said by the place, null = nobody said it. */
    public record Piece(UUID entryId, LocalDate day, String number, String article, String unit, BigDecimal quantity, String where) {
        public Piece at(String words) { return new Piece(entryId, day, number, article, unit, quantity, words); }
    }

    /** Who said that the day is finished (T374), and when. */
    public record Closed(LocalDate day, String by, String at) {}

    public record Hours(String kind, String name, BigDecimal hours) {}

    /** days: only those of this period. */
    public record Stop(String cause, LocalDate from, LocalDate to, String place, int days) {}

    public record Test(String name, String article, LocalDate day, boolean conform) {}

    public record Material(String item, String unit, BigDecimal quantity) {}

    public record Photo(String url, String title, LocalDate day, String proof) {}

    /** waiting: quantities sent and not accepted yet, so not counted. tests, materials: null = this person does not see them. */
    public record Page(String company, UUID projectId, String project, String client, String month, List<Work> works, long waiting, int sheets, BigDecimal peopleHours, BigDecimal machineHours, List<Hours> hours,
                       List<Stop> stops, int daysStopped, List<Test> tests, List<Material> materials, List<Photo> photos,
                       String kind, LocalDate from, LocalDate to, List<Piece> pieces, List<Piece> waits, List<Closed> closed) {

        public Page placed(Map<UUID, String> words) {
            return new Page(company, projectId, project, client, month, works, waiting, sheets, peopleHours, machineHours, hours, stops, daysStopped, tests, materials, photos, kind, from, to,
                    pieces.stream().map(p -> p.at(words.get(p.entryId()))).toList(), waits.stream().map(p -> p.at(words.get(p.entryId()))).toList(), closed);
        }
    }

    private static final Set<String> TESTS = Set.of("MARKET_READ", "MARKET_WRITE", "FIELD_CHECK", "QUALITY_WRITE");
    /** Enough for two sheets of paper; the page of each day has them all. */
    private static final int PHOTOS = 12;
    /** One day shows all its photos. */
    private static final int OF_ONE_DAY = 40;
    private static final String DAY = "(e.captured_at at time zone 'Africa/Tunis')::date ";
    private static final String LIVE = " and e.kind = 'WORK' and not exists (select 1 from site_entry c where c.corrects_id = e.id and c.status <> 'REFUSED') and not e.cancels ";

    /** What was said in metres, pieces, m³… with the words and the number of the bordereau in use. */
    private static final String SAID = """
            with said as (
              select e.id, e.status, e.captured_at, l.article_no as number, coalesce(l.designation, e.article_label, 'Travaux sans article') as article, lower(trim(coalesce(e.done_uom, e.uom))) as key, coalesce(e.done_uom, e.uom) as unit,
                     coalesce(e.done_quantity, e.quantity) as quantity,
            """ + DAY + """
                     as day, l.quantity as planned, coalesce(l.sort_order, 1000000) as place
                from site_entry e
                left join lateral (select b.designation, b.quantity, b.sort_order, nullif(trim(b.article_no), '') as article_no from bordereau_line b join bordereau_version v on v.id = b.version_id and v.status = 'ACTIVE'
                                    where b.org_id = e.org_id and b.article_id = coalesce(e.article_id, e.asked_article_id) order by b.id limit 1) l on true
               where e.org_id = ? and e.project_id = ? and (e.status = 'ACCEPTED' or """ + NotedEntry.waits("e") + """
                       )
            """ + LIVE + " and " + DAY + " <= ?) ";

    private final JdbcTemplate jdbc;

    public SiteMonth(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public Page read(Authentication auth, AppUser me, UUID projectId, ReportPeriod period) {
        UUID org = me.getOrgId();
        Date from = Date.valueOf(period.from()), to = Date.valueOf(period.to());
        record Head(String company, String project, String client) {}
        Head h = jdbc.query("""
                select coalesce((select raison_sociale from company_profile where org_id = p.org_id), o.name), p.name, p.client_name from project p join organization o on o.id = p.org_id
                 where p.id = ? and p.org_id = ? and hydra_sees_project(p.id, ?, 'SITE_DAY_READ')
                """, (rs, i) -> new Head(rs.getString(1), rs.getString(2), rs.getString(3)), projectId, org, me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable."));
        List<Said> said = jdbc.query(SAID + "select id, status, day, number, article, key, unit, quantity, planned, place from said where day >= ? order by day, place, captured_at, id", (rs, i) -> new Said(rs.getObject(1, UUID.class),
                "ACCEPTED".equals(rs.getString(2)), rs.getDate(3).toLocalDate(), new Key(rs.getString(4), rs.getString(5), rs.getString(6)), rs.getString(7), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getInt(10)), org, projectId, to, from);
        Map<Key, BigDecimal> before = new HashMap<>();
        jdbc.query(SAID + "select number, article, key, sum(quantity) from said where status = 'ACCEPTED' and quantity is not null and day < ? group by number, article, key",
                rs -> { before.put(new Key(rs.getString(1), rs.getString(2), rs.getString(3)), rs.getBigDecimal(4)); }, org, projectId, to, from);
        List<Said> counted = said.stream().filter(x -> x.accepted() && x.quantity() != null).toList();
        List<Work> works = counted.stream().collect(Collectors.groupingBy(Said::key)).values().stream().sorted(Comparator.comparing((List<Said> all) -> all.getFirst().place()).thenComparing(all -> all.getFirst().key().article()))
                .map(all -> work(all, before.getOrDefault(all.getFirst().key(), BigDecimal.ZERO))).filter(w -> w.month().signum() != 0).toList();
        List<Piece> waits = said.stream().filter(x -> !x.accepted()).map(Said::piece).toList();
        List<Hours> hours = jdbc.query("""
                select r.kind, r.name || case when l.contract_id is not null then ' (sous-traitant)' else '' end, sum(l.quantity * l.hours)
                  from site_day d join site_day_line l on l.day_id = d.id join site_resource r on r.id = l.resource_id
                 where d.org_id = ? and d.project_id = ? and d.day between ? and ? group by 1, 2 having sum(l.quantity * l.hours) > 0 order by 1 desc, 3 desc, 2
                """, (rs, i) -> new Hours(rs.getString(1), rs.getString(2), rs.getBigDecimal(3)), org, projectId, from, to);
        Integer sheets = jdbc.queryForObject("select count(distinct day) from site_day where org_id = ? and project_id = ? and day between ? and ?", Integer.class, org, projectId, from, to);
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Africa/Tunis"));
        Date end = today.isBefore(period.to()) ? Date.valueOf(today) : to;                      // a stop still open is not counted for the days to come
        List<Stop> stops = jdbc.query("""
                select c.label, s.started_on, s.ended_on, s.place, greatest(least(coalesce(s.ended_on, ?::date), ?::date) - greatest(s.started_on, ?::date) + 1, 0)
                  from mkt_stop s join mkt_stop_cause c on c.id = s.cause_id
                 where s.org_id = ? and s.project_id = ? and s.cancelled_at is null and s.started_on <= ? and (s.ended_on is null or s.ended_on >= ?) order by s.started_on, s.id
                """, (rs, i) -> new Stop(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getDate(3) == null ? null : rs.getDate(3).toLocalDate(), rs.getString(4), rs.getInt(5)), end, end, from, org, projectId, to, from);
        // Two causes on the same day are one day lost.
        Integer lost = jdbc.queryForObject("""
                select count(*) from generate_series(?::date, ?::date, interval '1 day') g(day)
                 where exists (select 1 from mkt_stop s where s.org_id = ? and s.project_id = ? and s.cancelled_at is null and s.started_on <= g.day and (s.ended_on is null or s.ended_on >= g.day))
                """, Integer.class, from, end, org, projectId);
        List<Test> tests = TESTS.stream().noneMatch(p -> has(auth, p)) ? null : jdbc.query("""
                select i.label, coalesce((select b.designation from bordereau_line b where b.org_id = q.org_id and b.article_id = q.article_id order by b.created_at desc limit 1), ''), q.tested_on, q.conform
                  from quality_test q join company_list_item i on i.id = q.test_id
                 where q.org_id = ? and q.project_id = ? and q.cancelled_at is null and q.tested_on between ? and ? order by q.tested_on, i.label, q.id
                """, (rs, i) -> new Test(rs.getString(1), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getBoolean(4)), org, projectId, from, to);
        List<Material> materials = !has(auth, "STOCK_VIEW") && !has(auth, "FIELD_CHECK") ? null : jdbc.query("""
                select i.name, min(l.uom), sum(l.qty_received) from bon_livraison b join bon_livraison_line l on l.bon_livraison_id = b.id join stock_item i on i.id = l.item_id
                 where b.org_id = ? and b.project_id = ? and b.status = 'POSTED' and coalesce(b.delivered_on, (b.received_at at time zone 'Africa/Tunis')::date) between ? and ?
                 group by i.id, i.name, lower(trim(l.uom)) order by i.name
                """, (rs, i) -> new Material(rs.getString(1), rs.getString(2), rs.getBigDecimal(3)), org, projectId, from, to);
        List<Photo> photos = jdbc.query("""
                select * from (
                  select m.id, coalesce(e.article_label, e.note, '') as title,""" + PhotoProof.entry("e", "m") + ", " + DAY + """
                         as day, row_number() over (partition by e.id order by m.created_at, m.id) as nth, row_number() over (partition by""" + " " + DAY + """
                         order by e.captured_at, m.created_at, m.id) as of_day
                    from site_entry e join site_media m on m.entry_id = e.id join document_revision r on r.document_id = m.document_id and r.mime_type like 'image/%'
                   where e.org_id = ? and e.project_id = ? and e.status = 'ACCEPTED'
                """ + LIVE + " and " + DAY + " between ? and ?) x where nth = 1 or ? order by of_day, day desc limit ?",
                (rs, i) -> new Photo("/api/site-days/photos/" + rs.getObject(1, UUID.class), rs.getString(2), rs.getDate("day").toLocalDate(), PhotoProof.of(rs)), org, projectId, from, to, period.oneDay(), period.oneDay() ? OF_ONE_DAY : PHOTOS);
        List<Closed> closed = jdbc.query("""
                select distinct on (c.day) c.day, a.full_name, to_char(c.closed_at at time zone 'Africa/Tunis', 'HH24:MI') from site_day_close c join app_user a on a.id = c.closed_by
                 where c.org_id = ? and c.project_id = ? and c.day between ? and ? order by c.day, c.closed_at
                """, (rs, i) -> new Closed(rs.getDate(1).toLocalDate(), rs.getString(2), rs.getString(3)), org, projectId, from, to);
        return new Page(h.company(), projectId, h.project(), h.client(), period.month(), works, waits.size(), sheets == null ? 0 : sheets, sum(hours, "PEOPLE"), sum(hours, "MACHINE"), hours, stops, lost == null ? 0 : lost, tests, materials,
                photos.stream().sorted(Comparator.comparing(Photo::day)).toList(), period.kind(), period.from(), period.to(),
                counted.stream().map(Said::piece).toList(), waits, closed);
    }

    private record Key(String number, String article, String unit) {}

    private record Said(UUID id, boolean accepted, LocalDate day, Key key, String unit, BigDecimal quantity, BigDecimal planned, int place) {
        Piece piece() { return new Piece(id, day, key.number(), key.article(), unit, quantity, null); }
    }

    private static Work work(List<Said> all, BigDecimal before) {
        Said first = all.getFirst();
        BigDecimal now = all.stream().map(Said::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Work(first.key().article(), first.unit(), now, before.add(now), first.planned(), first.key().number());
    }

    private static BigDecimal sum(List<Hours> hours, String kind) { return hours.stream().filter(x -> x.kind().equals(kind)).map(Hours::hours).reduce(BigDecimal.ZERO, BigDecimal::add); }

    private static boolean has(Authentication auth, String perm) { return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("PERM_" + perm)); }
}
