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
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** DOUBLE_PAY (W-13, D173): the payments that name a delivery are not more than its validated invoices. Compared by delivery number, never by amount alone. */
@Component
@Order(2)
class DoublePaymentCheck implements Check {

    /** Same meaning of « living » as payment_allocation_state (V70): validated and not reversed, or in a running circuit. */
    private static final String LIVING = """
            with living as materialized (
              select * from (
              select m.id, m.number, m.movement_date, m.status, m.amount,
                     case when m.delivery_refs is null then m.party_id else hydra_delivery_party(m.id, m.party_id) end as party_id, m.project_id, m.facture_id, m.delivery_refs, m.nature, m.money_kind, m.created_by
                from cash_movement m
               where m.org_id = ? and m.movement_type = 'OUT' and (m.party_id is not null or m.delivery_refs is not null) and m.reverses_id is null
                 and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                 and (m.status = 'POSTED' or m.status = 'DRAFT' and exists (
                       select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))
                 and """ + MoneySight.sql("m.project_id", "m") + """
              ) named where party_id is not null      -- BL8: a ticket whose name is not one known supplier cannot be compared
            )
            """;

    /** A payment names its deliveries itself, or through the invoice it pays (only the share given to that invoice). */
    private static final String PARTS = LIVING + """
            select l.id, l.number, l.movement_date, l.status, x.amount, l.created_by, l.party_id, t.name as party, l.project_id, p.name as project, x.refs, x.keys
              from living l join party t on t.id = l.party_id left join project p on p.id = l.project_id
              cross join lateral (
                select l.amount, string_agg(r, chr(10) order by o) as refs, string_agg(hydra_bl_key(r), chr(10) order by o) as keys
                  from unnest(l.delivery_refs) with ordinality u(r, o) where l.delivery_refs is not null having count(*) > 0
                union all
                select a.amount, d.delivery_ref, hydra_bl_key(d.delivery_ref)
                  from payment_allocation a join facture_delivery_ref d on d.facture_id = a.facture_id and d.org_id = a.org_id
                 where a.movement_id = l.id and l.delivery_refs is null
              ) x
             order by l.movement_date, l.id
            """;

    private static final String INVOICES = """
            select f.id, f.reference, f.invoice_date, b.net_to_pay, f.supplier_party_id, hydra_bl_key(d.delivery_ref) as key
              from facture f join facture_delivery_ref d on d.facture_id = f.id and d.org_id = f.org_id
              join facture_balance b on b.facture_id = f.id and b.org_id = f.org_id
             where f.org_id = ? and f.status = 'VALIDATED' and hydra_sees_project(f.project_id, ?, 'CASH_READ')
             order by f.invoice_date, f.id
            """;

    private final JdbcTemplate jdbc;

