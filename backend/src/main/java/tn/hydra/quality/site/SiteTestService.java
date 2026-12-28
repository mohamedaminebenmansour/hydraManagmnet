package tn.hydra.quality.site;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.quality.QualityTests;
import tn.hydra.quality.site.SiteTestLogic.State;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** T123 (EC1 to EC8): the site notes a test, corrects it, gives the result later; another person makes it a test report. */
@Service
public class SiteTestService {

    public record MeasureValue(UUID measureId, BigDecimal value) {}

    /**
     * id: chosen by the screen, so a test sent twice by a bad network is one test. conform null: the laboratory answers later, dueOn says when (null = the days of the company).
     * labOn: the day the laboratory tested the sample, when it is known. sameAgain: the person saw the same test of that day and says it is another one. sureConform: a value is outside the limits, or the sample was too young, and the note says why it is conform.
     */
    public record NewTest(UUID id, UUID projectId, UUID articleId, UUID testId, LocalDate day, String place, BigDecimal quantity, Boolean conform, LocalDate dueOn, String reference, String witness, String note,
                          List<MeasureValue> values, Boolean sameAgain, Boolean sureConform, Integer version, LocalDate labOn) {}

    static final int MAX_FILES = 5, MAX_IN_ALL = 20;
    private static final BigDecimal BIG = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final SiteTestQuery query;
    private final SiteTestSettings settings;
    private final QualityTests reports;
    private final PaperFiles papers;
    private final EventLogService audit;

    public SiteTestService(JdbcTemplate jdbc, SiteTestQuery query, SiteTestSettings settings, QualityTests reports, PaperFiles papers, EventLogService audit) {
        this.jdbc = jdbc;
        this.query = query;
        this.settings = settings;
        this.reports = reports;
        this.papers = papers;
        this.audit = audit;
    }

