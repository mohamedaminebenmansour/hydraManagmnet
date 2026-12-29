package tn.hydra.field.plan;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T228, T235 (docs/modules/field/semaine.md): the week of a chantier, read. What was promised, what the entries of the site say, what was kept. */
@Service
public class WeekPlan {

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    public record Choice(UUID id, String name) {}

    public record Article(UUID id, String label, String unit) {}

    /** who: the team or the subcontractor, null = nobody said. written: the quantity that the entries of these days say for this article, in the same unit. mayAnswer: this person says « fait ». */
    public record Task(UUID id, String what, UUID articleId, UUID teamId, UUID contractId, String who, int days, BigDecimal quantity, String uom, BigDecimal written,
                       String missing, UUID missingBy, String missingByName, String result, String cause, String resultBy, OffsetDateTime resultAt, int version, boolean mayAnswer) {}

    /** promised: the tasks that have an answer. kept: those that are done. */
    public record Kept(LocalDate week, long promised, long kept) {}

    public record Cause(String label, long times) {}

    /** sees: what HYDRA already knows and that can stop the work. left: tasks of the week before that are not done and not taken again yet. */
    public record Page(List<Choice> sites, UUID projectId, LocalDate week, LocalDate to, List<Task> tasks, List<WeekBlocks.Block> sees, long left, List<Kept> kept, List<Cause> causes, boolean mayWrite,
                       List<Choice> teams, List<Choice> contracts, List<Choice> people, List<Article> articles, List<String> causeList) {}

    /** The tasks of one day that wait, for « Accueil ». empty: chantiers that wrote a week in the last four ones and not yet this one, for who writes it. */
    public record Today(LocalDate day, List<Due> tasks, List<Choice> empty) {}

    public record Due(UUID projectId, String site, LocalDate week, String what, String who, String missing) {}

    private final JdbcTemplate jdbc;
    private final WeekBlocks blocks;
    private final CompanyLists lists;

    public WeekPlan(JdbcTemplate jdbc, WeekBlocks blocks, CompanyLists lists) {
        this.jdbc = jdbc;
        this.blocks = blocks;
        this.lists = lists;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID projectId, LocalDate asked) {
        LocalDate week = monday(asked);
        List<Choice> sites = sites(me);
        UUID site = projectId == null ? (sites.isEmpty() ? null : sites.getFirst().id()) : site(me, projectId);
        if (site == null) return new Page(sites, null, week, week.plusDays(6), List.of(), List.of(), 0, List.of(), List.of(), false, List.of(), List.of(), List.of(), List.of(), List.of());
        boolean may = may(me, site, "FIELD_CHECK");
        List<Task> tasks = tasks(me, site, week, may);
        Long left = jdbc.queryForObject(LEFT, Long.class, me.getOrgId(), site, Date.valueOf(week.minusWeeks(1)));
        return new Page(sites, site, week, week.plusDays(6), tasks, blocks.of(me, site, week, week.plusDays(6)), left == null ? 0 : left, kept(me.getOrgId(), site, week), causes(me.getOrgId(), site, week), may,
                may ? jdbc.query("select id, name from site_team where org_id = ? and project_id = ? and archived_at is null order by name", CHOICE, me.getOrgId(), site) : List.of(),
                may ? jdbc.query("select c.id, coalesce(y.name, 'Sous-traitant') || coalesce(' — ' || c.reference, '') from sub_contract c join party y on y.id = c.party_id where c.org_id = ? and c.project_id = ? order by 2",
                        CHOICE, me.getOrgId(), site) : List.of(),
                may ? jdbc.query("select u.id, coalesce(u.full_name, u.email) from project_member m join app_user u on u.id = m.user_id where m.project_id = ? and u.org_id = ? and u.is_active order by 2", CHOICE, site, me.getOrgId()) : List.of(),
                may ? jdbc.query("select article_key::uuid, min(article_label), min(unit) from bordereau_article where org_id = ? and project_id = ? and not stopped group by article_key order by min(sort_order)",
                        (rs, i) -> new Article(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), me.getOrgId(), site) : List.of(),
                lists.active(me.getOrgId(), CompanyLists.Kind.WEEK_CAUSE).stream().map(CompanyLists.Item::label).toList());
    }

