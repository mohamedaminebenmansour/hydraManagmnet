package tn.hydra.check;

import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.batch.AdvanceQuery;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * ADVANCE_CAP (W-16): a person does not keep more open advances than the ceiling. Same rows as « Avances ouvertes ». A subcontractor is not here:
 * his cap is in his contract (ST10). An open advance is today's situation, so it has no month: it stays until it is justified.
 */
@Component
@Order(4)
class AdvanceCapCheck implements Check {

    private final AdvanceQuery advances;
    private final JdbcTemplate jdbc;

    AdvanceCapCheck(AdvanceQuery advances, JdbcTemplate jdbc) {
        this.advances = advances;
        this.jdbc = jdbc;
    }

    @Override public String code() { return "ADVANCE_CAP"; }

    @Override public String question() { return "Une personne garde-t-elle trop d'avances ?"; }

    @Override public String sideA() { return "Plafond par personne"; }

    @Override public String sideB() { return "Avances ouvertes"; }

    @Override public String rule() { return "Donné − rendu − justifié ≤ plafond par personne. Les sous-traitants ont leur plafond dans leur contrat."; }

    @Override public String permission() { return "CASH_READ"; }

    @Override public BigDecimal defaultLimit() { return new BigDecimal("1000.000"); }

    @Override public String limitWords() { return "Plafond d'avances ouvertes par personne"; }

    @Override
    public List<Line> lines(AppUser me, BigDecimal limit) {
        Map<UUID, Set<UUID>> givers = new HashMap<>();
        Set<UUID> subcontractors = new HashSet<>();
        jdbc.query("""
                select t.id, t.type = 'SUB', m.created_by from party t left join cash_movement m on m.party_id = t.id and m.org_id = t.org_id
                       and m.money_kind = 'ADVANCE' and m.movement_type = 'OUT' and m.status = 'POSTED' and m.reverses_id is null
                 where t.org_id = ? and (t.type = 'SUB' or m.id is not null)
                """, rs -> {
            UUID party = rs.getObject(1, UUID.class), giver = rs.getObject(3, UUID.class);
            if (rs.getBoolean(2)) subcontractors.add(party);
            else if (giver != null) givers.computeIfAbsent(party, k -> new HashSet<>()).add(giver);
        }, me.getOrgId());
        return advances.open(me).stream().filter(p -> !subcontractors.contains(p.partyId()))
                .map(p -> new Line(p.partyId().toString(), "Avances de " + p.name(), p.name(), List.of(), "", limit, p.open(), null,
                        p.given().toPlainString() + "|" + p.returned().toPlainString() + "|" + p.justified().toPlainString() + "|" + limit.toPlainString(),
                        givers.getOrDefault(p.partyId(), Set.of()))).toList();
    }

    @Override
    public Proofs proofs(AppUser me, String key, BigDecimal limit) {
        AdvanceQuery.Person p = advances.open(me).stream().filter(x -> x.partyId().toString().equals(key)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("CHECK_LINE_NOT_FOUND", "Ligne de contrôle introuvable."));
        List<Proof> open = new ArrayList<>(List.of(new Proof("Donné", p.since() == null ? null : "Plus ancienne avance ouverte", p.since(), p.given(), "/tresorerie/avances")));
        if (p.returned().signum() != 0) open.add(new Proof("Rendu", null, null, p.returned().negate(), null));
        if (p.justified().signum() != 0) open.add(new Proof("Justifié par des tickets", null, null, p.justified().negate(), null));
        return new Proofs(List.of(new Proof("Plafond de la société", "Réglable dans « Régler »", null, limit, null)), open);
    }
}
