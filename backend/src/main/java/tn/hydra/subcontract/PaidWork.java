package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T366 (docs/modules/subcontract/attachement-papier.md AP5): the work that a payment to a subcontractor pays, in metres, for who approves it. The attachements of its invoice; without an invoice, the last one
 * validated when it was paid. Nothing for an advance or a payment made in his place. No price. The caller has already asked the right to see the payment.
 */
@Component
public class PaidWork {

    public record Line(String designation, String unit, BigDecimal quantity, BigDecimal after) {}

    public record Paper(UUID id, int number, LocalDate end, UUID contractId, String reference, List<Line> lines) {}

    private record Row(UUID movement, Paper paper, Line line) {}

    private final JdbcTemplate jdbc;

    public PaidWork(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Map<UUID, List<Paper>> of(UUID org, Collection<UUID> movements) {
        if (movements.isEmpty()) return Map.of();
        List<Row> rows = jdbc.query("""
                with pays as (
                  select m.id, m.party_id, m.project_id, m.movement_date, coalesce(m.posted_at, now()) as at from cash_movement m
                   where m.org_id = ? and m.id = any (?) and m.movement_type = 'OUT' and m.money_kind is distinct from 'ADVANCE' and m.for_party_id is null
                ), papers as (
                  select p.id as movement_id, s.attachment_id from pays p join payment_allocation x on x.movement_id = p.id join facture_situation s on s.facture_id = x.facture_id
                  union
                  select p.id, last.id from pays p join sub_contract c on c.org_id = ? and c.project_id = p.project_id and c.party_id = p.party_id and c.archived_at is null
                    cross join lateral (select a.id from sub_attachment a where a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null and not a.opening and a.period_end <= p.movement_date and a.validated_at <= p.at
                                         order by a.number desc limit 1) last
                   where not exists (select 1 from payment_allocation x where x.movement_id = p.id)
                )
                select w.movement_id, a.id, a.number, a.period_end, c.id, c.reference, l.designation, l.unit, q.quantity,
                       (select sum(o.quantity) from sub_attachment_line o join sub_attachment b on b.id = o.attachment_id
                         where o.contract_line_id = l.id and b.status = 'VALIDATED' and b.archived_at is null and b.number <= a.number)
                  from papers w join sub_attachment a on a.id = w.attachment_id and a.archived_at is null join sub_contract c on c.id = a.contract_id
                  join sub_attachment_line q on q.attachment_id = a.id join sub_contract_line l on l.id = q.contract_line_id
                 order by w.movement_id, a.number, l.position
                """, (rs, i) -> new Row(rs.getObject(1, UUID.class), new Paper(rs.getObject(2, UUID.class), rs.getInt(3), rs.getObject(4, LocalDate.class), rs.getObject(5, UUID.class), rs.getString(6), new ArrayList<>()),
                new Line(rs.getString(7), rs.getString(8), rs.getBigDecimal(9), rs.getBigDecimal(10))), org, movements.toArray(UUID[]::new), org);
        Map<UUID, List<Paper>> out = new LinkedHashMap<>();
        for (Row r : rows) {
            List<Paper> his = out.computeIfAbsent(r.movement(), k -> new ArrayList<>());
            if (his.isEmpty() || !his.getLast().id().equals(r.paper().id())) his.add(r.paper());
            his.getLast().lines().add(r.line());
        }
        return out;
    }

    /** « Attachement n°2 : 140 ml Pose de conduite, et 1 autre ligne ». Null: nothing to say. */
    public static String words(List<Paper> papers) {
        if (papers == null || papers.isEmpty()) return null;
        Paper p = papers.getLast();
        Line l = p.lines().getFirst();
        int more = p.lines().size() - 1;
        return (papers.size() > 1 ? papers.size() + " attachements, le dernier n°" : "Attachement n°") + p.number() + " : " + AttachmentService.qty(l.quantity()) + " " + l.unit() + " " + l.designation()
                + (more == 0 ? "" : more == 1 ? ", et 1 autre ligne" : ", et " + more + " autres lignes");
    }
}
