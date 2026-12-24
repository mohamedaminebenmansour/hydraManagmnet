package tn.hydra.market.extra;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/** T122 (TP6): the works in addition of one chantier that wait for a request to the client. `market/claim` asks here what to propose, and says when it is asked or taken back. */
@Component
public class ExtraClaims {

    private record Work(UUID id, LocalDate day, String what, String place, BigDecimal quantity, String unit, String askedBy, String orderRef, BigDecimal price) {}

    /** priced: how many are in the amount; the others wait for a price. first: the oldest day. */
    public record Found(int priced, int waiting, LocalDate first, LocalDate last, BigDecimal amount, LocalDate due, String detail, List<UUID> ids) {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JdbcTemplate jdbc;
    private final ExtraSettings settings;

    public ExtraClaims(JdbcTemplate jdbc, ExtraSettings settings) {
        this.jdbc = jdbc;
        this.settings = settings;
    }

    /** null: nothing waits on this chantier. */
    public Found found(UUID org, UUID project) {
        List<Work> all = jdbc.query("""
                select e.id, e.day, e.what, e.place, e.quantity, e.unit, e.asked_by, e.order_ref, coalesce(e.price, a.unit_price)
                  from extra_work e left join lateral (select case when not b.provisional and lower(b.unit) = lower(e.unit) then nullif(b.unit_price, 0) end as unit_price from bordereau_line b join bordereau_version v on v.id = b.version_id
                          where b.org_id = e.org_id and b.article_id = e.article_id order by v.status = 'ACTIVE' desc, v.version_no desc limit 1) a on true
                 where e.org_id = ? and e.project_id = ? and e.claim_id is null and e.drop_reason is null and e.cancelled_at is null order by e.day, e.created_at
                """, (rs, n) -> new Work(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getBigDecimal(9)), org, project);
        if (all.isEmpty()) return null;
        List<Work> priced = all.stream().filter(w -> w.price() != null).toList();
        BigDecimal sum = priced.stream().map(w -> ExtraRules.amount(w.quantity(), w.price())).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Work> said = priced.isEmpty() ? all : priced;
        return new Found(priced.size(), all.size() - priced.size(), said.getFirst().day(), said.getLast().day(), priced.isEmpty() ? null : sum, all.getFirst().day().plusDays(settings.of(org).askDays()),
                String.join("\n", priced.stream().map(ExtraClaims::line).toList()), priced.stream().map(Work::id).toList());
    }

    private static String line(Work w) {
        return "- " + w.day().format(DAY) + " : " + w.what() + (w.place() == null ? "" : ", " + w.place()) + ", " + number(w.quantity()) + " " + w.unit() + " x " + number(w.price()) + " = " + number(ExtraRules.amount(w.quantity(), w.price())) + " TND"
                + (w.orderRef() != null ? " (ordre : " + w.orderRef() + ")" : w.askedBy() != null ? " (demandé par " + w.askedBy() + ")" : "");
    }

    private static String number(BigDecimal v) { return v.stripTrailingZeros().toPlainString().replace('.', ','); }

    /** The price is written for good: a new bordereau must not change what the client was asked. */
    public void asked(UUID org, UUID claim, List<UUID> ids) {
        for (UUID id : ids) {
            jdbc.update("""
                    update extra_work e set claim_id = ?, version = version + 1, price = coalesce(e.price, (select b.unit_price from bordereau_line b join bordereau_version v on v.id = b.version_id
                           where b.org_id = e.org_id and b.article_id = e.article_id order by v.status = 'ACTIVE' desc, v.version_no desc limit 1))
                     where e.id = ? and e.org_id = ? and e.claim_id is null and e.drop_reason is null and e.cancelled_at is null
                    """, claim, id, org);
        }
    }

    /** The request is cancelled: each work waits again. */
    public void takenBack(UUID org, UUID claim) { jdbc.update("update extra_work set claim_id = null, version = version + 1 where claim_id = ? and org_id = ?", claim, org); }

}
