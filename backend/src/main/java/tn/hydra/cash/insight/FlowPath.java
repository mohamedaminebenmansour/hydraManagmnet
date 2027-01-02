package tn.hydra.cash.insight;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** « Suivre ce paiement » (T28, MT9): the links that exist, from the order to the bank line. Nothing is guessed. */
@Service
public class FlowPath {

    /** kind: ORDER, INVOICE, VOUCHER, PARTY, BANK, BOX, REVERSAL. state: OK, WAIT, NONE (a proof is missing), or null (nothing to prove). */
    public record Step(String kind, UUID id, String title, BigDecimal amount, LocalDate date, String state) {}

    /** mixed: the money comes out of a cash box, where the notes are mixed: what came in before is not « the source ». */
    public record Path(UUID movementId, String number, String label, String branch, BigDecimal amount, LocalDate date, String status, boolean mixed,
                       List<Step> steps) {}

    private record Movement(String number, String label, String type, BigDecimal amount, LocalDate date, String status, UUID from, String fromName,
                            boolean fromBank, UUID to, String toName, boolean toBank, UUID party, String partyName, UUID reverses, boolean reversed,
                            boolean received) {
        boolean cancelled() { return reversed || reverses != null; }
    }

    private final JdbcTemplate jdbc;
    private final FlowQuery flows;

    public FlowPath(JdbcTemplate jdbc, FlowQuery flows) {
        this.jdbc = jdbc;
        this.flows = flows;
    }

    @Transactional(readOnly = true)
    public Path of(Authentication auth, UUID id) {
        AppUser me = flows.me(auth);
        Movement m = movement(me, id);
        List<Step> steps = new ArrayList<>();
        if ("IN".equals(m.type()) && m.party() != null) steps.add(new Step("PARTY", m.party(), m.partyName(), null, null, null));
        if ("OUT".equals(m.type())) papers(me, id, steps);
        if (m.from() != null) steps.add(account(id, m.from(), m.fromName(), m.fromBank(), m, true));
        if (m.to() != null) steps.add(account(id, m.to(), m.toName(), m.toBank(), m, false));
        if ("OUT".equals(m.type()) && m.party() != null) {
            steps.add(new Step("PARTY", m.party(), m.partyName(), m.amount(), m.date(), m.fromBank() || m.cancelled() ? null : cashProof(id)));
        }
        steps.addAll(jdbc.query("select r.id, coalesce(r.number, r.label), r.amount, r.movement_date from cash_movement r where r.org_id = ? and (r.reverses_id = ? or r.id = ?)",
                (rs, i) -> new Step("REVERSAL", rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), day(rs.getDate(4)), null),
                me.getOrgId(), id, m.reverses()));
        return new Path(id, m.number(), m.label(), m.type(), m.amount(), m.date(), m.status(), m.from() != null && !m.fromBank(), steps);
    }

    private Movement movement(AppUser me, UUID id) {
        return jdbc.query("""
                select m.number, m.label, m.movement_type, m.amount, m.movement_date, m.status, a.id, a.name, a.type = 'BANK', b.id, b.name, b.type = 'BANK',
                       t.id, t.name, m.reverses_id, exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED'), m.received_at is not null
                  from cash_movement m left join cash_pot a on a.id = m.from_pot_id left join cash_pot b on b.id = m.to_pot_id left join party t on t.id = m.party_id
                 where m.id = ? and m.org_id = ? and m.status in ('POSTED', 'IN_TRANSIT')
                   and (? or exists (select 1 from money_flow f where f.movement_id = m.id and f.org_id = m.org_id
                                        and hydra_sees_money(f.right_project_id, f.from_pot_id, f.to_pot_id, f.created_by, ?)))
                """, (rs, i) -> new Movement(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), day(rs.getDate(5)), rs.getString(6),
                rs.getObject(7, UUID.class), rs.getString(8), rs.getBoolean(9), rs.getObject(10, UUID.class), rs.getString(11), rs.getBoolean(12),
                rs.getObject(13, UUID.class), rs.getString(14), rs.getObject(15, UUID.class), rs.getBoolean(16), rs.getBoolean(17)),
                id, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Opération introuvable"));
    }

    /** The orders, the invoices and the bon of a payment. Only the invoices of the chantiers this person sees. */
    private void papers(AppUser me, UUID id, List<Step> steps) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        steps.addAll(jdbc.query("""
                select distinct po.id, coalesce(po.number, po.reference, 'Commande sans numéro') as title, po.ordered_at
                  from payment_allocation a join facture f on f.id = a.facture_id join purchase_order po on po.id = f.bc_id
                 where a.movement_id = ? and a.org_id = ? and (? or hydra_sees_project(f.project_id, ?, 'CASH_READ')) order by 3, 2
                """, (rs, i) -> new Step("ORDER", rs.getObject(1, UUID.class), rs.getString(2), null, day(rs.getDate(3)), null), id, me.getOrgId(), owner, me.getId()));
        steps.addAll(jdbc.query("""
                select f.id, coalesce(f.reference, 'Facture sans numéro'), a.amount, f.invoice_date
                  from payment_allocation a join facture f on f.id = a.facture_id
                 where a.movement_id = ? and a.org_id = ? and (? or hydra_sees_project(f.project_id, ?, 'CASH_READ')) order by f.invoice_date, 2
                """, (rs, i) -> new Step("INVOICE", rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), day(rs.getDate(4)), null),
                id, me.getOrgId(), owner, me.getId()));
        steps.addAll(jdbc.query("""
                select v.id, coalesce(v.own_number, v.number), v.created_at::date, v.proof_document_id is not null, v.proof from payment_voucher v where v.movement_id = ? and v.org_id = ?
                """, (rs, i) -> new Step("VOUCHER", rs.getObject(1, UUID.class), rs.getString(2), null, day(rs.getDate(3)),
                rs.getBoolean(4) ? "OK" : "SIGNED".equals(rs.getString(5)) ? "NONE" : null), id, me.getOrgId()));
    }

    /** A bank account is proven by its statement; a box that receives a transfer, by the person who holds it. */
    private Step account(UUID movement, UUID pot, String name, boolean bank, Movement m, boolean gives) {
        BigDecimal amount = gives ? m.amount().negate() : m.amount();
        if (bank) {
            LocalDate seen = jdbc.query("select min(seen_on) from bank_seen where movement_id = ? and pot_id = ?", (rs, i) -> day(rs.getDate(1)), movement, pot)
                    .stream().filter(Objects::nonNull).findFirst().orElse(null);
            return new Step("BANK", pot, name, amount, seen, seen != null ? "OK" : m.cancelled() ? null : "WAIT");
        }
        String state = gives || !"TRANSFER".equals(m.type()) ? null : "IN_TRANSIT".equals(m.status()) ? "WAIT" : m.received() ? "OK" : null;
        return new Step("BOX", pot, name, amount, m.date(), state);
    }

    private String cashProof(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from money_flow where movement_id = ? and proof = 'PAPER')", Boolean.class, id)) ? "OK" : "NONE";
    }

    private static LocalDate day(Date d) {
        return d == null ? null : d.toLocalDate();
    }
}
