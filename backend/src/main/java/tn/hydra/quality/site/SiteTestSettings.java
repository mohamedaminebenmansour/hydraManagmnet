package tn.hydra.quality.site;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** T123: what the company writes for each kind of test, its limits, and who must check. The kinds of test are a list of « Contrôles ». */
@Service
public class SiteTestSettings {

    /** min and max null: HYDRA says nothing. It gives no limit: they are in the contract. */
    public record Measure(UUID id, String label, String unit, BigDecimal min, BigDecimal max) {}

    public record Kind(UUID id, String label, int resultDays, List<Measure> measures) {}

    /** needPhoto: no photo, no test. needCheck: another person checks what the site noted. */
    public record Settings(boolean needPhoto, boolean needCheck) {}

    /** All the measures of the test; one that is not in the list is stopped, never erased. */
    public record KindRequest(int resultDays, List<Measure> measures) {}

    private record First(int days, List<Measure> measures) {}

    private static final int MAX = 8;
    private static final Map<String, First> FIRST = Map.of(
            "Pression", new First(0, List.of(first("Pression d'épreuve", "bar"), first("Durée", "min"), first("Baisse de pression", "bar"))),
            "Étanchéité", new First(0, List.of(first("Durée", "h"), first("Baisse du niveau", "mm"))),
            "Désinfection", new First(0, List.of(first("Chlore résiduel", "mg/l"))),
            "Béton 28 jours", new First(28, List.of(first("Résistance", "MPa"), first("Nombre d'éprouvettes", null))),
            "Compactage", new First(0, List.of(first("Taux de compactage", "%"))));

    private final JdbcTemplate jdbc;
    private final CompanyLists lists;
    private final EventLogService audit;

    public SiteTestSettings(JdbcTemplate jdbc, CompanyLists lists, EventLogService audit) {
        this.jdbc = jdbc;
        this.lists = lists;
        this.audit = audit;
    }

    private static Measure first(String label, String unit) { return new Measure(null, label, unit, null, null); }

    public Settings of(UUID org) {
        return jdbc.query("select need_photo, need_check from site_test_setting where org_id = ?", (rs, n) -> new Settings(rs.getBoolean(1), rs.getBoolean(2)), org).stream().findFirst().orElse(new Settings(true, true));
    }

    /** The kinds of test still used, with their measures. The measures of the first day are written the first time a test is seen here. */
    @Transactional
    public List<Kind> kinds(UUID org) {
        List<CompanyLists.Item> tests = lists.open(org, CompanyLists.Kind.TEST);
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 135))", org.toString());
        for (CompanyLists.Item t : tests) {
            First f = FIRST.getOrDefault(t.label(), new First(0, List.of()));
            if (jdbc.update("insert into site_test_rule (test_id, org_id, result_days) values (?, ?, ?) on conflict do nothing", t.id(), org, f.days()) == 0) continue;
            for (int i = 0; i < f.measures().size(); i++) insert(org, t.id(), f.measures().get(i), i, null);
        }
        Map<UUID, Integer> days = jdbc.query("select test_id, result_days from site_test_rule where org_id = ?", (rs, n) -> Map.entry(rs.getObject(1, UUID.class), rs.getInt(2)), org).stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        record Of(UUID test, Measure measure) {}
        Map<UUID, List<Of>> measures = jdbc.query("select test_id, id, label, unit, min_value, max_value from site_test_measure where org_id = ? and stopped_at is null order by sort_order, label",
                (rs, n) -> new Of(rs.getObject(1, UUID.class), new Measure(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6))), org).stream()
                .collect(Collectors.groupingBy(Of::test));
        return tests.stream().filter(t -> !t.stopped()).map(t -> new Kind(t.id(), t.label(), days.getOrDefault(t.id(), 0), measures.getOrDefault(t.id(), List.of()).stream().map(Of::measure).toList())).toList();
    }

    @Transactional
    public void change(AppUser me, Settings s) {
        jdbc.update("""
                insert into site_test_setting (org_id, need_photo, need_check, updated_by) values (?, ?, ?, ?)
                on conflict (org_id) do update set need_photo = excluded.need_photo, need_check = excluded.need_check, updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), s.needPhoto(), s.needCheck(), me.getId());
        audit.log("SITE_TEST_SETTINGS_CHANGED", "site_test_setting", me.getOrgId(), "{}");
    }

    @Transactional
    public void change(AppUser me, UUID test, KindRequest r) {
        UUID org = me.getOrgId();
        if (kinds(org).stream().noneMatch(k -> k.id().equals(test))) throw new BadRequestException("SITE_TEST_KIND", "Essai inconnu : rechargez la page.");
        List<Measure> asked = r.measures() == null ? List.of() : r.measures();
        if (r.resultDays() < 0 || r.resultDays() > 365) throw new BadRequestException("SITE_TEST_DAYS", "Un délai est un nombre de jours entre 0 et 365.");
        if (asked.size() > MAX) throw new BadRequestException("SITE_TEST_MEASURES", MAX + " mesures au maximum pour un essai.");
        List<String> names = asked.stream().map(m -> m.label() == null ? "" : m.label().trim().toLowerCase(java.util.Locale.ROOT)).toList();
        if (names.stream().distinct().count() < names.size()) throw new BusinessRuleException("SITE_TEST_MEASURE_TWICE", "Deux mesures portent le même nom.");
        jdbc.update("update site_test_rule set result_days = ?, updated_by = ?, updated_at = now() where test_id = ? and org_id = ?", r.resultDays(), me.getId(), test, org);
        jdbc.update("update site_test_measure set stopped_at = now() where test_id = ? and org_id = ? and stopped_at is null", test, org);
        for (int i = 0; i < asked.size(); i++) {
            Measure m = asked.get(i);
            if (m.label() == null || m.label().trim().length() < 2 || m.label().trim().length() > 60 || (m.unit() != null && m.unit().trim().length() > 15)) {
                throw new BadRequestException("SITE_TEST_MEASURE", "Le nom d'une mesure a de 2 à 60 caractères, son unité 15 au plus.");
            }
            if (m.min() != null && m.max() != null && m.min().compareTo(m.max()) > 0) throw new BadRequestException("SITE_TEST_LIMITS", "« " + m.label().trim() + " » : le minimum est plus grand que le maximum.");
            insert(org, test, m, i, me.getId());
        }
        audit.log("SITE_TEST_KIND_CHANGED", "site_test_setting", org, "{\"measures\":" + asked.size() + "}");
    }

    /** The name is the identity: the same name again is the same measure, so the old tests keep their numbers. */
    private void insert(UUID org, UUID test, Measure m, int order, UUID by) {
        jdbc.update("""
                insert into site_test_measure (org_id, test_id, label, unit, min_value, max_value, sort_order, created_by) values (?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (test_id, lower(trim(label))) do update set label = excluded.label, unit = excluded.unit, min_value = excluded.min_value, max_value = excluded.max_value,
                       sort_order = excluded.sort_order, stopped_at = null
                """, org, test, m.label().trim(), m.unit() == null || m.unit().isBlank() ? null : m.unit().trim(), m.min(), m.max(), order, by);
    }
}
