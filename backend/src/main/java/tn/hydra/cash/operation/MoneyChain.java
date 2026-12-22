package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T69: where one operation comes from and where the money is: order, delivery, invoice, visa, payment, account, chantier.
 * It reads only what already exists; nothing is stored. A link the person may not open has no id.
 */
@Service
public class MoneyChain {

    /** code: ORDER, DELIVERY, INVOICE, VISA, PAYMENT, RECEIPT, BANK, BOX, SITE. state: DONE, NOW (waits), TODO, NONE (does not exist), BAD (refused, cancelled). */
    public record Link(String code, String state, String text, LocalDate date, UUID id) {}

    private static final String SQL = """
            select m.movement_type, m.status, m.number, m.movement_date, m.amount, m.received_amount, m.process_instance_id,
                   bc.id as bc, bc.number as bc_no, coalesce(d.ordered, 0) as ordered, coalesce(d.received, 0) as received,
                   array_to_string(m.delivery_refs, ', ') as refs, f.id as inv, coalesce(f.reference, 'sans numéro') as inv_ref, f.invoice_date,
                   v.step, v.comment, v.status as visa, v.decided, fp.id as from_id, fp.name as from_name, fp.type as from_type,
                   tp.id as to_id, tp.name as to_name, tp.type as to_type, p.id as site, p.name as site_name,
                   (select min(b.seen_on) from bank_seen b where b.movement_id = m.id and b.org_id = m.org_id) as seen
              from cash_movement m
              left join lateral (select a.facture_id from payment_allocation a where a.movement_id = m.id and a.org_id = m.org_id order by a.created_at limit 1) al on true
              left join facture f on f.id = coalesce(al.facture_id, m.facture_id) and f.org_id = m.org_id
              left join purchase_order bc on bc.id = coalesce(m.bc_id, f.bc_id) and bc.org_id = m.org_id
              left join lateral (select sum(l.qty_ordered) as ordered, sum(least(l.received, l.qty_ordered)) as received
                                   from purchase_line_state l where l.bc_id = bc.id and l.org_id = m.org_id) d on true
              left join cash_pot fp on fp.id = m.from_pot_id and fp.org_id = m.org_id
              left join cash_pot tp on tp.id = m.to_pot_id and tp.org_id = m.org_id
              left join project p on p.id = m.project_id and p.org_id = m.org_id
              left join lateral (
                   select s.name as step, s.comment, case when i.status = 'RUNNING' then 'NOW' when i.status = 'COMPLETED' then 'DONE'
                               when i.status = 'REJECTED' then 'BAD' else 'NONE' end as status, s.completed_at::date as decided
                     from process_instance i join process_step_instance s on s.instance_id = i.id
                    where i.subject_id = m.id and i.org_id = m.org_id and i.subject_type = 'CASH_MOVEMENT' and s.status in ('PENDING', 'REJECTED', 'DONE')
                    order by i.created_at desc, (s.status = 'PENDING') desc, (s.status = 'REJECTED') desc, s.step_order desc limit 1) v on true
             where m.id = ? and m.org_id = ? and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
            """;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public MoneyChain(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public List<Link> of(Authentication auth, UUID movement) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        return jdbc.query(SQL, (rs, i) -> links(auth, rs), movement, me.getOrgId(), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Opération introuvable"));
    }

    private List<Link> links(Authentication auth, ResultSet rs) throws SQLException {
        List<Link> out = new ArrayList<>();
        String type = rs.getString("movement_type");
        String status = rs.getString("status");
        boolean gone = "POSTED".equals(status);
        boolean cancelled = "VOID".equals(status);
        if ("OUT".equals(type)) {
            papers(auth, rs, out);
            String visa = rs.getString("visa");
            if (visa != null && !"NONE".equals(visa)) {
                String comment = rs.getString("comment");
                out.add(new Link("VISA", visa, switch (visa) {
                    case "NOW" -> "Attend : " + rs.getString("step");
                    case "BAD" -> "Refusé" + (comment == null || comment.isBlank() ? "" : " : " + comment);
                    default -> "Validé";
                }, date(rs, "decided"), rs.getObject("process_instance_id", UUID.class)));
            }
        }
        String number = rs.getString("number");
        boolean road = "IN_TRANSIT".equals(status);
        out.add(new Link("PAYMENT", cancelled ? "BAD" : gone || road ? "DONE" : "TODO",
                cancelled ? "Annulé" : gone || road ? number == null ? "Fait" : number : "L'argent n'a pas bougé", gone || road ? date(rs, "movement_date") : null, null));
        if (cancelled) return out;
        account(rs, out, "from", gone || road);
        if ("TRANSFER".equals(type)) {
            BigDecimal got = rs.getBigDecimal("received_amount");
            boolean part = got != null && got.compareTo(rs.getBigDecimal("amount")) < 0;
            out.add(new Link("RECEIPT", part ? "BAD" : gone ? "DONE" : road ? "NOW" : "TODO",
                    part ? "Reçu en partie" : gone ? "Reçu" : "Attend la réception", null, null));
        }
        account(rs, out, "to", gone);
        if (rs.getObject("site") != null && !"TRANSFER".equals(type)) {
            out.add(new Link("SITE", gone ? "DONE" : "TODO", rs.getString("site_name"), null, may(auth, "PERM_PROJECT_READ", rs, "site")));
        }
        return out;
    }

    /** Without an invoice it is said; an order or a delivery is shown only when there is one. */
    private static void papers(Authentication auth, ResultSet rs, List<Link> out) throws SQLException {
        String refs = rs.getString("refs");
        if (rs.getObject("bc") != null) {
            out.add(new Link("ORDER", "DONE", rs.getString("bc_no"), null, may(auth, "PERM_PURCHASE_READ", rs, "bc")));
            BigDecimal ordered = rs.getBigDecimal("ordered");
            BigDecimal received = rs.getBigDecimal("received");
            boolean none = received.signum() == 0;
            boolean all = !none && received.compareTo(ordered) >= 0;
            out.add(new Link("DELIVERY", all ? "DONE" : none && refs == null ? "NONE" : "NOW",
                    all ? "Tout est reçu" : none ? refs == null ? "Rien n'est reçu" : "BL " + refs : "Reçu en partie", null, null));
        } else if (refs != null) {
            out.add(new Link("DELIVERY", "DONE", "BL " + refs, null, null));
        }
        boolean invoice = rs.getObject("inv") != null;
        out.add(new Link("INVOICE", invoice ? "DONE" : "NONE", invoice ? rs.getString("inv_ref") : "Pas de facture liée",
                invoice ? date(rs, "invoice_date") : null, may(auth, "PERM_INVOICE_READ", rs, "inv")));
    }

    private static void account(ResultSet rs, List<Link> out, String side, boolean moved) throws SQLException {
        String name = rs.getString(side + "_name");
        if (name == null) return;
        boolean bank = "BANK".equals(rs.getString(side + "_type"));
        LocalDate seen = bank ? date(rs, "seen") : null;
        out.add(new Link(bank ? "BANK" : "BOX", !moved ? "TODO" : bank && seen == null ? "NOW" : "DONE",
                name + (!moved || !bank ? "" : seen == null ? ", pas encore vue sur le relevé" : ", vue sur le relevé"), seen, rs.getObject(side + "_id", UUID.class)));
    }

    private static UUID may(Authentication auth, String right, ResultSet rs, String column) throws SQLException {
        return auth.getAuthorities().stream().anyMatch(a -> right.equals(a.getAuthority())) ? rs.getObject(column, UUID.class) : null;
    }

    private static LocalDate date(ResultSet rs, String column) throws SQLException { return rs.getObject(column, LocalDate.class); }
}
