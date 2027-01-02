package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.common.NotedEntry;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.crew.CrewSheet;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * T59 (docs/modules/field/feuille-du-jour.md FJ1 to FJ9): the sheets of the day a person may read: those of the chantiers they see.
 * Hours and quantities only; the cost of an hour is never here.
 */
@Service
public class SiteDayQuery {

    static final Map<String, String> IDLE = Map.of("BREAKDOWN", "En panne", "WAITING", "En attente", "RAIN", "Pluie");

    public record Filter(UUID projectId, LocalDate from, LocalDate to, String q) {}

    /** named: made by the names of our people (T216), never typed.
     *  Hours of the line = quantity × hours. team null = our people or our machine; lentTo: ours, working for this subcontractor (FJ17). */
    public record Line(String kind, UUID resourceId, String name, BigDecimal quantity, BigDecimal hours, String idleReason, UUID articleId, String article,
                       BigDecimal fuel, UUID contractId, String team, UUID lentId, String lentTo, boolean named) {}

    /** A quantity said the same day on the same chantier, with its state in « Saisies de terrain ». */
    public record Work(UUID entryId, String article, BigDecimal quantity, String uom, String status) {}

    public record Row(UUID id, UUID projectId, String projectName, LocalDate day, String authorName, String note, int version, BigDecimal people,
                      BigDecimal peopleHours, BigDecimal machines, BigDecimal machineHours, long idle, String articles, boolean canChange,
                      UUID teamId, String teamName) {}

    public record Page(List<Row> items, long total, int page, int size, BigDecimal peopleHours, BigDecimal machineHours) {}

    public record Sheet(Row day, List<Line> lines, List<Work> works, List<SiteConditionService.Condition> conditions, List<CrewSheet.Worker> workers, SheetFuel.Said fuel) {}

    /** A subcontract of the chantier: the name only, never an amount. */
    public record Team(UUID id, String label) {}

    public record Resource(UUID id, String kind, String name) {}

    /** crew: the team this sheet is for, null = the whole chantier. crews: the teams this person may write for. written: the other sheets of that day.
     *  trades: ready words the company has not used yet (T162).
     *  lines: where a quantity may be, with what was already said that day (T360); empty = this chantier has no line.
     *  fuelFrom: the last answer of this chantier, proposed (T444).
     *  What the form needs: the sheet already written for this day, the one before (« Copier »), the names used, the articles, the subcontractors, the conditions. */
    public record Start(Sheet today, Sheet before, List<Resource> resources, List<SiteEntryQuery.Article> articles, List<Team> teams,
                        List<SiteConditionService.Condition> conditions, SiteTeams.Crew crew, List<SiteTeams.Crew> crews, List<String> written, List<String> trades, CrewSheet.Offer names, List<WorkStretches.Line> lines, String fuelFrom) {}

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery entries;
    private final SiteConditionService conditions;
    private final SiteTeams crews;
    private final CrewSheet names;
    private final WorkStretches stretches;
    private final SheetFuel fuel;

    public SiteDayQuery(JdbcTemplate jdbc, SiteEntryQuery entries, SiteConditionService conditions, SiteTeams crews, CrewSheet names, WorkStretches stretches, SheetFuel fuel) {
        this.fuel = fuel;
        this.stretches = stretches;
        this.names = names;
        this.crews = crews;
        this.conditions = conditions;
        this.jdbc = jdbc;
        this.entries = entries;
    }

    public Page list(AppUser me, Filter f, int page, int size) {
        int p = Math.max(page, 0), s = size <= 0 || size > 200 ? 50 : size;
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        List<Row> items = read(me, where + ORDER + " limit " + s + " offset " + (long) p * s, args);
        return jdbc.queryForObject("select count(*), coalesce(sum(x.people_hours), 0), coalesce(sum(x.machine_hours), 0)" + FROM + where,
                (rs, i) -> new Page(items, rs.getLong(1), p, s, rs.getBigDecimal(2), rs.getBigDecimal(3)), args.toArray());
    }