    @Transactional
    public UUID create(Authentication auth, AppUser me, NewTest t, List<MultipartFile> photos) {
        if (t == null || t.id() == null || t.projectId() == null) throw new BadRequestException("SITE_TEST_PROJECT", "Choisissez le chantier.");
        if (query.projects(me).stream().noneMatch(p -> p.id().equals(t.projectId()))) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 135))", t.projectId().toString());
        if (!jdbc.queryForList("select 1 from site_test where id = ? and org_id = ? and created_by = ?", t.id(), me.getOrgId(), me.getId()).isEmpty()) return t.id();
        SiteTestSettings.Kind kind = check(me, t);
        List<MultipartFile> files = photos == null ? List.of() : photos;
        if (files.size() > MAX_FILES) throw new BadRequestException("TOO_MANY_PHOTOS", MAX_FILES + " photos au maximum.");
        if (files.isEmpty() && settings.of(me.getOrgId()).needPhoto()) throw new BusinessRuleException("SITE_TEST_PHOTO", "Ajoutez une photo : l'appareil de mesure, l'échantillon ou le PV signé.");
        if (!Boolean.TRUE.equals(t.sameAgain())) twin(me, t);
        jdbc.update("insert into site_test (id, org_id, project_id, article_id, test_id, day, place, quantity, conform, due_on, reference, witness, note, created_by, lab_on) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                t.id(), me.getOrgId(), t.projectId(), t.articleId(), t.testId(), t.day(), blank(t.place()), t.quantity(), t.conform(), due(t, kind), blank(t.reference()), blank(t.witness()), blank(t.note()), me.getId(), lab(t));
        values(me, t);
        for (MultipartFile f : files) keep(auth, me, t.id(), t.projectId(), kind.label(), f);
        audit.log("SITE_TEST_NOTED", "site_test", t.id(), "{\"files\":" + files.size() + "}");
        settle(me, t.id());
        return t.id();
    }

    /** The author corrects, or writes the result of the laboratory; so does who checks. */
    @Transactional
    public void change(AppUser me, UUID id, NewTest t) {
        SiteTestQuery.Row r = open(me, id);
        NewTest same = new NewTest(id, r.projectId(), t.articleId(), t.testId(), t.day(), t.place(), t.quantity(), t.conform(), t.dueOn(), t.reference(), t.witness(), t.note(), t.values(), true, t.sureConform(), t.version(), t.labOn());
        SiteTestSettings.Kind kind = check(me, same);
        saved(jdbc.update("""
                update site_test set article_id = ?, test_id = ?, day = ?, place = ?, quantity = ?, conform = ?, due_on = ?, reference = ?, witness = ?, note = ?, lab_on = ?, back_reason = null,
                       version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ?
                """, t.articleId(), t.testId(), t.day(), blank(t.place()), t.quantity(), t.conform(), due(same, kind), blank(t.reference()), blank(t.witness()), blank(t.note()), lab(t), me.getId(), id, me.getOrgId(), t.version()));
        values(me, same);
        audit.log(r.conform() == null && t.conform() != null ? "SITE_TEST_RESULT" : "SITE_TEST_CHANGED", "site_test", id, "{}");
        settle(me, id);
    }

    /** The signed paper often comes days later, also when the report exists. */
    @Transactional
    public void addFile(Authentication auth, AppUser me, UUID id, MultipartFile f) {
        SiteTestQuery.Row r = seen(me, id);
        if (r.state() == State.CANCELLED) throw state(r);
        if (r.files().size() >= MAX_IN_ALL) throw new BusinessRuleException("SITE_TEST_FILES", "Cet essai a déjà " + MAX_IN_ALL + " fichiers.");
        keep(auth, me, id, r.projectId(), r.test(), f);
        audit.log("SITE_TEST_FILE_ADDED", "site_test", id, "{}");
    }

    /** EC5: it becomes a report, and covers its quantity from now on. */
    @Transactional
    public void accept(AppUser me, UUID id, Integer version) {
        SiteTestQuery.Row r = checker(me, id, State.TO_CHECK);
        if (version == null || version != r.version()) saved(0);
        report(me, r);
    }

    @Transactional
    public void giveBack(AppUser me, UUID id, String reason, Integer version) {
        checker(me, id, State.TO_CHECK);
        saved(jdbc.update("update site_test set back_reason = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ?", why(reason), me.getId(), id, me.getOrgId(), version));
        audit.log("SITE_TEST_GIVEN_BACK", "site_test", id, "{}");
    }

    /** Noted by mistake. A report is cancelled in « Essais », with its own reason. */
    @Transactional
    public void cancel(AppUser me, UUID id, String reason, Integer version) {
        open(me, id);
        saved(jdbc.update("update site_test set cancelled_at = now(), cancel_reason = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and report_id is null",
                why(reason), me.getId(), id, me.getOrgId(), version));
        audit.log("SITE_TEST_CANCELLED", "site_test", id, "{}");
    }

    /** No second person when the company asks for none, or when the author is one of those who check. */
    private void settle(AppUser me, UUID id) {
        SiteTestQuery.Row r = query.one(me, id);
        if (r.state() == State.TO_CHECK && r.mine() && (r.canCheck() || !settings.of(me.getOrgId()).needCheck())) report(me, r);
    }

    private void report(AppUser me, SiteTestQuery.Row r) {
        String measures = String.join(", ", r.values().stream().map(v -> v.label() + " " + SiteTestLogic.number(v.value()) + (v.unit() == null ? "" : " " + v.unit())).toList());
        String note = String.join(". ", java.util.stream.Stream.of(age(r), measures, r.place() == null ? "" : r.place(), r.note() == null ? "" : r.note()).filter(x -> !x.isBlank()).toList());
        UUID report = reports.insert(me, new QualityTests.ReportRequest(r.projectId(), r.articleId(), r.testId(), r.day(), r.conform(), r.quantity(), r.reference(), note.length() > 500 ? note.substring(0, 500) : note));
        if (!r.files().isEmpty()) jdbc.update("update quality_test set document_id = ? where id = ? and org_id = ?", r.files().getFirst(), report, me.getOrgId());
        jdbc.update("update site_test set report_id = ?, back_reason = null, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?", report, me.getId(), r.id(), me.getOrgId());
        audit.log("SITE_TEST_ACCEPTED", "site_test", r.id(), "{\"conform\":" + r.conform() + "}");
    }

    /** EC9: the report keeps the age: it is what an expert looks at first. */
    private static String age(SiteTestQuery.Row r) {
        return r.age() == null || r.age() == 0 ? "" : "Essayé au laboratoire le %td/%<tm/%<tY, à %d %s".formatted(r.labOn(), r.age(), r.age() > 1 ? "jours" : "jour");
    }

    /** Only with a result. */
    private static LocalDate lab(NewTest t) { return t.conform() == null ? null : t.labOn(); }

    // ---- Checks ----

    private SiteTestSettings.Kind check(AppUser me, NewTest t) {
        LocalDate today = SiteTestQuery.today();
        SiteTestQuery.Start start = query.start(me, t.projectId());
        if (t.articleId() == null || start.articles().stream().noneMatch(a -> a.id().equals(t.articleId()))) throw new BadRequestException("SITE_TEST_ARTICLE", "Choisissez l'article dans le bordereau actif du chantier.");
        SiteTestSettings.Kind kind = start.kinds().stream().filter(k -> k.id().equals(t.testId())).findFirst().orElseThrow(() -> new BadRequestException("SITE_TEST_KIND", "Choisissez l'essai."));
        if (t.day() == null || t.day().isAfter(today)) throw new BadRequestException("SITE_TEST_DAY", "Dites le jour de l'essai. Il ne peut pas être dans le futur.");
        if (t.day().isBefore(today.minusYears(3))) throw new BadRequestException("SITE_TEST_DAY", "Vérifiez l'année.");
        if (t.dueOn() != null && t.conform() == null && t.dueOn().isBefore(t.day())) throw new BadRequestException("SITE_TEST_DUE", "Le résultat arrive après le jour de l'essai.");
        if (t.quantity() != null && (t.quantity().signum() <= 0 || t.quantity().compareTo(BIG) > 0 || t.quantity().stripTrailingZeros().scale() > 3)) throw new BadRequestException("SITE_TEST_QUANTITY", "La quantité couverte est plus grande que zéro, 3 décimales au plus.");
        LocalDate lab = lab(t);
        if (lab != null && (lab.isBefore(t.day()) || lab.isAfter(today))) throw new BadRequestException("SITE_TEST_LAB", "Le jour du laboratoire est entre le jour de l'essai et aujourd'hui.");
        text(t.place(), 120, "Le lieu");
        text(t.reference(), 80, "Le numéro du PV");
        text(t.witness(), 80, "Le nom du témoin");
        String note = text(t.note(), 500, "La note");
        Map<UUID, SiteTestSettings.Measure> measures = kind.measures().stream().collect(Collectors.toMap(SiteTestSettings.Measure::id, m -> m));
        StringBuilder out = new StringBuilder();
        List<MeasureValue> given = t.values() == null ? List.of() : t.values();
        if (given.stream().map(MeasureValue::measureId).distinct().count() < given.size()) throw new BadRequestException("SITE_TEST_MEASURE", "Une mesure est écrite deux fois.");
        for (MeasureValue v : given) {
            SiteTestSettings.Measure m = measures.get(v.measureId());
            if (m == null) throw new BadRequestException("SITE_TEST_MEASURE", "Une mesure n'est plus dans la liste de cet essai : rechargez la page.");
            if (v.value() == null || v.value().abs().compareTo(BIG) >= 0 || v.value().stripTrailingZeros().scale() > 3) throw new BadRequestException("SITE_TEST_VALUE", "« " + m.label() + " » : un nombre, 3 décimales au plus.");
            String outside = SiteTestLogic.outside(v.value(), m.unit(), m.min(), m.max());
            if (outside != null) out.append(out.isEmpty() ? "" : " ; ").append(m.label()).append(" : ").append(outside);
        }
        String young = SiteTestLogic.tooYoung(SiteTestLogic.age(t.day(), lab), kind.resultDays());
        if (young != null) out.append(out.isEmpty() ? "" : " ; ").append("Âge de l'échantillon : ").append(young);
        if (Boolean.TRUE.equals(t.conform()) && !out.isEmpty() && (!Boolean.TRUE.equals(t.sureConform()) || note == null)) {
            throw new BusinessRuleException("SITE_TEST_OUTSIDE", out + ". Cet essai ne semble pas conforme. S'il l'est, écrivez pourquoi dans la note, puis confirmez.");
        }
        return kind;
    }

    /** EC4: two people of one site often note the same test. */
    private void twin(AppUser me, NewTest t) {
        record Noted(String who, String place, BigDecimal quantity) {}
        List<Noted> same = jdbc.query("""
                select coalesce(u.full_name, u.email), s.place, s.quantity from site_test s join app_user u on u.id = s.created_by left join quality_test q on q.id = s.report_id
                 where s.org_id = ? and s.project_id = ? and s.article_id = ? and s.test_id = ? and s.day = ? and s.cancelled_at is null and q.cancelled_at is null order by s.created_at
                """, (rs, n) -> new Noted(rs.getString(1), rs.getString(2), rs.getBigDecimal(3)), me.getOrgId(), t.projectId(), t.articleId(), t.testId(), t.day())
                .stream().filter(x -> SiteTestLogic.looksTheSame(x.place(), x.quantity(), blank(t.place()), t.quantity())).toList();
        if (!same.isEmpty()) {
            Noted x = same.getFirst();
            throw new BusinessRuleException("SITE_TEST_TWIN", "Le même essai de ce jour est déjà noté par " + x.who() + (x.place() == null ? "" : " (" + x.place() + ")") + ". Si c'est un autre essai, confirmez.");
        }
    }

    /** Only while the result is awaited. */
    private static LocalDate due(NewTest t, SiteTestSettings.Kind kind) {
        return t.conform() != null ? null : t.dueOn() != null ? t.dueOn() : t.day().plusDays(kind.resultDays());
    }

    private void values(AppUser me, NewTest t) {
        List<MeasureValue> given = t.values() == null ? List.of() : t.values();
        jdbc.update("delete from site_test_value where site_test_id = ? and org_id = ? and measure_id <> all (?)", t.id(), me.getOrgId(), given.stream().map(MeasureValue::measureId).toArray(UUID[]::new));
        for (MeasureValue v : given) {
            jdbc.update("insert into site_test_value (site_test_id, measure_id, org_id, value) values (?, ?, ?, ?) on conflict (site_test_id, measure_id) do update set value = excluded.value", t.id(), v.measureId(), me.getOrgId(), v.value());
        }
    }

    private SiteTestQuery.Row seen(AppUser me, UUID id) {
        jdbc.queryForList("select id from site_test where id = ? and org_id = ? for no key update", UUID.class, id, me.getOrgId());
        SiteTestQuery.Row r = query.one(me, id);
        if (!r.mine() && !r.canCheck()) throw new AccessDeniedException("Site test: " + id);
        return r;
    }

    private SiteTestQuery.Row open(AppUser me, UUID id) {
        SiteTestQuery.Row r = seen(me, id);
        if (r.state() == State.REPORT || r.state() == State.CANCELLED) throw state(r);
        return r;
    }

    private SiteTestQuery.Row checker(AppUser me, UUID id, State needed) {
        SiteTestQuery.Row r = seen(me, id);
        if (!r.canCheck()) throw new AccessDeniedException("Site test: " + id);
        if (r.state() != needed) throw state(r);
        return r;
    }

    private static BusinessRuleException state(SiteTestQuery.Row r) {
        return new BusinessRuleException("SITE_TEST_STATE", "Cet essai est « " + SiteTestLogic.word(r.state()) + " » : ce changement n'est plus possible." + (r.state() == State.REPORT ? " Annulez d'abord son PV dans « Essais »." : ""));
    }

    private void keep(Authentication auth, AppUser me, UUID id, UUID project, String test, MultipartFile f) {
        UUID doc = papers.keep(auth, project, "04_QUAL.ESSAIS", "Essai : " + test, DocType.PHOTO, f);
        jdbc.update("insert into site_test_file (document_id, site_test_id, org_id, created_by) values (?, ?, ?, ?)", doc, id, me.getOrgId(), me.getId());
    }

    private static String why(String s) {
        String t = text(s, 300, "La raison");
        if (t == null || t.length() < 3) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi, en quelques mots.");
        return t;
    }

    private static String text(String s, int max, String name) {
        String t = blank(s);
        if (t != null && t.length() > max) throw new BadRequestException("TEXT_TOO_LONG", name + " : " + max + " caractères au plus.");
        return t;
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void saved(int rows) {
        if (rows == 0) throw new BusinessRuleException("SITE_TEST_OLD_VERSION", "Une autre personne vient de changer cet essai. Rechargez la page, puis recommencez.");
    }
}