    static final String LEFT = """
            select count(*) from site_week_task t where t.org_id = ? and t.project_id = ? and t.week = ? and t.result is distinct from 'DONE'
               and not exists (select 1 from site_week_task c where c.copied_from = t.id)
            """;

    private List<Task> tasks(AppUser me, UUID site, LocalDate week, boolean may) {
        return jdbc.query("""
                select t.*, coalesce(g.name, y.name) as who, coalesce(m.full_name, m.email) as missing_name, coalesce(r.full_name, r.email) as result_name,
                       (g.chief_id = ? or g.deputy_id = ?) as leads,
                       (select sum(coalesce(e.done_quantity, e.quantity)) from site_entry e
                         where e.org_id = t.org_id and e.project_id = t.project_id and e.kind = 'WORK' and e.status <> 'REFUSED' and e.asked_article_id = t.article_id and coalesce(e.done_uom, e.uom) = t.uom
                           and e.captured_at >= t.week::timestamp at time zone 'Africa/Tunis' and e.captured_at < (t.week + 7)::timestamp at time zone 'Africa/Tunis'
                           and not exists (select 1 from site_entry c where c.corrects_id = e.id and c.status <> 'REFUSED') and not e.cancels) as written
                  from site_week_task t
                  left join site_team g on g.id = t.team_id left join sub_contract k on k.id = t.contract_id left join party y on y.id = k.party_id
                  left join app_user m on m.id = t.missing_by left join app_user r on r.id = t.result_by
                 where t.org_id = ? and t.project_id = ? and t.week = ? order by t.created_at, t.id
                """, (rs, i) -> new Task(rs.getObject("id", UUID.class), rs.getString("what"), rs.getObject("article_id", UUID.class), rs.getObject("team_id", UUID.class), rs.getObject("contract_id", UUID.class),
                rs.getString("who"), rs.getInt("days"), rs.getBigDecimal("quantity"), rs.getString("uom"), rs.getBigDecimal("written"), rs.getString("missing"), rs.getObject("missing_by", UUID.class),
                rs.getString("missing_name"), rs.getString("result"), rs.getString("cause"), rs.getString("result_name"), rs.getObject("result_at", OffsetDateTime.class), rs.getInt("version"), may || rs.getBoolean("leads")),
                me.getId(), me.getId(), me.getOrgId(), site, Date.valueOf(week));
    }

    /** The last eight weeks that have an answer, this one included. */
    private List<Kept> kept(UUID org, UUID site, LocalDate week) {
        return jdbc.query("""
                select week, count(*), count(*) filter (where result = 'DONE') from site_week_task where org_id = ? and project_id = ? and result is not null and week between ? and ? group by week order by week
                """, (rs, i) -> new Kept(rs.getDate(1).toLocalDate(), rs.getLong(2), rs.getLong(3)), org, site, Date.valueOf(week.minusWeeks(7)), Date.valueOf(week));
    }

    private List<Cause> causes(UUID org, UUID site, LocalDate week) {
        return jdbc.query("select cause, count(*) from site_week_task where org_id = ? and project_id = ? and cause is not null and week between ? and ? group by cause order by 2 desc, 1 limit 5",
                (rs, i) -> new Cause(rs.getString(1), rs.getLong(2)), org, site, Date.valueOf(week.minusWeeks(7)), Date.valueOf(week));
    }

    /** What is promised today: for who checks the chantier, and for who leads the team. */
    @Transactional(readOnly = true)
    public Today today(AppUser me) { return today(me, LocalDate.now(TUNIS)); }