    public byte[] export(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        List<Object[]> rows = jdbc.query("select d.day, p.name, r.kind, r.name, l.quantity, l.hours, l.quantity * l.hours, l.idle_reason, " + ARTICLE + ", l.fuel_litres, " + TEAM + ", " + SAID + ", a.full_name, d.note, k.name, " + LENT + ", case when l.fuel_litres > 0 then d.fuel_from end"
                + FROM + " join site_day_line l on l.day_id = d.id join site_resource r on r.id = l.resource_id" + where + ORDER + ", l.position limit 20000",
                (rs, i) -> new Object[] {rs.getDate(1).toLocalDate(), rs.getString(2), "PEOPLE".equals(rs.getString(3)) ? "Personnes" : "Engin", rs.getString(4),
                        rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getString(8) == null ? null : IDLE.get(rs.getString(8)), rs.getString(9),
                        rs.getBigDecimal(10), rs.getString(11), rs.getString(12), rs.getString(13), rs.getString(14), rs.getString(15), rs.getString(16),
                        rs.getString(17) == null ? null : "STORE".equals(rs.getString(17)) ? "Notre dépôt" : "Station"}, args.toArray());
        return ExcelTable.write("Fiches du jour", new String[] {"Jour", "Chantier", "Type", "Métier ou engin", "Nombre", "Heures chacun", "Total heures",
                "Arrêt", "Article", "Gasoil (litres)", "Équipe d'un sous-traitant", "Conditions", "Écrite par", "Note", "Équipe", "Prêté à", "Gasoil pris à"}, rows);
    }

