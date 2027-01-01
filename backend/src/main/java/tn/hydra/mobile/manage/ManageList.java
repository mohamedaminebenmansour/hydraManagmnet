package tn.hydra.mobile.manage;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.home.HomeMoneyQuery;
import tn.hydra.place.Evening;
import tn.hydra.process.DecisionQuery;
import tn.hydra.process.DecisionQuery.Decision;
import tn.hydra.user.AppUser;
import tn.hydra.warning.WarningQuery;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * T382 (docs/modules/gestion-telephone.md GT1 to GT8): what the conducteur and the gérant read on their phone. The same items, the same figures and the same rights as the pages of the office:
 * nothing is calculated here a second time. What the phone cannot decide alone is counted, and opened at the office.
 */
@Service
public class ManageList {

    /** lines: of an order, read before the decision. looks: codes of what to check first. canApprove false: a paper is wanted and is not there. insteadOf: the gérant sees the step of somebody else. seal: what this person read; the decision is refused when it changed. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Step(UUID id, String type, String who, BigDecimal amount, String what, String invoice, String site, String askedBy, Instant since, boolean late, List<String> looks, String note, String work, List<OrderLine> lines,
                       boolean photo, boolean paper, boolean canApprove, String insteadOf, String seal) {}

    public record OrderLine(String label, BigDecimal quantity, String unit, BigDecimal price) {}

    /** A photo of today. */
    public record Photo(UUID id, String site, String what, String who, Instant at) {}

    /** of: the whole, when the figure is a part of it. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Figure(String code, BigDecimal value, Integer of) {}

    /** office: how many more wait, that only the office can decide. warnings (T385): three at most, the ones of « Accueil ». */
    public record Page(List<Step> steps, List<ManageWorks.Work> works, int office, List<Figure> figures, List<Photo> photos, List<WarningQuery.Warning> warnings) {}

    /** What is decided where the work is, by a visa. To send a request or to pay stays at the office. */
    private static final String VISA = "APPROVE";
    private static final int PHOTOS = 24;

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery people;
    private final DecisionQuery decisions;
    private final ManageWorks works;
    private final Evening evening;
    private final HomeMoneyQuery money;
    private final WarningQuery warnings;

    public ManageList(JdbcTemplate jdbc, SiteEntryQuery people, DecisionQuery decisions, ManageWorks works, Evening evening, HomeMoneyQuery money, WarningQuery warnings) {
        this.warnings = warnings;
        this.jdbc = jdbc;
        this.people = people;
        this.decisions = decisions;
        this.works = works;
        this.evening = evening;
        this.money = money;
    }

    @Transactional(readOnly = true)
    public Page read(Authentication auth) {
        AppUser me = people.me(auth);
        DecisionQuery.DecisionPage all = decisions.page(auth, null, 0, 50);
        List<Step> steps = all.items().stream().filter(d -> VISA.equals(d.act())).map(d -> step(me, d)).toList();
        ManageWorks.Waiting waiting = works.waiting(auth, me);
        int office = (int) all.total() - steps.size() + waiting.office();
        return new Page(steps, waiting.works(), office, figures(auth, me, all, waiting), photos(me), warnings.page(auth).items());
    }

    /** The step as it is now, or null when it does not wait for this person any more. */
    Decision now(Authentication auth, UUID step) {
        return decisions.page(auth, null, 0, 50).items().stream().filter(d -> d.stepInstanceId().equals(step) && VISA.equals(d.act())).findFirst().orElse(null);
    }