    Today today(AppUser me, LocalDate day) {
        LocalDate week = monday(day);
        List<Choice> empty = jdbc.query("""
                select p.id, p.name from project p where p.org_id = ? and p.status = 'ACTIF' and hydra_has_permission(?, 'FIELD_CHECK') and hydra_sees_project(p.id, ?, 'FIELD_CHECK')
                   and exists (select 1 from site_week_task t where t.project_id = p.id and t.org_id = p.org_id and t.week >= ? and t.week < ?)
                   and not exists (select 1 from site_week_task t where t.project_id = p.id and t.org_id = p.org_id and t.week = ?) order by p.name limit 5
                """, CHOICE, me.getOrgId(), me.getId(), me.getId(), Date.valueOf(week.minusWeeks(4)), Date.valueOf(week), Date.valueOf(week));
        return new Today(day, jdbc.query("""
                select t.project_id, p.name, t.week, t.what, coalesce(g.name, y.name), t.missing from site_week_task t join project p on p.id = t.project_id
                  left join site_team g on g.id = t.team_id left join sub_contract k on k.id = t.contract_id left join party y on y.id = k.party_id
                 where t.org_id = ? and t.week = ? and t.result is null and (t.days & ?) > 0 and p.status = 'ACTIF' and hydra_sees_project(p.id, ?, 'SITE_DAY_READ')
                   and (g.chief_id = ? or g.deputy_id = ? or hydra_has_permission(?, 'FIELD_CHECK') or t.team_id is null and hydra_has_permission(?, 'FIELD_CREATE'))
                 order by t.missing is null, p.name, t.created_at limit 20
                """, (rs, i) -> new Due(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getString(6)),
                me.getOrgId(), Date.valueOf(week), 1 << (day.getDayOfWeek().getValue() - 1), me.getId(), me.getId(), me.getId(), me.getId(), me.getId()), empty);
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, UUID projectId, LocalDate asked) {
        Page p = page(me, projectId, asked);
        List<Object[]> rows = new ArrayList<>();
        for (Task t : p.tasks()) rows.add(new Object[] {t.what(), t.who(), days(t.days()), t.quantity(), t.uom(), t.written(), t.missing(), t.missingByName(),
                t.result() == null ? "" : switch (t.result()) { case "DONE" -> "Fait"; case "PART" -> "En partie"; default -> "Pas fait"; }, t.cause()});
        return ExcelTable.write("Semaine du " + p.week(), new String[] {"Travail", "Qui", "Jours", "Quantité prévue", "Unité", "Quantité des saisies", "Il manque", "Qui s'en occupe", "Résultat", "Cause"}, rows);
    }

    static String days(int bits) {
        String[] names = {"lun.", "mar.", "mer.", "jeu.", "ven.", "sam.", "dim."};
        List<String> out = new ArrayList<>();
        for (int i = 0; i < 7; i++) if ((bits & 1 << i) != 0) out.add(names[i]);
        return String.join(" ", out);
    }

    static LocalDate monday(LocalDate day) { return (day == null ? LocalDate.now(TUNIS) : day).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); }

    public List<Choice> sites(AppUser me) {
        return jdbc.query("select p.id, p.name from project p where p.org_id = ? and p.status = 'ACTIF' and hydra_sees_project(p.id, ?, 'SITE_DAY_READ') order by p.name", CHOICE, me.getOrgId(), me.getId());
    }

    public UUID site(AppUser me, UUID projectId) {
        return jdbc.queryForList("select id from project where id = ? and org_id = ? and hydra_sees_project(id, ?, 'SITE_DAY_READ')", UUID.class, projectId, me.getOrgId(), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable."));
    }

    /** On this chantier, and with this right: a member of the chantier sees it whatever the right. */
    public boolean may(AppUser me, UUID site, String right) { return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, ?) and hydra_has_permission(?, ?)", Boolean.class, site, me.getId(), right, me.getId(), right)); }

    private static final org.springframework.jdbc.core.RowMapper<Choice> CHOICE = (rs, i) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2));
}
