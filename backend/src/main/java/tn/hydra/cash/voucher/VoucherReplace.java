package tn.hydra.cash.voucher;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * T37 A6 (docs/modules/cash/bon-remplace.md, D178): a corrected bon names the one it replaces. The reason is the one already
 * written by who refused or reversed the first payment: nobody types it a second time.
 */
@Service
public class VoucherReplace {

    /** difference: new amount − old amount. */
    public record Link(UUID movementId, String number, BigDecimal amount, BigDecimal difference, String reason) {}

    /** cancelledFor: why this bon was cancelled, when nothing replaces it yet: it may be done again. Null otherwise. */
    public record Links(Link replaces, Link replacedBy, String cancelledFor) {}

    /** The refusal, else the reason of the reversal, else the reason of the cancellation. */
    static final String REASON = """
            left(coalesce(
              (select nullif(trim(s.comment), '') from process_step_instance s
                where s.status = 'REJECTED' and s.instance_id = (select i.id from process_instance i
                       where i.org_id = m.org_id and i.subject_type = 'CASH_MOVEMENT' and i.subject_id = m.id
                       order by i.created_at desc limit 1) limit 1),
              (select nullif(trim(r.note), '') from cash_movement r where r.reverses_id = m.id limit 1),
              nullif(trim(m.void_reason), ''), 'Sans motif écrit'), 500)
            """;

    private final JdbcTemplate jdbc;

    public VoucherReplace(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** In the transaction of the new request. asked: « Refaire » (the old bon must exist); false: a refused draft sent again, which may have none. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void write(AppUser me, UUID newMovement, UUID oldMovement, boolean asked) {
        UUID old = jdbc.queryForList("""
                select v.id from payment_voucher v join cash_movement m on m.id = v.movement_id
                 where v.movement_id = ? and v.org_id = ? and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                   for update of v
                """, UUID.class, oldMovement, me.getOrgId(), me.getId()).stream().findFirst().orElse(null);
        if (old == null) {
            if (!asked) return;
            ticket(me, oldMovement);
            jdbc.update("update cash_movement set redoes_id = ? where id = ? and org_id = ?", oldMovement, newMovement, me.getOrgId());
            return;
        }
        if (!"CANCELLED".equals(jdbc.queryForObject("select state from payment_voucher_state where voucher_id = ?", String.class, old))) {
            throw new BusinessRuleException("VOUCHER_ALIVE", "Ce bon est encore valable : contre-passez d'abord le paiement, puis refaites-le.");
        }
        jdbc.queryForList("select coalesce(own_number, number) from payment_voucher where replaces_id = ?", String.class, old).stream().findFirst().ifPresent(number -> {
            throw new BusinessRuleException("VOUCHER_REPLACED", "Ce bon est déjà remplacé par " + number + ".");
        });
        jdbc.update("update payment_voucher v set replaces_id = ?, replace_reason = (select " + REASON
                + " from cash_movement m where m.id = ?) where v.movement_id = ? and v.org_id = ?", old, oldMovement, newMovement, me.getOrgId());
    }

    /** T459: a ticket paid by a relevé has no bon. Once its payment is reversed it may be done again, with the photo of the ticket. The photo, or null. */
    public UUID ticket(AppUser me, UUID oldMovement) {
        jdbc.queryForList("select id from cash_movement where id = ? and org_id = ? for update", oldMovement, me.getOrgId());   // two people at the same second: once
        jdbc.queryForList("""
                select coalesce(n.number, 'un paiement en attente') from cash_movement n where n.redoes_id = ? and n.org_id = ? and n.status <> 'VOID'
                   and not exists (select 1 from cash_movement r where r.reverses_id = n.id and r.status = 'POSTED')
                """, String.class, oldMovement, me.getOrgId()).stream().findFirst().ifPresent(number -> {
            throw new BusinessRuleException("VOUCHER_REPLACED", "Ce paiement est déjà refait par " + number + ".");
        });
        return jdbc.query("""
                select m.document_id, m.status = 'VOID' or exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED') from cash_movement m
                 where m.id = ? and m.org_id = ? and m.movement_type = 'OUT' and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                   and not exists (select 1 from payment_voucher v where v.movement_id = m.id)
                """, rs -> {
            if (!rs.next()) throw new ResourceNotFoundException("VOUCHER_NOT_FOUND", "Bon pour paiement introuvable");
            if (!rs.getBoolean(2)) throw new BusinessRuleException("VOUCHER_ALIVE", "Ce paiement est encore valable : contre-passez-le d'abord, puis refaites-le.");
            return rs.getObject(1, UUID.class);
        }, oldMovement, me.getOrgId(), me.getId());
    }

    public boolean hasBon(AppUser me, UUID movementId) {
        return !jdbc.queryForList("select 1 from payment_voucher where movement_id = ? and org_id = ?", movementId, me.getOrgId()).isEmpty();
    }

    /** What the bon replaces and what replaces it, as far as this person may read the other payment. */
    public Links of(AppUser me, UUID movementId) {
        Link before = link(me, movementId, "mine.replaces_id = other.id", "mine.replace_reason", 1);
        if (before == null) before = jdbc.query("select m.id, coalesce(m.number, ''), m.amount, mine.amount - m.amount, " + REASON + """
                 from cash_movement mine join cash_movement m on m.id = mine.redoes_id where mine.id = ? and mine.org_id = ?
                  and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                """, VoucherReplace::row, movementId, me.getOrgId(), me.getId()).stream().findFirst().orElse(null);
        Link after = link(me, movementId, "other.replaces_id = mine.id", "other.replace_reason", -1);
        String cancelledFor = jdbc.queryForList("select " + REASON + """
                 from payment_voucher_state s join cash_movement m on m.id = s.movement_id
                 where s.movement_id = ? and s.org_id = ? and s.state = 'CANCELLED'
                   and not exists (select 1 from payment_voucher n where n.replaces_id = s.voucher_id)
                """, String.class, movementId, me.getOrgId()).stream().findFirst().orElse(null);
        return new Links(before, after, cancelledFor);
    }

    private Link link(AppUser me, UUID movementId, String on, String reason, int sign) {
        return jdbc.query("select m.id, coalesce(other.own_number, other.number), m.amount, (mm.amount - m.amount) * ?, " + reason + " from payment_voucher mine"
                + " join cash_movement mm on mm.id = mine.movement_id join payment_voucher other on " + on
                + " join cash_movement m on m.id = other.movement_id where mine.movement_id = ? and mine.org_id = ?"
                + " and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)",
                VoucherReplace::row, sign, movementId, me.getOrgId(), me.getId()).stream().findFirst().orElse(null);
    }

    private static Link row(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Link(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getString(5));
    }
}
