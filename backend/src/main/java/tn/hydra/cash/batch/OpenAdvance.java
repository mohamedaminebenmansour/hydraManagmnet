package tn.hydra.cash.batch;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * T37 A2 (docs/modules/cash/avance-avant-paiement.md AP1 to AP6): the payee still holds an advance, so this payment may pay the same thing twice.
 * Said to who asks and to who approves, never blocked. A subcontractor is not here: every payment already comes off his account (ST1).
 */
@Component
public class OpenAdvance {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final AdvanceQuery advances;
    private final JdbcTemplate jdbc;

    public OpenAdvance(AdvanceQuery advances, JdbcTemplate jdbc) {
        this.advances = advances;
        this.jdbc = jdbc;
    }

    /** advance: the payment is itself an advance. amount null: not typed yet. */
    public Optional<String> before(AppUser me, UUID party, BigDecimal amount, boolean advance) {
        if (party == null || Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from party where id = ? and org_id = ? and type = 'SUB')",
                Boolean.class, party, me.getOrgId()))) return Optional.empty();
        return advances.open(me).stream().filter(p -> p.partyId().equals(party)).findFirst().map(p -> words(p, amount, advance));
    }

    /** For the approver: only while the payment is not validated, and only if this person may see it. */
    public Optional<String> onPayment(AppUser me, UUID movementId) {
        record Asked(UUID party, BigDecimal amount, boolean advance) {}
        return jdbc.query("""
                select m.party_id, m.amount, coalesce(m.money_kind, 'REAL') = 'ADVANCE' from cash_movement m
                 where m.id = ? and m.org_id = ? and m.movement_type = 'OUT' and m.status = 'DRAFT'
                   and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                """, (rs, i) -> new Asked(rs.getObject(1, UUID.class), rs.getBigDecimal(2), rs.getBoolean(3)), movementId, me.getOrgId(), me.getId())
                .stream().findFirst().flatMap(a -> before(me, a.party(), a.amount(), a.advance()));
    }

    static String words(AdvanceQuery.Person p, BigDecimal amount, boolean advance) {
        String held = p.name() + " garde une avance ouverte de " + tnd(p.open()) + " TND" + (p.since() == null ? "" : " depuis le " + p.since().format(DAY)) + ". ";
        if (advance) return held + (amount == null ? "Une avance de plus s'ajoute." : "Avec celle-ci : " + tnd(p.open().add(amount)) + " TND.");
        if (amount == null) return held + "Déduisez-la de ce paiement.";
        BigDecimal left = amount.subtract(p.open());
        return held + (left.signum() > 0 ? "Si elle concerne ce travail, il reste " + tnd(left) + " TND à payer\u00a0: justifiez-la dans «\u00a0Avances ouvertes\u00a0», puis payez ce reste."
                : "Si elle concerne ce travail, elle le couvre déjà\u00a0: justifiez-la dans «\u00a0Avances ouvertes\u00a0» au lieu de payer.");
    }

    private static String tnd(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRANCE);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.000", symbols).format(amount);
    }
}
