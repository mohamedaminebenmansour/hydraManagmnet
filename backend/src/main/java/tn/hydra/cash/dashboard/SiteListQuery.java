package tn.hydra.cash.dashboard;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.NotedEntry;
import tn.hydra.cash.alert.AlertKind;
import tn.hydra.cash.alert.AlertQuery;
import tn.hydra.cash.insight.FlowQuery;
import tn.hydra.common.ExcelTable;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * T73 (docs/modules/project/page-du-chantier.md, PC7): the list « Chantiers », the ones with a problem first. A problem here is the same as on the page of the
 * chantier (SiteStateQuery), read for all chantiers at once: one query per kind, whatever their number. The code of a part the person may not read never appears.
 */
@Service
public class SiteListQuery {

    /** The order of the page of the chantier. */
    public enum Problem {
        DELAY("Fin dépassée"), MONEY("Payé plus qu'encaissé"), OVER("Quantité dépassée"), TICKETS("Signalements ouverts"), ENTRIES("Saisies à vérifier");

        private final String label;

        Problem(String label) { this.label = label; }
    }

    /** problem: « ANY », or one code. */
    public record Filter(String q, String status, String type, String problem) {}

    public record Row(UUID id, String name, String code, String client, String status, String type, String place, LocalDate start, LocalDate end, List<Problem> problems) {}

    public record Page(List<Row> items, long total, int page, int size, Map<String, Integer> statuses) {}

    private final JdbcTemplate jdbc;
    private final FlowQuery flows;
    private final AlertQuery alerts;

    public SiteListQuery(JdbcTemplate jdbc, FlowQuery flows, AlertQuery alerts) {
        this.jdbc = jdbc;
        this.flows = flows;
        this.alerts = alerts;
    }

    @Transactional(readOnly = true)
    public Page list(Authentication auth, Filter f, int page, int size) {
        List<Row> all = rows(auth, new Filter(f.q(), null, f.type(), f.problem()));
        Map<String, Integer> statuses = new LinkedHashMap<>();
        all.forEach(r -> statuses.merge(r.status(), 1, Integer::sum));
        List<Row> found = blank(f.status()) ? all : all.stream().filter(r -> r.status().equals(f.status())).toList();
        int p = Math.max(page, 0), s = size <= 0 || size > 200 ? 50 : size;
        return new Page(found.stream().skip((long) p * s).limit(s).toList(), found.size(), p, s, statuses);
    }

    @Transactional(readOnly = true)
    public byte[] export(Authentication auth, Filter f) {
        List<Object[]> lines = rows(auth, f).stream().map(r -> new Object[] {r.name(), r.code(), r.client(), "ACTIF".equals(r.status()) ? "En cours" : "Clôturé", r.place(),
                r.start(), r.end(), String.join(", ", r.problems().stream().map(x -> x.label).toList())}).toList();
        return ExcelTable.write("Chantiers", new String[] {"Chantier", "Code", "Client", "État", "Lieu", "Début", "Fin prévue", "Problèmes"}, lines);
    }

