package tn.hydra.quality.site;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.common.PageResponse;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.quality.TestCover;
import tn.hydra.quality.site.SiteTestLogic.State;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import org.springframework.security.core.Authentication;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** T123: the tests noted on the chantiers this person sees. No price here. */
@Service
public class SiteTestQuery {

    static final String NOTE = "TEST_NOTE";
    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    public record Choice(UUID id, String label) {}

    /** asked: the tests a person said are needed, then the ones HYDRA finds in the words of the article. */
    public record Article(UUID id, String label, String unit, List<UUID> asked) {}

    public record Start(List<Article> articles, List<SiteTestSettings.Kind> kinds, List<String> witnesses) {}

    /** outside: null, or what is out of the limits of the company today. */
    public record Value(UUID measureId, String label, String unit, BigDecimal value, String outside) {}

    /** labOn, age: the day the laboratory tested the sample, and how old it was. young: null, or « 12 jours au lieu de 28 ». resultDays: 0 = the result is known on the site. mine: noted by who reads. canCheck: may make it a report. reason: why it came back, or was cancelled. */
    public record Row(UUID id, UUID projectId, String projectName, UUID articleId, String article, String unit, UUID testId, String test, LocalDate day, String place, BigDecimal quantity, Boolean conform, LocalDate due,
                      boolean late, String reference, String witness, String note, List<Value> values, State state, String reason, UUID reportId, String author, List<UUID> files, int version, boolean mine, boolean canCheck, LocalDate labOn, Integer age, String young, int resultDays) {}

    public record Filter(List<String> project, List<String> state, List<String> test, List<String> result, String q) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final SiteTestSettings settings;
    private final PaperFiles files;

    public SiteTestQuery(JdbcTemplate jdbc, AppUserRepository users, SiteTestSettings settings, PaperFiles files) {
        this.jdbc = jdbc;
        this.users = users;
        this.settings = settings;
        this.files = files;
    }

    public AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user")); }

    static LocalDate today() { return LocalDate.now(TUNIS); }

    @Transactional(readOnly = true)
    public PageResponse<Row> page(AppUser me, Filter f, int page, int size) {
        List<Row> all = filtered(me, f);
        int s = Math.clamp(size, 1, 200), from = Math.min(Math.max(page, 0) * s, all.size());
        return new PageResponse<>(all.subList(from, Math.min(from + s, all.size())), all.size(), Math.max(page, 0), s);
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, Filter f) {
        return ExcelTable.write("Essais du chantier", new String[] {"Jour", "Chantier", "Essai", "Article", "Lieu", "Quantité couverte", "Unité", "Mesures", "Résultat", "État", "Résultat attendu le", "Essayé au laboratoire le", "Âge (jours)", "N° du PV", "Témoin", "Noté par", "Raison", "Note"},
                filtered(me, f).stream().map(r -> new Object[] {r.day(), r.projectName(), r.test(), r.article(), r.place(), r.quantity(), r.unit(),
                        String.join(", ", r.values().stream().map(v -> v.label() + " " + SiteTestLogic.number(v.value()) + (v.unit() == null ? "" : " " + v.unit())).toList()), result(r.conform()), SiteTestLogic.word(r.state()), r.due(), r.labOn(), r.age(),
                        r.reference(), r.witness(), r.author(), r.reason(), r.note()}).toList());
    }

    private static String result(Boolean conform) { return conform == null ? "" : conform ? "Conforme" : "Non conforme"; }

    private List<Row> filtered(AppUser me, Filter f) {
        List<String> words = f.q() == null ? List.of() : List.of(plain(f.q()).split("\\s+")).stream().filter(w -> !w.isEmpty()).toList();
        return read(me, null).stream().filter(r -> in(f.project(), r.projectName())).filter(r -> in(f.test(), r.test())).filter(r -> in(f.state(), r.state().name()) || (r.late() && f.state().contains("LATE")))
                .filter(r -> in(f.result(), r.conform() == null ? "" : r.conform() ? "yes" : "no"))
                .filter(r -> words.stream().allMatch(w -> plain(String.join(" ", r.projectName(), r.test(), "" + r.article(), "" + r.place(), "" + r.reference(), "" + r.witness(), r.author(), "" + r.note())).contains(w))).toList();
    }

