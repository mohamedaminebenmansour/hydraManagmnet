package tn.hydra.quality;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiling;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * T96 (docs/modules/market/preuves-avant-facturation.md PF1, PF2): the tests an article needs, said by a person, and the test reports (« PV d'essai »).
 * No amount here: who checks the site may write a report without seeing the market.
 */
@Service
public class QualityTests {

    /** state: NEEDED or NO said by a person; PROPOSED by HYDRA from the words of the article; NONE: nothing says it. */
    public record Need(UUID testId, String state) {}

    public record Article(UUID id, String articleNo, String designation, String unit, BigDecimal quantity, List<Need> needs) {}

    public record Report(UUID id, UUID articleId, String article, String unit, UUID testId, String test, LocalDate testedOn, boolean conform, BigDecimal quantity,
                         String reference, String note, UUID documentId, String by) {}

    public record Page(List<CompanyLists.Item> tests, List<Article> articles, List<Report> reports, boolean canWrite) {}

    public record NeedChange(UUID articleId, UUID testId, Boolean needed) {}

    public record ReportRequest(UUID projectId, UUID articleId, UUID testId, LocalDate testedOn, Boolean conform, BigDecimal quantity, String reference, String note) {}

    /** What a bill still needs: the test, and the quantity it covers of the quantity asked. */
    public record Missing(UUID articleId, String test, BigDecimal covered, boolean refused) {}

    private static final Set<String> WRITERS = Set.of("MARKET_WRITE", "FIELD_CHECK", "QUALITY_WRITE");
    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final CompanyLists lists;
    private final EventLogService audit;
    private final PaperFiling papers;
    private final AppUserRepository users;

    public QualityTests(JdbcTemplate jdbc, CompanyLists lists, EventLogService audit, PaperFiling papers, AppUserRepository users) {
        this.papers = papers;
        this.jdbc = jdbc;
        this.lists = lists;
        this.audit = audit;
        this.users = users;
    }

    /** Who is asking. */
    AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }

    @Transactional
    public Page page(AppUser me, UUID projectId) {
        boolean writes = sees(me, projectId, WRITERS);
        if (!writes && !sees(me, projectId, Set.of("MARKET_READ"))) throw notFound();
        List<CompanyLists.Item> tests = lists.open(me.getOrgId(), CompanyLists.Kind.TEST);
        Map<UUID, Map<UUID, Boolean>> said = new HashMap<>();
        jdbc.query("select article_id, test_id, needed from article_test_need where org_id = ? and project_id = ?", rs -> {
            said.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashMap<>()).put(rs.getObject(2, UUID.class), rs.getBoolean(3));
        }, me.getOrgId(), projectId);
        List<Article> articles = jdbc.query("""
                select l.article_id, l.article_no, l.designation, coalesce(l.unit, l.unit_raw, ''), l.quantity
                  from bordereau_version v join bordereau_line l on l.version_id = v.id
                 where v.org_id = ? and v.project_id = ? and v.status = 'ACTIVE' and l.article_id is not null and l.quantity is not null order by l.sort_order, l.id
                """, (rs, n) -> {
            UUID id = rs.getObject(1, UUID.class);
            String name = rs.getString(3);
            Map<UUID, Boolean> mine = said.getOrDefault(id, Map.of());
            List<Need> needs = tests.stream().filter(t -> !t.stopped() || Boolean.TRUE.equals(mine.get(t.id()))).map(t -> new Need(t.id(), mine.containsKey(t.id())
                    ? (mine.get(t.id()) ? "NEEDED" : "NO") : TestCover.suggests(t.words(), name) ? "PROPOSED" : "NONE")).toList();
            return new Article(id, rs.getString(2), name, rs.getString(4), rs.getBigDecimal(5), needs);
        }, me.getOrgId(), projectId);
        return new Page(tests, articles, reports(me.getOrgId(), projectId), writes);
    }

    private List<Report> reports(UUID orgId, UUID projectId) {
        return jdbc.query("""
                select q.id, q.article_id, b.designation, b.unit, q.test_id, i.label, q.tested_on, q.conform, q.quantity, q.reference, q.note, q.document_id, coalesce(u.full_name, u.email)
                  from quality_test q join company_list_item i on i.id = q.test_id join app_user u on u.id = q.created_by
                  left join lateral (select l.designation, coalesce(l.unit, l.unit_raw, '') as unit from bordereau_line l
                                      where l.org_id = q.org_id and l.article_id = q.article_id order by l.created_at desc limit 1) b on true
                 where q.org_id = ? and q.project_id = ? and q.cancelled_at is null order by q.tested_on desc, q.created_at desc
                """, (rs, n) -> new Report(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6),
                rs.getDate(7).toLocalDate(), rs.getBoolean(8), rs.getBigDecimal(9), rs.getString(10), rs.getString(11), rs.getObject(12, UUID.class), rs.getString(13)), orgId, projectId);
    }

    /** PF1: needed true or false is kept; null takes the answer back. */
    @Transactional
    public void say(AppUser me, UUID projectId, List<NeedChange> changes) {
        write(me, projectId);
        if (changes == null || changes.isEmpty() || changes.size() > 5000) throw new BadRequestException("TEST_NEED_EMPTY", "Dites au moins un essai.");
        for (NeedChange c : changes) {
            known(me, projectId, c.articleId(), c.testId());
            if (c.needed() == null) {
                jdbc.update("delete from article_test_need where article_id = ? and test_id = ? and org_id = ?", c.articleId(), c.testId(), me.getOrgId());
            } else {
                jdbc.update("""
                        insert into article_test_need (org_id, project_id, article_id, test_id, needed, updated_by) values (?, ?, ?, ?, ?, ?)
                        on conflict (article_id, test_id) do update set needed = excluded.needed, updated_by = excluded.updated_by, updated_at = now()
                        """, me.getOrgId(), projectId, c.articleId(), c.testId(), c.needed(), me.getId());
            }
        }
        audit.log("ARTICLE_TESTS_SAID", "project", projectId, "{\"count\":" + changes.size() + "}");
    }

    @Transactional
    public UUID record(AppUser me, ReportRequest r) {
        if (r == null || r.projectId() == null) throw new BadRequestException("TEST_EMPTY", "Formulaire vide.");
        write(me, r.projectId());
        return insert(me, r);
    }

    /** T123: may this person write a report on this chantier, so check the one of the site? */
    public boolean writes(AppUser me, UUID projectId) { return sees(me, projectId, WRITERS); }

    /** The right was checked by the caller. */
    public UUID insert(AppUser me, ReportRequest r) {
        if (r.articleId() == null || r.testId() == null) throw new BadRequestException("TEST_ARTICLE_MISSING", "Choisissez l'article et l'essai.");
        known(me, r.projectId(), r.articleId(), r.testId());
        if (r.testedOn() == null || r.testedOn().isAfter(LocalDate.now(ZoneId.of("Africa/Tunis"))) || r.testedOn().getYear() < 2000) {
            throw new BadRequestException("TEST_DATE_INVALID", "Indiquez le jour de l'essai, pas dans le futur.");
        }
        if (r.conform() == null) throw new BadRequestException("TEST_RESULT_MISSING", "Dites si l'essai est conforme ou non.");
        if (r.quantity() != null && (r.quantity().signum() <= 0 || r.quantity().compareTo(MAX) >= 0 || r.quantity().stripTrailingZeros().scale() > 4)) {
            throw new BadRequestException("TEST_QTY_INVALID", "La quantité essayée est positive, avec quatre décimales au plus.");
        }
        UUID id = jdbc.queryForObject("""
                insert into quality_test (org_id, project_id, article_id, test_id, tested_on, conform, quantity, reference, note, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), r.projectId(), r.articleId(), r.testId(), Date.valueOf(r.testedOn()), r.conform(), r.quantity(),
                text(r.reference(), 80, "La référence"), text(r.note(), 500, "La note"), me.getId());
        audit.log("QUALITY_TEST_RECORDED", "quality_test", id, "{\"conform\":" + r.conform() + "}");
        return id;
    }

    @Transactional
    public void cancel(AppUser me, UUID id, String reason) {
        write(me, projectOf(me, id));
        String why = text(reason, 300, "Le motif");
        if (why == null || why.length() < 3) throw new BadRequestException("REASON_REQUIRED", "Indiquez le motif.");
        jdbc.update("update quality_test set cancelled_by = ?, cancelled_at = now(), cancel_reason = ? where id = ?", me.getId(), why, id);
        audit.log("QUALITY_TEST_CANCELLED", "quality_test", id, "{}");
    }

    /** The scan of a report, once. */
    @Transactional
    public void scan(Authentication auth, AppUser me, UUID id, MultipartFile file) {
        UUID project = projectOf(me, id);
        write(me, project);
        if (Boolean.TRUE.equals(jdbc.queryForObject("select document_id is not null from quality_test where id = ?", Boolean.class, id))) {
            throw new BusinessRuleException("SCAN_EXISTS", "Ce PV a déjà son fichier.");
        }
        UUID document = papers.file(auth, project, "04_QUAL.ESSAIS", "PV d'essai", DocType.RAPPORT, file);
        jdbc.update("update quality_test set document_id = ? where id = ? and org_id = ?", document, id, me.getOrgId());
    }

    /** PF4: for each article, the quantity to cover; only the tests a person said are needed count, never a proposal. */
    public List<Missing> missing(UUID orgId, UUID projectId, Map<UUID, BigDecimal> done) {
        if (done.isEmpty()) return List.of();
        record Key(UUID article, UUID test) {}
        UUID[] ids = done.keySet().toArray(new UUID[0]);
        Map<Key, List<TestCover.Report>> reports = new HashMap<>();
        jdbc.query("select article_id, test_id, conform, quantity from quality_test where org_id = ? and project_id = ? and article_id = any(?) and cancelled_at is null", rs -> {
            reports.computeIfAbsent(new Key(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), k -> new ArrayList<>()).add(new TestCover.Report(rs.getBoolean(3), rs.getBigDecimal(4)));
        }, orgId, projectId, ids);
        List<Missing> out = new ArrayList<>();
        jdbc.query("""
                select n.article_id, n.test_id, i.label from article_test_need n join company_list_item i on i.id = n.test_id
                 where n.org_id = ? and n.project_id = ? and n.needed and n.article_id = any(?) order by i.sort_order, i.label
                """, rs -> {
            UUID article = rs.getObject(1, UUID.class);
            List<TestCover.Report> mine = reports.getOrDefault(new Key(article, rs.getObject(2, UUID.class)), List.of());
            BigDecimal covered = TestCover.covered(mine, done.get(article));
            if (covered.compareTo(done.get(article)) < 0) out.add(new Missing(article, rs.getString(3), covered, mine.stream().anyMatch(x -> !x.conform())));
        }, orgId, projectId, ids);
        return out;
    }

    private void known(AppUser me, UUID projectId, UUID article, UUID test) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from project_article where id = ? and org_id = ? and project_id = ?) and exists (select 1 from company_list_item where id = ? and org_id = ? and list = 'TEST')
                """, Boolean.class, article, me.getOrgId(), projectId, test, me.getOrgId()))) {
            throw new BadRequestException("TEST_ARTICLE_UNKNOWN", "Article ou essai inconnu : rechargez la page.");
        }
    }

    private UUID projectOf(AppUser me, UUID id) {
        return jdbc.queryForList("select project_id from quality_test where id = ? and org_id = ? and cancelled_at is null", UUID.class, id, me.getOrgId())
                .stream().findFirst().orElseThrow(QualityTests::notFound);
    }

    private void write(AppUser me, UUID projectId) {
        if (projectId == null || !sees(me, projectId, WRITERS)) throw notFound();
    }

    private boolean sees(AppUser me, UUID projectId, Set<String> rights) {
        if (Boolean.TRUE.equals(me.getIsOwner())) {
            return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project where id = ? and org_id = ?)", Boolean.class, projectId, me.getOrgId()));
        }
        return rights.stream().anyMatch(r -> Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, ?) and hydra_sees_project(?, ?, ?)", Boolean.class,
                me.getId(), r, projectId, me.getId(), r)));
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("QUALITY_NOT_FOUND", "Chantier ou PV introuvable.");
    }

    private static String text(String s, int max, String what) {
        if (s == null || s.isBlank()) return null;
        if (s.trim().length() > max) throw new BadRequestException("TEXT_TOO_LONG", what + " a " + max + " caractères au plus.");
        return s.trim();
    }
}
