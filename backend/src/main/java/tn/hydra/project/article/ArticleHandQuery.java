package tn.hydra.project.article;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.project.article.ArticleMatchQuery.Uses;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T91 (docs/modules/project/articles-a-la-main.md): what the screen needs to add, remove or stop an article of one version. Read again each time, nothing is stored. */
@Service
public class ArticleHandQuery {

    /** A series of this version, with the number proposed for its next article (null: none is clear). */
    public record Section(List<String> path, int articles, String nextNo) {}

    /** What the page shows beside a line. uses: only what is recorded; stoppedOn, stopReason: null when it is not stopped. */
    public record Mark(UUID lineId, UUID articleId, boolean provisional, LocalDate stoppedOn, String stopReason, Uses uses) {}

    /**
     * The money of this version, HT, without the provisional prices. before: the active version when this one is a draft, else null. initial: the first version
     * that was active. percent: the change against the initial amount; over: it reaches the limit, so an avenant is needed.
     */
    public record Change(BigDecimal amount, BigDecimal before, BigDecimal initial, BigDecimal percent, BigDecimal limit, boolean over, int provisional,
                         BigDecimal provisionalAmount, int added, int removed, int changed) {

        /** How many articles moved, without what they are worth. */
        Change withoutAmounts() { return new Change(null, null, null, null, limit, false, provisional, null, added, removed, changed); }
    }

    /** draftId, draftLabel: the draft that receives a change asked on the active version; null when HYDRA will prepare one. */
    public record Page(UUID versionId, String status, UUID draftId, String draftLabel, List<Section> sections, List<Mark> marks, Change change) {

        Page withoutAmounts() { return new Page(versionId, status, draftId, draftLabel, sections, marks, change.withoutAmounts()); }
    }

    record Version(UUID id, int no, String label, String status) {}

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JdbcTemplate jdbc;

    public ArticleHandQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The caller has checked that the person sees the chantier. */
    @Transactional(readOnly = true)
    public Page page(UUID org, UUID project, UUID versionId) {
        Version v = version(org, project, versionId);
        Version draft = "ACTIVE".equals(v.status()) ? draftOf(org, project, v) : null;
        return new Page(v.id(), v.status(), draft == null ? null : draft.id(), draft == null ? null : draft.label(), sections(org, v.id()), marks(org, v.id()),
                change(org, project, v));
    }

    Version version(UUID org, UUID project, UUID id) {
        return versions(org, project).stream().filter(v -> v.id().equals(id)).findFirst()
                .orElseThrow(() -> new BusinessRuleException("VERSION_NOT_FOUND", "Version introuvable : rechargez la page."));
    }

    /** The versions of the chantier, the newest first. */
    List<Version> versions(UUID org, UUID project) {
        return jdbc.query("select id, version_no, label, status from bordereau_version where org_id = ? and project_id = ? order by version_no desc, created_at desc",
                (rs, n) -> new Version(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4)), org, project);
    }

    /** The newest draft that comes after the active version; an older one that was left aside does not count. */
    Version draftOf(UUID org, UUID project, Version active) {
        return versions(org, project).stream().filter(x -> "DRAFT".equals(x.status()) && x.no() > active.no()).findFirst().orElse(null);
    }

    private List<Section> sections(UUID org, UUID version) {
        Map<List<String>, List<String>> numbers = new LinkedHashMap<>();
        Map<List<String>, Integer> count = new LinkedHashMap<>();
        jdbc.query("select section_path, article_no, article_id is not null from bordereau_line where org_id = ? and version_id = ? order by sort_order, id", rs -> {
            List<String> path = Arrays.asList((String[]) rs.getArray(1).getArray());
            numbers.computeIfAbsent(path, k -> new ArrayList<>()).add(rs.getString(2));
            count.merge(path, rs.getBoolean(3) ? 1 : 0, Integer::sum);
        }, org, version);
        return numbers.entrySet().stream().filter(e -> !e.getKey().isEmpty()).map(e -> new Section(e.getKey(), count.get(e.getKey()), ArticleNumbers.next(e.getValue()))).toList();
    }

    private List<Mark> marks(UUID org, UUID version) {
        return jdbc.query("""
                select l.id, l.article_id, l.provisional, a.stopped_at, a.stop_reason, u.used, u.billed, u.laid, u.expenses, u.contracts
                  from bordereau_line l join project_article a on a.id = l.article_id join project_article_use u on u.article_id = a.id
                 where l.org_id = ? and l.version_id = ? order by l.sort_order, l.id
                """, (rs, n) -> new Mark(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBoolean(3), day(rs.getTimestamp(4)), rs.getString(5),
                new Uses(rs.getBoolean(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getInt(9), rs.getInt(10))), org, version);
    }

    private Change change(UUID org, UUID project, Version v) {
        List<Version> all = versions(org, project);
        Version active = all.stream().filter(x -> "ACTIVE".equals(x.status())).findFirst().orElse(null);
        Version first = all.stream().filter(x -> !"DRAFT".equals(x.status())).reduce((a, b) -> b).orElse(null);       // the oldest one
        BigDecimal limit = jdbc.queryForObject("select amendment_alert_rate from project where id = ? and org_id = ?", BigDecimal.class, project, org);
        BigDecimal amount = amount(org, v.id(), false), initial = first == null ? null : amount(org, first.id(), false);
        BigDecimal percent = initial == null || initial.signum() == 0 ? null
                : amount.subtract(initial).multiply(HUNDRED).divide(initial, 2, RoundingMode.HALF_UP);
        boolean over = percent != null && limit != null && percent.abs().compareTo(limit) >= 0 && percent.signum() != 0;
        Integer provisional = jdbc.queryForObject("select count(*) from bordereau_line where org_id = ? and version_id = ? and provisional", Integer.class, org, v.id());
        int[] diff = {0, 0, 0};
        boolean draft = "DRAFT".equals(v.status()) && active != null;
        if (draft) {
            jdbc.query("""
                    select count(*) filter (where o.id is null), count(*) filter (where n.id is null),
                           count(*) filter (where o.id is not null and n.id is not null and (n.quantity, n.unit_price, n.provisional, n.designation, n.article_no)
                                                  is distinct from (o.quantity, o.unit_price, o.provisional, o.designation, o.article_no))
                      from (select * from bordereau_line where org_id = ? and version_id = ? and article_id is not null) n
                      full join (select * from bordereau_line where org_id = ? and version_id = ? and article_id is not null) o on o.article_id = n.article_id
                    """, rs -> { for (int i = 0; i < 3; i++) diff[i] = rs.getInt(i + 1); }, org, v.id(), org, active.id());
        }
        return new Change(amount, draft ? amount(org, active.id(), false) : null, initial, percent, limit, over, provisional == null ? 0 : provisional,
                amount(org, v.id(), true), diff[0], diff[1], diff[2]);
    }

    /** Each line rounded to the millime, then added, like the market. */
    private BigDecimal amount(UUID org, UUID version, boolean provisional) {
        return jdbc.queryForObject("select coalesce(sum(round(quantity * unit_price, 3)), 0) from bordereau_line where org_id = ? and version_id = ? and provisional = ?",
                BigDecimal.class, org, version, provisional);
    }

    private static LocalDate day(Timestamp t) { return t == null ? null : t.toInstant().atZone(TUNIS).toLocalDate(); }
}
