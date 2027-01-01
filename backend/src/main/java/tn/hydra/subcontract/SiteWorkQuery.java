package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.place.RockDue;
import tn.hydra.subcontract.AccountQuery.Line;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * T114 (docs/modules/field/feuille-du-jour.md QT1 to QT4): what the site accepted for a subcontractor, by line of his contract, so nobody types it again.
 * It is a proposal: the person who writes the attachement takes it or not.
 */
@Component
public class SiteWorkQuery {

    /** done: the cumul of this subcontractor, opening position included; unnamed: accepted for the article, nobody said who did it. Null = nothing to say. */
    public record Site(BigDecimal done, BigDecimal unnamed) {}

    static final Site NOTHING = new Site(null, null);

    /** Accepted on site and on no validated attachement yet; null when nothing waits. */
    static BigDecimal more(Map<UUID, Site> onSite, AccountQuery.Line l) {
        BigDecimal seen = onSite.getOrDefault(l.id(), NOTHING).done(), more = seen == null ? BigDecimal.ZERO : seen.subtract(l.done());
        return more.signum() > 0 ? more : null;
    }

    private record Accepted(UUID article, String unit, BigDecimal named, BigDecimal unnamed) {}

    private final JdbcTemplate jdbc;
    private final RockDue rocks;

    public SiteWorkQuery(JdbcTemplate jdbc, RockDue rocks) {
        this.rocks = rocks;
        this.jdbc = jdbc;
    }

    /** Only the lines alone on their article, in the same unit: two lines on one article cannot be told apart (QT3). */
    Map<UUID, Site> of(AppUser me, Header h, List<Line> lines, LocalDate end) {
        LocalDate start = start(me, h);
        RockDue.Due rock = rocks.of(me.getOrgId(), h.projectId(), RockDue.Side.SUB, h.id(), start, end);
        Date from = start == null ? null : Date.valueOf(start);
        List<Accepted> accepted = jdbc.query("""
                select w.article_id, w.done_uom, sum(w.done_quantity) filter (where w.contract_id = ?), sum(w.done_quantity) filter (where w.contract_id is null)
                  from site_work_done w
                 where w.org_id = ? and w.project_id = ? and w.article_id in (select l.article_id from sub_contract_line l where l.org_id = ? and l.contract_id = ?)
                   and (w.captured_at at time zone 'Africa/Tunis')::date <= ?
                   and (?::date is null or (w.captured_at at time zone 'Africa/Tunis')::date > ?::date)
                 group by w.article_id, w.done_uom
                """, (rs, n) -> new Accepted(rs.getObject(1, UUID.class), unit(rs.getString(2)), rs.getBigDecimal(3), rs.getBigDecimal(4)),
                h.id(), me.getOrgId(), h.projectId(), me.getOrgId(), h.id(), Date.valueOf(end), from, from);
        if (accepted.isEmpty() && (rock.price() == null || rock.rock() == null || rock.rock().signum() == 0)) return Map.of();
        Map<UUID, BigDecimal> opening = new HashMap<>();
        if (start != null) {
            jdbc.query("""
                    select l.contract_line_id, sum(l.quantity) from sub_attachment_line l join sub_attachment a on a.id = l.attachment_id
                     where a.org_id = ? and a.contract_id = ? and a.opening and a.archived_at is null group by l.contract_line_id
                    """, rs -> { opening.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2)); }, me.getOrgId(), h.id());
        }
        Map<UUID, Site> out = new HashMap<>();
        for (Line l : lines) {
            if (l.articleId() == null || lines.stream().filter(x -> l.articleId().equals(x.articleId())).count() > 1) continue;
            BigDecimal named = null, unnamed = null;
            if (rock.price() != null && l.articleId().equals(rock.price().article())) {                  // T401: only the rock that the client accepted
                if (rock.rock() != null) out.put(l.id(), new Site(rock.rock().add(opening.getOrDefault(l.id(), BigDecimal.ZERO)), null));
                continue;
            }
            for (Accepted a : accepted) {
                if (!l.articleId().equals(a.article()) || !unit(l.unit()).equals(a.unit())) continue;
                named = sum(named, a.named());
                unnamed = sum(unnamed, a.unnamed());
            }
            if (named != null && rock.price() != null && l.articleId().equals(rock.price().dig())) {
                if (rock.off() == null) continue;                                                           // no figure is better than the metres paid twice
                named = named.subtract(rock.off());
            }
            if (named != null) named = named.add(opening.getOrDefault(l.id(), BigDecimal.ZERO));
            if (named != null || unnamed != null) out.put(l.id(), new Site(named, unnamed));
        }
        return out;
    }

    private LocalDate start(AppUser me, Header h) {
        return jdbc.queryForObject("select max(period_end) from sub_attachment where org_id = ? and contract_id = ? and opening and archived_at is null", LocalDate.class, me.getOrgId(), h.id());
    }

    /** T401: the rock that this contract pays until this day. */
    RockDue.Due rock(AppUser me, Header h, LocalDate end) { return rocks.of(me.getOrgId(), h.projectId(), RockDue.Side.SUB, h.id(), start(me, h), end); }

    /** « ML », « ml » and « m » are the same; « M³ » and « m3 » too. */
    public static String unit(String u) {
        String s = u == null ? "" : Normalizer.normalize(u, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return "ml".equals(s) ? "m" : s;
    }

    private static BigDecimal sum(BigDecimal a, BigDecimal b) {
        return a == null ? b : b == null ? a : a.add(b);
    }
}
