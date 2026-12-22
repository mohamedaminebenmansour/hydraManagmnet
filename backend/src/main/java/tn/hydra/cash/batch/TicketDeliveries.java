package tn.hydra.cash.batch;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.operation.DeliveryRefs;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** BL7, BL8 (docs/modules/cash/bon-de-livraison.md): what the delivery numbers of the tickets of a relevé say. Said on the ticket, never blocking. */
@Component
class TicketDeliveries {

    private record Ticket(UUID id, UUID movementId, String refs, String name, UUID supplier, BigDecimal twin) {}

    private final JdbcTemplate jdbc;
    private final DeliveryRefs deliveries;

    TicketDeliveries(JdbcTemplate jdbc, DeliveryRefs deliveries) {
        this.jdbc = jdbc;
        this.deliveries = deliveries;
    }

    /** Ticket → its warnings; a ticket with nothing to say is not in the map. */
    Map<UUID, List<String>> of(AppUser me, UUID batch) {
        Map<UUID, List<String>> out = new LinkedHashMap<>();
        for (Ticket t : tickets(me, batch)) {
            List<String> said = new ArrayList<>();
            if (t.twin() != null) said.add("Un autre ticket en préparation porte ce numéro (" + BatchWords.money(t.twin()) + " TND).");
            if (t.supplier() != null) said.addAll(deliveries.check(me, t.supplier(), null, DeliveryRefs.read(t.refs()), t.movementId()));
            else said.add(t.name() == null ? "Numéro gardé, mais pas comparé : le ticket ne dit pas le fournisseur."
                    : "Numéro gardé, mais pas comparé : « " + t.name() + " » n'est pas le nom d'un seul tiers de la société.");
            if (!said.isEmpty()) out.put(t.id(), said);
        }
        return out;
    }

    /** twin: the amount of another retained ticket being prepared, same name and same paper. */
    private List<Ticket> tickets(AppUser me, UUID batch) {
        return jdbc.query("""
                select l.id, l.movement_id, array_to_string(l.delivery_refs, chr(10)), l.party_name, hydra_party_by_name(l.org_id, l.party_name),
                       (select coalesce(o.retained_amount, o.amount, 0) from cash_batch_line o join cash_batch ob on ob.id = o.batch_id
                         where b.status = 'DRAFT' and ob.status = 'DRAFT' and o.org_id = l.org_id and o.id <> l.id and o.retained and o.delivery_refs is not null
                           and hydra_party_name_key(o.party_name) = hydra_party_name_key(l.party_name) and hydra_sees_pot(ob.pot_id, ?)
                           and exists (select 1 from unnest(o.delivery_refs) x join unnest(l.delivery_refs) y on hydra_bl_key(x) = hydra_bl_key(y))
                         order by o.created_at, o.id limit 1)
                  from cash_batch_line l join cash_batch b on b.id = l.batch_id
                 where l.batch_id = ? and l.org_id = ? and l.retained and l.delivery_refs is not null order by l.ticket_date, l.created_at, l.id
                """, (rs, i) -> new Ticket(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                rs.getObject(5, UUID.class), rs.getBigDecimal(6)), me.getId(), batch, me.getOrgId());
    }
}
