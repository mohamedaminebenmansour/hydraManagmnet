package tn.hydra.check;

import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.ledger.MoneySight;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * TWO_PERSONS (W-14): a big payment was seen by two different persons. One person alone covers payments up to the limit, two cover any amount, so
 * both sides are money and the gap is what one person paid above the limit. Looks after the payment; the visa rules are what stops it before.
 */
@Component
@Order(3)
class TwoPersonsCheck implements Check {

    /** Who wrote it, who validated it, and who said yes in its circuit. */
    private static final String SEEN = """
            select x.user_id, min(x.how) as how, min(x.at) as at from (
                select m.created_by as user_id, '1 Saisi par' as how, m.created_at as at
                union all select m.posted_by, '3 Validé par', m.posted_at where m.posted_by is not null
                union all select s.completed_by, '2 Visa de', s.completed_at from process_step_instance s
                           where s.instance_id = m.process_instance_id and s.completed_by is not null
                union all select a.user_id, '2 Visa de', a.approved_at from process_step_approval a join process_step_instance s on s.id = a.step_instance_id
                           where s.instance_id = m.process_instance_id and a.org_id = m.org_id) x
             where x.user_id is not null group by x.user_id
            """;

    private static final String PAYMENTS = """
              from cash_movement m left join party t on t.id = m.party_id left join project p on p.id = m.project_id
             where m.org_id = ? and m.movement_type = 'OUT' and m.status = 'POSTED' and m.reverses_id is null and m.amount > ?
               and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
               and """ + MoneySight.sql("m.project_id", "m") + "\n";

    private final JdbcTemplate jdbc;

    TwoPersonsCheck(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override public String code() { return "TWO_PERSONS"; }

    @Override public String question() { return "Un gros paiement a-t-il été vu par deux personnes ?"; }

    @Override public String sideA() { return "Montant couvert par les personnes"; }

    @Override public String sideB() { return "Montant payé"; }

    @Override public String rule() { return "Une personne seule couvre un paiement jusqu'à la limite ; deux personnes différentes couvrent tout montant."; }

    @Override public String permission() { return "CASH_READ"; }

    @Override public BigDecimal defaultLimit() { return new BigDecimal("5000.000"); }

    @Override public String limitWords() { return "Montant au-dessus duquel deux personnes sont demandées"; }

    /** The parameters of PAYMENTS, then the others. */
    private static List<Object> args(AppUser me, Object limit, Object... more) {
        List<Object> all = new ArrayList<>(List.of(me.getOrgId(), limit));
        all.addAll(MoneySight.args(me));
        all.addAll(List.of(more));
        return all;
    }

    @Override
    public List<Line> lines(AppUser me, BigDecimal limit) {
        return jdbc.query("select m.id, m.number, m.label, m.amount, m.movement_date, m.created_by, m.project_id, t.name as party, p.name as project,"
                + " (select string_agg(w.user_id::text, ',' order by w.user_id) from (" + SEEN + ") w) as persons" + PAYMENTS + " order by m.movement_date desc", (rs, i) -> {
            String persons = rs.getString("persons") == null ? "" : rs.getString("persons");
            BigDecimal amount = rs.getBigDecimal("amount");
            UUID project = rs.getObject("project_id", UUID.class);
            String label = rs.getString("label");
            return new Line(rs.getString("id"), (rs.getString("number") == null ? "Paiement" : rs.getString("number")) + (label == null ? "" : " — " + label),
                    rs.getString("party") == null ? "" : rs.getString("party"), project == null ? List.of() : List.of(project),
                    rs.getString("project") == null ? "" : rs.getString("project"), persons.contains(",") ? amount : limit, amount,
                    rs.getObject("movement_date", LocalDate.class), persons + "|" + limit.toPlainString(), rs.getObject("created_by", UUID.class) == null ? Set.of() : Set.of(rs.getObject("created_by", UUID.class)));
        }, args(me, limit).toArray());
    }

    @Override
    public Proofs proofs(AppUser me, String key, BigDecimal limit) {
        record Payment(UUID id, String number, String label, LocalDate day, BigDecimal amount) {}
        Payment m = jdbc.query("select m.id, m.number, m.label, m.movement_date, m.amount" + PAYMENTS + " and m.id::text = ?",
                (rs, i) -> new Payment(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getBigDecimal(5)),
                args(me, limit, key).toArray()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("CHECK_LINE_NOT_FOUND", "Ligne de contrôle introuvable."));
        List<Proof> seen = new ArrayList<>(jdbc.query("select coalesce(u.full_name, u.email), substr(w.how, 3), (w.at at time zone 'Africa/Tunis')::date"
                        + " from cash_movement m cross join lateral (" + SEEN + ") w join app_user u on u.id = w.user_id where m.id = ? and m.org_id = ? order by w.how, w.at",
                (rs, i) -> new Proof(rs.getString(1), rs.getString(2).replace(" par", "").replace(" de", ""), rs.getObject(3, LocalDate.class), null, null),
                m.id(), me.getOrgId()));
        if (seen.size() < 2) seen.add(new Proof("Limite pour une personne seule", null, null, limit, null));
        return new Proofs(seen, List.of(new Proof(m.number() == null ? "Paiement sans numéro" : m.number(), m.label(), m.day(), m.amount(),
                "/tresorerie/operations/" + m.id())));
    }
}
