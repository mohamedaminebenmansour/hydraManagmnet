package tn.hydra.cash.circuit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.process.run.StepProof;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * DP-N: « le travail est fait » is not asked a second time when a document already says it: validated work of the subcontractor that covers the payment, or a delivery received
 * and invoiced without a difference. « Stricte » always asks the chantier; an advance has no work behind it, it is always asked.
 */
@Component
public class WorkProof implements StepProof {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** What a payment says before it exists (the form), or once it does. except: its own id. */
    public record Payment(UUID project, UUID party, UUID facture, BigDecimal amount, boolean advance, UUID except) {}

    private final JdbcTemplate jdbc;

    public WorkProof(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Said> said(UUID org, String subjectType, UUID subject, String stepKey) {
        if (!"CASH_MOVEMENT".equals(subjectType)) return Optional.empty();
        List<Payment> p = jdbc.query("select project_id, party_id, facture_id, amount + hydra_movement_withheld(id), money_kind from cash_movement where id = ? and org_id = ?",
                (rs, i) -> new Payment(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBigDecimal(4), "ADVANCE".equals(rs.getString(5)), subject),
                subject, org);
        return p.isEmpty() ? Optional.empty() : of(org, p.getFirst(), stepKey);
    }

    public Optional<Said> of(UUID org, Payment p, String stepKey) {
        if (!"SERVICE".equals(stepKey) || p.advance() || p.party() == null || p.project() == null || p.amount() == null) return Optional.empty();
        if (jdbc.queryForList("select 1 from company_profile where org_id = ? and pay_circuit = 'EQUILIBREE'", org).isEmpty()) return Optional.empty();
        Optional<Said> delivery = delivery(org, p);
        return delivery.isPresent() ? delivery : work(org, p);
    }

    /** The last validated attachement of the contract whose validated work, less all that is paid or asked, covers this payment. A starting balance is not work seen here. */
    private Optional<Said> work(UUID org, Payment p) {
        return jdbc.query("""
                select a.validated_by, a.number, coalesce(u.full_name, u.email), a.validated_at::date
                  from sub_contract c
                  join lateral (select x.* from sub_attachment x where x.contract_id = c.id and x.status = 'VALIDATED' and x.archived_at is null and not x.opening order by x.number desc limit 1) a on true
                  join app_user u on u.id = a.validated_by
                 where c.org_id = ? and c.project_id = ? and c.party_id = ? and c.archived_at is null and hydra_sub_left(c.id, ?) >= ?
                   and not exists (select 1 from facture f where f.id = ? and f.sub_contract_id is distinct from c.id)
                 order by a.validated_at desc limit 1
                """, (rs, i) -> new Said(rs.getObject(1, UUID.class), "Attachement n° " + rs.getInt(2) + " validé par " + rs.getString(3) + " le " + day(rs.getObject(4, LocalDate.class))),
                org, p.project(), p.party(), p.except(), p.amount(), p.facture()).stream().findFirst();
    }

    /** An invoice compared with what came in, with nothing to explain (match_reason empty). */
    private Optional<Said> delivery(UUID org, Payment p) {
        if (p.facture() == null) return Optional.empty();
        return jdbc.query("""
                select b.created_by, coalesce(b.reference, 'sans numéro'), coalesce(u.full_name, u.email), coalesce(b.received_at, b.created_at)::date
                  from facture f
                  join bon_livraison b on b.org_id = f.org_id and b.status = 'POSTED' and (b.id = f.bl_id or f.bl_id is null and b.bc_id = f.bc_id)
                  join app_user u on u.id = b.created_by
                 where f.id = ? and f.org_id = ? and f.status = 'VALIDATED' and f.match_reason is null
                 order by b.received_at desc nulls last limit 1
                """, (rs, i) -> new Said(rs.getObject(1, UUID.class), "Livraison " + rs.getString(2) + " reçue par " + rs.getString(3) + " le " + day(rs.getObject(4, LocalDate.class))),
                p.facture(), org).stream().findFirst();
    }

    private static String day(LocalDate d) {
        return d.format(DAY);
    }
}
