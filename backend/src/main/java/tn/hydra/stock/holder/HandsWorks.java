package tn.hydra.stock.holder;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.stock.holder.HandsQuery.Row;

/**
 * T41 (docs/modules/stock/donne-et-pose.md GL1, GL3, GL4): the lines that make « Posé », what is still to lay, and whose hands the difference may be in.
 */
@Component
public class HandsWorks {

    /** One line of his contract: quantity validated × perUnit = laid. contracted: with the amendments. */
    public record Work(UUID contractId, String contract, String article, String unit, BigDecimal contracted, BigDecimal quantity, BigDecimal perUnit, BigDecimal laid, LocalDate until) {}

    /** toLay: what the rest of his contract still needs. tooMuch: what he holds above it, null when it cannot be compared. lend: another subcontractor of this chantier with the opposite gap. */
    public record Detail(UUID itemId, List<Work> works, BigDecimal toLay, BigDecimal tooMuch, List<Lend> lends) {}

    public record Lend(UUID holderId, String party, BigDecimal quantity) {}

    private record Line(UUID item, Work work, BigDecimal exact) {}

    private final JdbcTemplate jdbc;

    public HandsWorks(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** mine: his materials. all: every account of the same chantier. */
    List<Detail> of(UUID org, UUID project, UUID party, List<Row> mine, List<Row> all) {
        // The same lines as the view sub_hands: every line whose article has a need written, on his contracts of this chantier.
        List<Line> lines = jdbc.query("""
                select n.item_id, c.id, c.reference, coalesce(nullif(l.code, '') || ' ', '') || l.designation, l.unit,
                       l.quantity + coalesce((select sum(d.quantity_delta) from sub_amendment_line d where d.contract_line_id = l.id), 0), coalesce(w.quantity, 0), n.per_unit, w.until
                  from sub_contract c join sub_contract_line l on l.contract_id = c.id
                  join item_need n on n.org_id = c.org_id and n.project_id = c.project_id and n.article_id = l.article_id
                  left join lateral (select sum(al.quantity) as quantity, max(t.period_end) as until from sub_attachment_line al join sub_attachment t on t.id = al.attachment_id
                                      where al.contract_line_id = l.id and t.status = 'VALIDATED' and t.archived_at is null and not t.opening) w on true
                 where c.org_id = ? and c.project_id = ? and c.party_id = ? and c.archived_at is null and n.per_unit is not null
                 order by c.reference, l.position
                """, (rs, i) -> new Line(rs.getObject(1, UUID.class), new Work(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7),
                rs.getBigDecimal(8), null, rs.getObject(9, LocalDate.class)), rs.getBigDecimal(7).multiply(rs.getBigDecimal(8))), org, project, party);
        return mine.stream().map(r -> detail(r, lines.stream().filter(l -> l.item().equals(r.itemId())).toList(), all)).toList();
    }

    private static Detail detail(Row r, List<Line> lines, List<Row> all) {
        List<Work> works = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO, before = BigDecimal.ZERO.setScale(3), toLay = BigDecimal.ZERO;
        for (Line l : lines) {
            sum = sum.add(l.exact());
            BigDecimal upTo = sum.setScale(3, RoundingMode.HALF_UP);            // the sum is rounded, not each line: the lines always add up to « Posé »
            Work w = l.work();
            works.add(new Work(w.contractId(), w.contract(), w.article(), w.unit(), w.contracted(), w.quantity(), w.perUnit(), upTo.subtract(before), w.until()));
            before = upTo;
            toLay = toLay.add(w.contracted().subtract(w.quantity()).max(BigDecimal.ZERO).multiply(w.perUnit()));
        }
        boolean known = r.toExplain() != null && !works.isEmpty();
        toLay = toLay.setScale(3, RoundingMode.HALF_UP);
        BigDecimal more = known && r.toExplain().signum() > 0 ? r.toExplain().subtract(toLay).max(BigDecimal.ZERO) : null;
        return new Detail(r.itemId(), works, known ? toLay : null, more, lends(r, all));
    }

    /** GL4: one has too much, the other laid more than he received, same material, same chantier. HYDRA only asks. */
    private static List<Lend> lends(Row r, List<Row> all) {
        String other = "LEFT".equals(r.state()) ? "OVER" : "OVER".equals(r.state()) ? "LEFT" : null;
        if (other == null) return List.of();
        return all.stream().filter(x -> x.itemId().equals(r.itemId()) && !x.holderId().equals(r.holderId()) && other.equals(x.state()))
                .map(x -> new Lend(x.holderId(), x.party(), x.toExplain().abs())).toList();
    }
}