    private List<Row> rows(Authentication auth, Filter f) {
        AppUser me = flows.me(auth);
        Map<UUID, Set<Problem>> problems = problems(auth, me);
        String q = blank(f.q()) ? null : f.q().trim().toLowerCase(Locale.ROOT);
        List<Row> rows = new ArrayList<>(jdbc.query("""
                select p.id, p.name, p.code, p.client_name, p.status, p.project_type, concat_ws(', ', nullif(p.location, ''), nullif(p.governorate, '')) as place, p.start_date, p.end_date
                  from project p where p.org_id = ? and p.kind = 'CHANTIER' and hydra_sees_project(p.id, ?, 'PROJECT_READ')
                """, (rs, i) -> {
            UUID id = rs.getObject("id", UUID.class);
            return new Row(id, rs.getString("name"), rs.getString("code"), rs.getString("client_name"), rs.getString("status"), rs.getString("project_type"), rs.getString("place"),
                    day(rs.getDate("start_date")), day(rs.getDate("end_date")), problems.getOrDefault(id, Set.of()).stream().sorted().toList());
        }, me.getOrgId(), me.getId()));
        rows.removeIf(r -> !blank(f.status()) && !f.status().equals(r.status()) || !blank(f.type()) && !f.type().equals(r.type() == null ? "AUTRE" : r.type())
                || !blank(f.problem()) && ("ANY".equals(f.problem()) ? r.problems().isEmpty() : r.problems().stream().noneMatch(x -> x.name().equals(f.problem())))
                || q != null && !String.join(" ", r.name(), text(r.code()), text(r.client()), text(r.place())).toLowerCase(Locale.ROOT).contains(q));
        rows.sort(Comparator.comparing((Row r) -> !"ACTIF".equals(r.status())).thenComparing(r -> -r.problems().size()).thenComparing(r -> r.name().toLowerCase(Locale.ROOT)));
        return rows;
    }

    /** The same rules as SiteStateQuery; SiteListTest compares the two. */
    private Map<UUID, Set<Problem>> problems(Authentication auth, AppUser me) {
        Map<Problem, List<UUID>> found = new EnumMap<>(Problem.class);
        found.put(Problem.DELAY, jdbc.queryForList("select id from project where org_id = ? and status = 'ACTIF' and end_date < ?", UUID.class, me.getOrgId(),
                Date.valueOf(LocalDate.now(CompanyDashboardQuery.TUNIS))));
        if (can(auth, "CASH_READ")) {
            found.put(Problem.MONEY, alerts.state(auth).alerts().stream().filter(a -> a.code() == AlertKind.SITE_CASH && !a.snoozed()).map(AlertQuery.Alert::subject).toList());
        }
        boolean checks = can(auth, "FIELD_CHECK"), market = can(auth, "MARKET_READ");
        if (checks || market) {
            found.put(Problem.OVER, jdbc.queryForList("""
                    select distinct b.project_id
                      from (select project_id, article_key, sum(quantity) as market from bordereau_article where org_id = ? group by project_id, article_key having sum(quantity) > 0) b
                      join (select project_id, article_key, sum(done_quantity) as q from site_work_done where org_id = ? group by project_id, article_key) d
                        on d.project_id = b.project_id and d.article_key = b.article_key and d.q > b.market
                     where (? and hydra_sees_project(b.project_id, ?, 'FIELD_CHECK')) or (? and hydra_sees_project(b.project_id, ?, 'MARKET_READ'))
                    """, UUID.class, me.getOrgId(), me.getOrgId(), checks, me.getId(), market, me.getId()));
        }
        if (can(auth, "TICKET_READ")) {
            found.put(Problem.TICKETS, jdbc.queryForList("""
                    select project_id from (select distinct project_id from ticket where org_id = ? and project_id is not null and type in ('PROBLEME', 'RESERVE')
                                               and status not in ('CLOSED', 'CANCELLED')) t where hydra_sees_project(project_id, ?, 'TICKET_READ')
                    """, UUID.class, me.getOrgId(), me.getId()));
        }
        if (checks) {
            found.put(Problem.ENTRIES, jdbc.queryForList("""
                    select project_id from (select distinct project_id from site_entry w where w.org_id = ? and """ + NotedEntry.waits("w") + """
                       ) e where hydra_sees_project(project_id, ?, 'FIELD_CHECK')
                    """, UUID.class, me.getOrgId(), me.getId()));
        }
        Map<UUID, Set<Problem>> out = new LinkedHashMap<>();
        found.forEach((code, ids) -> ids.forEach(id -> out.computeIfAbsent(id, x -> new HashSet<>()).add(code)));
        return out;
    }

    private static boolean can(Authentication auth, String permission) { return CompanyDashboardQuery.can(auth, permission); }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static String text(String s) { return s == null ? "" : s; }

    private static LocalDate day(Date d) { return d == null ? null : d.toLocalDate(); }
}