    private static boolean in(List<String> asked, String value) {
        List<String> given = asked == null ? List.of() : asked.stream().filter(v -> v != null && !v.isBlank()).toList();
        return given.isEmpty() || given.contains(value);
    }

    private static String plain(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT); }

    @Transactional(readOnly = true)
    public Row one(AppUser me, UUID id) {
        return read(me, id).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("SITE_TEST_NOT_FOUND", "Essai introuvable."));
    }

    @Transactional(readOnly = true)
    public DownloadFile file(AppUser me, UUID id, UUID documentId) {
        if (!one(me, id).files().contains(documentId)) throw new ResourceNotFoundException("FILE_NOT_FOUND", "Fichier introuvable.");
        return files.open(me.getOrgId(), documentId);
    }

    /** « À faire »: to check for who may; for the author, what came back and the result that should be here. */
    @Transactional(readOnly = true)
    public List<Row> toDo(AppUser me) {
        return read(me, null).stream().filter(r -> (r.state() == State.TO_CHECK && r.canCheck()) || (r.state() == State.BACK && r.mine()) || (r.late() && (r.mine() || r.canCheck()))).toList();
    }

    // ---- What the form offers ----

    @Transactional(readOnly = true)
    public List<Choice> projects(AppUser me) {
        return jdbc.query("select p.id, p.name from project p where p.org_id = ? and p.kind = 'CHANTIER' and p.status = 'ACTIF' and (? or (hydra_has_permission(?, ?) and hydra_sees_project(p.id, ?, ?))) order by p.name",
                (rs, n) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), NOTE, me.getId(), NOTE);
    }

    @Transactional
    public Start start(AppUser me, UUID project) {
        if (projects(me).stream().noneMatch(p -> p.id().equals(project))) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        List<SiteTestSettings.Kind> kinds = settings.kinds(me.getOrgId());
        Map<UUID, String> words = new HashMap<>();
        jdbc.query("select id, words from company_list_item where org_id = ? and list = 'TEST'", rs -> { words.put(rs.getObject(1, UUID.class), rs.getString(2)); }, me.getOrgId());
        Map<UUID, Map<UUID, Boolean>> said = new HashMap<>();
        jdbc.query("select article_id, test_id, needed from article_test_need where org_id = ? and project_id = ?", rs -> {
            said.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashMap<>()).put(rs.getObject(2, UUID.class), rs.getBoolean(3));
        }, me.getOrgId(), project);
        List<Article> articles = jdbc.query("select a.id, min(b.article_label), min(b.unit) from project_article a join bordereau_article b on b.org_id = a.org_id and b.project_id = a.project_id and b.article_key = a.id::text "
                + "where a.org_id = ? and a.project_id = ? and not b.stopped group by a.id order by min(b.sort_order)", (rs, n) -> {
            UUID id = rs.getObject(1, UUID.class);
            String label = rs.getString(2);
            Map<UUID, Boolean> mine = said.getOrDefault(id, Map.of());
            return new Article(id, label, rs.getString(3), kinds.stream().map(SiteTestSettings.Kind::id).filter(k -> mine.containsKey(k) ? mine.get(k) : TestCover.suggests(words.get(k), label)).toList());
        }, me.getOrgId(), project);
        List<String> witnesses = jdbc.queryForList("select min(trim(witness)) from site_test where org_id = ? and project_id = ? and witness is not null group by lower(trim(witness)) order by max(created_at) desc limit 30",
                String.class, me.getOrgId(), project);
        return new Start(articles, kinds, witnesses);
    }

    // ---- Reading ----

    private List<Row> read(AppUser me, UUID id) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        LocalDate today = today();
        Map<UUID, List<Value>> values = new HashMap<>();
        jdbc.query("select v.site_test_id, m.id, m.label, m.unit, v.value, m.min_value, m.max_value from site_test_value v join site_test_measure m on m.id = v.measure_id where v.org_id = ? and (?::uuid is null or v.site_test_id = ?) "
                + "order by m.sort_order, m.label", rs -> {
            values.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Value(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5),
                    SiteTestLogic.outside(rs.getBigDecimal(5), rs.getString(4), rs.getBigDecimal(6), rs.getBigDecimal(7))));
        }, me.getOrgId(), id, id);
        return jdbc.query("""
                select s.id, s.project_id, p.name, s.article_id, a.label, a.unit, s.test_id, i.label, s.day, s.place, s.quantity, s.conform, s.due_on, coalesce(q.reference, s.reference), s.witness, s.note,
                       s.cancelled_at is not null or q.cancelled_at is not null, s.report_id, s.back_reason, coalesce(s.cancel_reason, q.cancel_reason, s.back_reason), coalesce(u.full_name, u.email), s.version, s.created_by,
                       array(select f.document_id from site_test_file f where f.site_test_id = s.id order by f.created_at),
                       p.may_follow, s.lab_on, coalesce(d.result_days, 0)
                  from site_test s
                  -- T187: the rights are the ones of the chantier: asked once per chantier, never once per line
                  join (with once as materialized (select o.id, o.name, ? or hydra_sees_project(o.id, ?, 'TEST_NOTE') as may_read,
                               ? or exists (select 1 from unnest(array['MARKET_WRITE', 'FIELD_CHECK', 'QUALITY_WRITE']) r where hydra_has_permission(?, r) and hydra_sees_project(o.id, ?, r)) as may_follow
                          from project o where o.org_id = ?) select * from once) p on p.id = s.project_id
                  join company_list_item i on i.id = s.test_id left join quality_test q on q.id = s.report_id left join app_user u on u.id = s.created_by left join site_test_rule d on d.org_id = s.org_id and d.test_id = s.test_id
                  left join lateral (select concat_ws(' — ', nullif(trim(l.article_no), ''), l.designation) as label, coalesce(l.unit, l.unit_raw, '') as unit from bordereau_line l
                                      where l.org_id = s.org_id and l.article_id = s.article_id order by l.created_at desc limit 1) a on true
                 where s.org_id = ? and p.may_read %s
                 order by s.day desc, s.created_at desc
                """.formatted(id == null ? "" : "and s.id = '" + id + "'"), (rs, n) -> {
            UUID row = rs.getObject(1, UUID.class);
            Boolean conform = rs.getObject(12, Boolean.class);
            State state = SiteTestLogic.state(rs.getBoolean(17), rs.getObject(18) != null, rs.getString(19) != null, conform);
            LocalDate due = rs.getObject(13, LocalDate.class), lab = rs.getObject(26, LocalDate.class);
            Integer age = SiteTestLogic.age(rs.getObject(9, LocalDate.class), lab);
            return new Row(row, rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), rs.getObject(7, UUID.class), rs.getString(8), rs.getObject(9, LocalDate.class),
                    rs.getString(10), rs.getBigDecimal(11), conform, due, SiteTestLogic.late(state, due, today), rs.getString(14), rs.getString(15), rs.getString(16), values.getOrDefault(row, List.of()), state, rs.getString(20),
                    rs.getObject(18, UUID.class), rs.getString(21), List.of((UUID[]) rs.getArray(24).getArray()), rs.getInt(22), me.getId().equals(rs.getObject(23, UUID.class)), rs.getBoolean(25),
                    lab, age, SiteTestLogic.tooYoung(age, rs.getInt(27)), rs.getInt(27));
        }, owner, me.getId(), owner, me.getId(), me.getId(), me.getOrgId(), me.getOrgId());
    }
}