    public Sheet sheet(AppUser me, UUID id) {
        List<Object> args = new ArrayList<>();
        String where = where(me, new Filter(null, null, null, null), args) + " and d.id = ?";
        args.add(id);
        Row day = read(me, where, args).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("DAY_NOT_FOUND", "Fiche introuvable."));
        List<Line> lines = jdbc.query("select r.kind, r.id, r.name, l.quantity, l.hours, l.idle_reason, l.article_id, " + ARTICLE + ", l.fuel_litres, l.contract_id, " + TEAM + ", l.lent_contract_id, " + LENT + """
                  , l.named
                  from site_day_line l join site_resource r on r.id = l.resource_id where l.org_id = ? and l.day_id = ? order by l.position
                """, (rs, i) -> new Line(rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getString(6),
                rs.getObject(7, UUID.class), rs.getString(8), rs.getBigDecimal(9), rs.getObject(10, UUID.class), rs.getString(11), rs.getObject(12, UUID.class), rs.getString(13), rs.getBoolean(14)), me.getOrgId(), id);
        return new Sheet(day, lines, works(me, day.projectId(), day.day()), conditions.of(me.getOrgId(), id), names.of(me.getOrgId(), id), fuel.of(me.getOrgId(), id));
    }

    /** The quantities said that day, a corrected one replaced by its correction. */
    List<Work> works(AppUser me, UUID projectId, LocalDate day) {
        return jdbc.query("""
                select e.id, coalesce(e.article_label, (select b.article_label from bordereau_article b where b.org_id = e.org_id and b.project_id = e.project_id
                                                          and b.article_key = e.asked_article_id::text limit 1)),
                       coalesce(e.done_quantity, e.quantity), coalesce(e.done_uom, e.uom),""" + NotedEntry.state("e") + """
                  from site_entry e
                 where e.org_id = ? and e.project_id = ? and e.kind = 'WORK' and (e.captured_at at time zone 'Africa/Tunis')::date = ?
                   and not exists (select 1 from site_entry c where c.corrects_id = e.id and c.status <> 'REFUSED') and not e.cancels
                 order by e.received_at
                """, (rs, i) -> new Work(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getString(5)),
                me.getOrgId(), projectId, Date.valueOf(day));
    }

    /** The sheet of the team this person leads, else of the whole chantier. */
    public Start start(AppUser me, UUID projectId, LocalDate day) { return start(me, projectId, day, null, false); }

    public Start start(AppUser me, UUID projectId, LocalDate day, UUID team, boolean whole) {
        entries.requireCarrier(me, projectId);
        SiteTeams.Crew crew = crews.of(me, projectId, team, whole);
        UUID id = crew == null ? null : crew.id();
        List<Resource> resources = jdbc.query("""
                select r.id, r.kind, r.name from site_resource r where r.org_id = ? and r.archived_at is null
                 order by exists (select 1 from site_day_line l join site_day d on d.id = l.day_id where l.org_id = r.org_id and l.resource_id = r.id and d.project_id = ?) desc, r.name
                """, (rs, i) -> new Resource(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), me.getOrgId(), projectId);
        return new Start(near(me, projectId, day, "=", id), near(me, projectId, day, "<", id), resources, entries.articles(me.getOrgId(), projectId),
                teams(me, projectId), conditions.offered(me.getOrgId()), crew, crews.writable(me, projectId), crews.written(me, projectId, day, id), crews.ready(me),
                names.offer(me.getOrgId(), projectId, id, day), stretches.lines(me, projectId, day), fuel.last(me.getOrgId(), projectId));
    }

    private List<Team> teams(AppUser me, UUID projectId) {
        return jdbc.query("""
                select c.id, t.name || case when count(*) over (partition by t.id) > 1 then ' · ' || c.reference else '' end
                  from sub_contract c join party t on t.id = c.party_id where c.org_id = ? and c.project_id = ? and c.archived_at is null order by t.name, c.reference
                """, (rs, i) -> new Team(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), projectId);
    }

    /** The sheets of this day: the whole chantier first, then one per team. */
    List<Sheet> of(AppUser me, UUID projectId, LocalDate day) {
        return jdbc.queryForList("select d.id from site_day d left join site_team t on t.id = d.team_id where d.org_id = ? and d.project_id = ? and d.day = ? order by t.name nulls first, d.id", UUID.class,
                me.getOrgId(), projectId, Date.valueOf(day)).stream().map(id -> sheet(me, id)).toList();
    }

    private Sheet near(AppUser me, UUID projectId, LocalDate day, String sign, UUID team) {
        return jdbc.queryForList("select id from site_day where org_id = ? and project_id = ? and team_id is not distinct from ? and day " + sign + " ? order by day desc limit 1", UUID.class,
                me.getOrgId(), projectId, team, Date.valueOf(day)).stream().findFirst().map(id -> sheet(me, id)).orElse(null);
    }

    // ---- SQL ----

    private static final String ARTICLE = """
            (select concat_ws(' — ', nullif(trim(b.article_no), ''), b.designation) from bordereau_line b join bordereau_version v on v.id = b.version_id
              where b.org_id = l.org_id and b.article_id = l.article_id order by v.status = 'ACTIVE' desc, v.version_no desc limit 1)""" + " ";
    private static final String TEAM = "(select t.name from sub_contract c join party t on t.id = c.party_id where c.id = l.contract_id) ";
    private static final String LENT = "(select t.name from sub_contract c join party t on t.id = c.party_id where c.id = l.lent_contract_id) ";
    private static final String SAID = "(select string_agg(c.label, ', ' order by c.sort_order) from site_day_condition y join site_condition c on c.id = y.condition_id where y.day_id = d.id)";
    private static final String FROM = """
             from site_day d join project p on p.id = d.project_id join app_user a on a.id = d.created_by left join site_team k on k.id = d.team_id
             left join lateral (
               select sum(l.quantity) filter (where r.kind = 'PEOPLE') as people, sum(l.quantity * l.hours) filter (where r.kind = 'PEOPLE') as people_hours,
                      sum(l.quantity) filter (where r.kind = 'MACHINE') as machines, sum(l.quantity * l.hours) filter (where r.kind = 'MACHINE') as machine_hours,
                      count(*) filter (where l.idle_reason is not null) as idle,
                      array_agg(distinct l.article_id) filter (where l.article_id is not null) as articles
                 from site_day_line l join site_resource r on r.id = l.resource_id where l.day_id = d.id) x on true
            """;
    private static final String ORDER = " order by d.day desc, p.name, k.name nulls first, d.id";

    private List<Row> read(AppUser me, String tail, List<Object> args) {
        List<Object> all = new ArrayList<>(List.of(me.getId(), me.getId(), me.getId()));
        all.addAll(args);
        return jdbc.query("""
                select d.*, p.name as project_name, a.full_name as author_name, k.name as team_name, x.*,
                       (select string_agg(distinct coalesce(nullif(trim(b.article_no), ''), b.designation), ', ') from bordereau_line b
                          join bordereau_version v on v.id = b.version_id and v.status = 'ACTIVE'
                         where b.org_id = d.org_id and b.article_id = any (x.articles)) as article_names,
                       d.created_by = ? or hydra_can_check_entry(d.project_id, 'WORK', ?) or coalesce(? in (k.chief_id, k.deputy_id), false) as can_change
                """ + FROM + tail, (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getObject("project_id", UUID.class), rs.getString("project_name"),
                rs.getDate("day").toLocalDate(), rs.getString("author_name"), rs.getString("note"), rs.getInt("version"), zero(rs.getBigDecimal("people")),
                zero(rs.getBigDecimal("people_hours")), zero(rs.getBigDecimal("machines")), zero(rs.getBigDecimal("machine_hours")), rs.getLong("idle"),
                rs.getString("article_names"), rs.getBoolean("can_change"), rs.getObject("team_id", UUID.class), rs.getString("team_name")), all.toArray());
    }

    private static BigDecimal zero(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private static String where(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where d.org_id = ? and hydra_sees_project(d.project_id, ?, 'SITE_DAY_READ')");
        args.add(me.getOrgId());
        args.add(me.getId());
        if (f.projectId() != null) { w.append(" and d.project_id = ?"); args.add(f.projectId()); }
        if (f.from() != null) { w.append(" and d.day >= ?"); args.add(Date.valueOf(f.from())); }
        if (f.to() != null) { w.append(" and d.day <= ?"); args.add(Date.valueOf(f.to())); }
        if (SiteEntryService.blank(f.q()) != null) {
            w.append(" and lower(concat_ws(' ', p.name, k.name, a.full_name, d.note)) like ?");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.toString();
    }
}