    Step step(AppUser me, Decision d) {
        List<OrderLine> lines = !"PURCHASE_ORDER".equals(d.subjectType()) ? null : jdbc.query("""
                select i.name, l.qty_ordered, l.uom, l.unit_price from purchase_order_line l join stock_item i on i.id = l.item_id where l.purchase_order_id = ? and l.org_id = ? order by l.created_at, l.id limit 50
                """, (rs, n) -> new OrderLine(rs.getString(1), rs.getBigDecimal(2), rs.getString(3), rs.getBigDecimal(4)), d.subjectId(), me.getOrgId());
        return new Step(d.stepInstanceId(), switch (d.subjectType()) { case "CASH_MOVEMENT" -> "PAYMENT"; case "PURCHASE_ORDER" -> "ORDER"; default -> "REQUEST"; }, d.who(), d.amount(), d.what(), d.invoice(), d.projectName(), d.askedBy(), d.since(), d.late(),
                d.looks(), d.note(), d.work(), lines, d.paper() != null && d.paper().image(), d.hasPaper(), d.canApprove(), d.insteadOf(), seal(d.who(), d.amount(), d.what(), d.invoice(), d.looks(), d.canApprove(), lines == null ? null : lines.stream().map(l -> seal(l.label(), l.quantity(), l.unit(), l.price())).toList()));
    }

    private List<Figure> figures(Authentication auth, AppUser me, DecisionQuery.DecisionPage all, ManageWorks.Waiting waiting) {
        List<Figure> out = new ArrayList<>();
        if (may(auth, "SITE_DAY_READ")) {
            Evening.Report day = evening.read(me, null);
            out.add(new Figure("SILENT", BigDecimal.valueOf(day.silent()), day.total()));
        }
        out.add(new Figure("WORKS", BigDecimal.valueOf(waiting.works().size() + waiting.office()), null));
        out.add(new Figure("LATE", BigDecimal.valueOf(all.late()), (int) all.total()));
        if (may(auth, "CASH_READ")) {
            HomeMoneyQuery.Money m = money.read(auth, me, null, null);
            if (m.banks() != null) out.add(new Figure("BANKS", m.banks(), null));
        }
        return out;
    }

    /** Of today, as the pages of the office show them: never a ticket of the box, never a paper. */
    private List<Photo> photos(AppUser me) {
        return jdbc.query("""
                select m.id, p.name, coalesce((select min(b.article_label) from bordereau_article b where b.org_id = e.org_id and b.project_id = e.project_id and b.article_key = e.asked_article_id::text), e.note, ''), coalesce(u.full_name, u.email), e.captured_at
                  from site_entry e join site_media m on m.entry_id = e.id and m.kind = 'PHOTO' join project p on p.id = e.project_id join app_user u on u.id = e.author_id
                 where e.org_id = ? and e.status <> 'REFUSED' and e.kind not in ('CASH', 'PAPER') and (e.captured_at at time zone 'Africa/Tunis')::date = (now() at time zone 'Africa/Tunis')::date
                   and hydra_sees_project(e.project_id, ?, 'SITE_DAY_READ') and (e.kind = 'WORK' or e.author_id = ? or hydra_can_check_entry(e.project_id, e.kind, ?))
                 order by e.captured_at desc, m.created_at, m.id limit ?
                """, (rs, i) -> new Photo(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), me.getOrgId(), me.getId(), me.getId(), me.getId(), PHOTOS);
    }

    static boolean may(Authentication auth, String right) { return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).anyMatch(("PERM_" + right)::equals); }

    /** Who took the decision meanwhile, or null. */
    String decidedBy(String sql, UUID id, UUID org) {
        try {
            return jdbc.queryForObject(sql, String.class, id, org);
        } catch (EmptyResultDataAccessException x) {
            return null;
        }
    }

    /** Short proof of what was on the screen. Amounts that are equal give the same proof, however they are written. */
    static String seal(Object... seen) {
        StringBuilder all = new StringBuilder();
        for (Object o : seen) all.append(o instanceof BigDecimal b ? b.stripTrailingZeros().toPlainString() : String.valueOf(o)).append('\u0001');
        try {
            return HexFormat.of().formatHex(Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(all.toString().getBytes(StandardCharsets.UTF_8)), 8));
        } catch (NoSuchAlgorithmException x) {
            throw new IllegalStateException(x);
        }
    }
}
