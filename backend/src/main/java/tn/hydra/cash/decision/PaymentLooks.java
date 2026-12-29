package tn.hydra.cash.decision;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.batch.AdvanceQuery;
import tn.hydra.cash.count.HeldMoney;
import tn.hydra.cash.operation.DeliveryRefs;
import tn.hydra.cash.rib.PartyRibRules;
import tn.hydra.subcontract.PaidWork;
import tn.hydra.user.AppUser;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T69 (docs/modules/process/decider-dans-la-ligne.md DL3): what an approver should look at before saying yes, for several payments at once. Codes
 * only, the screen has the words. The page of one payment says the same things in full. Reads only, refuses nothing.
 */
@Component
public class PaymentLooks {

    /** source: what the payment pays (V101), null for an advance. proof: the paper to show. looks: PROOF, SOURCE, INVOICE_GAP, TWICE, RIB, DELIVERY, ADVANCE, BOX. work (T366): the metres it pays, for a subcontractor. */
    public record Look(String source, String invoice, UUID proof, List<String> looks, String work) {}

    private record Row(UUID id, UUID party, boolean transfer, String source, String invoice, UUID proof, List<String> looks) {}

    private final JdbcTemplate jdbc;
    private final PartyRibRules ribs;
    private final DeliveryRefs deliveries;
    private final AdvanceQuery advances;
    private final HeldMoney held;
    private final PaidWork work;

    public PaymentLooks(JdbcTemplate jdbc, PartyRibRules ribs, DeliveryRefs deliveries, AdvanceQuery advances, HeldMoney held, PaidWork work) {
        this.work = work;
        this.jdbc = jdbc;
        this.ribs = ribs;
        this.deliveries = deliveries;
        this.advances = advances;
        this.held = held;
    }

    /** The number of queries does not grow with the number of payments. */
    public Map<UUID, Look> of(AppUser me, Collection<UUID> movements) {
        if (movements.isEmpty()) return Map.of();
        UUID org = me.getOrgId();
        List<Row> rows = jdbc.query("""
                select m.id, m.party_id, coalesce(m.payment_mode, '') = 'VIREMENT', s.source, f.reference,
                       coalesce(m.document_id, (select d.document_id from cash_movement_document d where d.movement_id = m.id limit 1),
                                (select v.proof_document_id from payment_voucher v where v.movement_id = m.id), f.document_id) as proof,
                       coalesce(s.source, '') in ('NONE', 'REASON') as no_source, f.gap,
                       m.party_id is not null and exists (
                         select 1 from cash_movement o
                          where o.org_id = m.org_id and o.party_id = m.party_id and o.movement_type = 'OUT' and o.amount = m.amount and o.id <> m.id
                            and o.movement_date between m.movement_date - 7 and m.movement_date + 7 and o.reverses_id is null
                            and not exists (select 1 from cash_movement r where r.reverses_id = o.id)
                            and (o.status = 'POSTED' or o.status = 'DRAFT' and exists (
                                  select 1 from process_instance i where i.id = o.process_instance_id and i.status = 'RUNNING'))) as twice
                  from cash_movement m left join payment_source s on s.movement_id = m.id
                  left join lateral (select min(x.reference) as reference, (array_agg(x.document_id) filter (where x.document_id is not null))[1] as document_id,
                                            coalesce(bool_or(x.match_reason is not null), false) as gap
                                       from payment_allocation a join facture x on x.id = a.facture_id where a.movement_id = m.id) f on true
                 where m.org_id = ? and m.id = any (?)
                """, (rs, i) -> {
            List<String> looks = new ArrayList<>();
            if (rs.getObject("proof") == null) looks.add("PROOF");
            if (rs.getBoolean("no_source")) looks.add("SOURCE");
            if (rs.getBoolean("gap")) looks.add("INVOICE_GAP");
            if (rs.getBoolean("twice")) looks.add("TWICE");
            return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBoolean(3), rs.getString(4), rs.getString(5),
                    rs.getObject("proof", UUID.class), looks);
        }, org, movements.toArray(UUID[]::new));

        Set<UUID> parties = rows.stream().map(Row::party).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<UUID> ribToCheck = ribs.toCheck(org, rows.stream().filter(r -> r.transfer() && r.party() != null).map(Row::party).collect(Collectors.toSet()));
        Set<UUID> sameDelivery = deliveries.seenElsewhere(org, movements);
        Set<UUID> withAdvance = advances.open(me).stream().map(AdvanceQuery.Person::partyId).collect(Collectors.toSet());
        Set<UUID> withBox = held.withMoney(me, parties);

        Map<UUID, List<PaidWork.Paper>> paid = work.of(org, movements);

        Map<UUID, Look> out = new HashMap<>();
        for (Row r : rows) {
            if (r.transfer() && (r.party() == null || ribToCheck.contains(r.party()))) r.looks().add("RIB");
            if (sameDelivery.contains(r.id())) r.looks().add("DELIVERY");
            // A salary or a day of work may have no party: asking an immutable set for null stops the whole list (T77).
            if (r.party() != null && withAdvance.contains(r.party())) r.looks().add("ADVANCE");
            if (r.party() != null && withBox.contains(r.party())) r.looks().add("BOX");
            out.put(r.id(), new Look(r.source(), r.invoice(), r.proof(), List.copyOf(r.looks()), PaidWork.words(paid.get(r.id()))));
        }
        return out;
    }
}