    DoublePaymentCheck(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override public String code() { return "DOUBLE_PAY"; }

    @Override public String question() { return "La même livraison est-elle payée deux fois ?"; }

    @Override public String sideA() { return "Factures de la livraison"; }

    @Override public String sideB() { return "Paiements qui la nomment"; }

    @Override public String rule() {
        return "Paiements qui nomment la livraison ≤ factures validées de cette livraison, retenue à la source enlevée. Comparé par numéro de bon de livraison.";
    }

    @Override public String permission() { return "CASH_READ"; }

    @Override
    public List<Line> lines(AppUser me, BigDecimal limit) {
        return groups(me).stream().map(g -> {
            BigDecimal a = g.billed(), b = g.paid();
            List<UUID> projects = g.parts().stream().map(DeliveryGroups.Part::projectId).filter(Objects::nonNull).distinct().toList();
            String names = String.join(", ", g.parts().stream().map(DeliveryGroups.Part::projectName).filter(Objects::nonNull).distinct().toList());
            return new Line(g.key(), label(g), g.parts().getFirst().partyName(), projects, names, a, b,
                    g.parts().stream().map(DeliveryGroups.Part::date).max(Comparator.naturalOrder()).orElse(null), mark(g),
                    g.parts().stream().map(DeliveryGroups.Part::author).filter(Objects::nonNull).collect(Collectors.toSet()));
        }).toList();
    }

    @Override
    public Proofs proofs(AppUser me, String key, BigDecimal limit) {
        DeliveryGroups.Group g = groups(me).stream().filter(x -> x.key().equals(key)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("CHECK_LINE_NOT_FOUND", "Ligne de contrôle introuvable."));
        List<Proof> left = new ArrayList<>(g.invoices().stream().map(i -> new Proof("Facture " + (i.reference() == null ? "sans numéro" : i.reference()),
                null, i.date(), i.net(), "/stock/factures/" + i.id())).toList());
        if (!g.everyDeliveryInvoiced()) {
            left.add(new Proof("Livraison sans facture validée", "Sans facture, on ne sait pas combien cette livraison doit coûter.", null, null, null));
        }
        return new Proofs(left, g.parts().stream().map(p -> new Proof(p.number() == null ? "Paiement sans numéro" : p.number(),
                "Bon " + String.join(", ", p.refs()) + (p.paid() ? "" : " (en circuit)"), p.date(), p.amount(), "/tresorerie/operations/" + p.movementId())).toList());
    }

    /** Never shown as doubles, but said: nobody can check them. */
    @Override
    public String leftOut(AppUser me) {
        Integer n = jdbc.queryForObject(LIVING + """
                select count(*) from living l
                 where l.delivery_refs is null and l.nature in ('MATERIEL', 'LOCATION') and coalesce(l.money_kind, 'REAL') <> 'ADVANCE'
                   and not exists (select 1 from payment_allocation a join facture_delivery_ref d on d.facture_id = a.facture_id where a.movement_id = l.id)
                """, Integer.class, mine(me));
        if (n == null || n == 0) return null;
        return n == 1 ? "1 paiement de matériel ou de location ne donne aucun numéro de bon de livraison : il ne peut pas être contrôlé ici."
                : n + " paiements de matériel ou de location ne donnent aucun numéro de bon de livraison : ils ne peuvent pas être contrôlés ici.";
    }

    /** The parameters of LIVING. */
    private static Object[] mine(AppUser me) { return Stream.concat(Stream.of(me.getOrgId()), MoneySight.args(me).stream()).toArray(); }

    private List<DeliveryGroups.Group> groups(AppUser me) {
        List<DeliveryGroups.Part> parts = jdbc.query(PARTS, (rs, i) -> new DeliveryGroups.Part(rs.getObject("id", UUID.class), rs.getString("number"),
                rs.getObject("movement_date", LocalDate.class), "POSTED".equals(rs.getString("status")), rs.getBigDecimal("amount"),
                rs.getObject("party_id", UUID.class), rs.getString("party"), rs.getObject("project_id", UUID.class), rs.getString("project"),
                List.of(rs.getString("refs").split("\n")), List.of(rs.getString("keys").split("\n")), rs.getObject("created_by", UUID.class)), mine(me));
        List<DeliveryGroups.Invoice> invoices = jdbc.query(INVOICES, (rs, i) -> new DeliveryGroups.Invoice(rs.getObject("id", UUID.class), rs.getString("reference"),
                rs.getObject("invoice_date", LocalDate.class), rs.getBigDecimal("net_to_pay"), rs.getObject("supplier_party_id", UUID.class),
                rs.getString("key")), me.getOrgId(), me.getId());
        return DeliveryGroups.of(parts, invoices);
    }

    /** Every payment and every invoice of the group, whatever the order they are read in. */
    private static String mark(DeliveryGroups.Group g) {
        return Stream.concat(g.parts().stream().map(p -> "P" + p.movementId() + "=" + p.amount().toPlainString()),
                g.invoices().stream().map(i -> "F" + i.id() + "=" + i.net().toPlainString())).sorted().collect(Collectors.joining(","));
    }

    private static String label(DeliveryGroups.Group g) {
        List<String> refs = g.deliveries();
        String shown = String.join(", ", refs.subList(0, Math.min(3, refs.size())));
        return (refs.size() == 1 ? "Livraison " : "Livraisons ") + shown + (refs.size() > 3 ? " et " + (refs.size() - 3) + " de plus" : "");
    }
}
