package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * The delivery notes a payment pays (T37 A4, spec bon-de-livraison.md BL1–BL9). Two payments are the same one when they carry the
 * same delivery number of the same supplier, not when they have the same amount. Everything is said, nothing is blocked: a delivery
 * may be paid in two parts.
 */
@Service
public class DeliveryRefs {

    /** BL2: materials and machine days are proved by a delivery note. */
    private static final Set<String> PROVED_BY_DELIVERY = Set.of("MATERIEL", "LOCATION");
    private static final int MOST = 20;
    private static final int LONGEST = 40;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** What the approver reads. noNumber: a number was expected and none was given; reason: what was written instead. */
    public record View(List<String> refs, boolean noNumber, String reason, List<String> warnings) {}

    private final JdbcTemplate jdbc;

    public DeliveryRefs(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** BL1: several numbers separated by a comma, a semicolon or a new line; the same one twice counts once. */
    public static List<String> read(String text) {
        if (text == null) return List.of();
        Set<String> out = new LinkedHashSet<>();
        for (String part : text.split("[,;\\r\\n]+")) {
            String ref = part.trim().replaceAll("\\s+", " ");
            if (ref.isEmpty()) continue;
            if (ref.length() > LONGEST || ref.chars().noneMatch(Character::isLetterOrDigit)) {
                throw new BadRequestException("DELIVERY_REF_INVALID", "Numéro de bon de livraison illisible : « "
                        + (ref.length() > LONGEST ? ref.substring(0, LONGEST) + "…" : ref) + " ». Séparez les numéros par une virgule.");
            }
            out.add(ref);
        }
        if (out.size() > MOST) {
            throw new BadRequestException("DELIVERY_REF_TOO_MANY", "Au plus " + MOST + " bons de livraison par paiement.");
        }
        return List.copyOf(out);
    }

    /** BL2: a payment sent for materials or machine days, without an invoice, gives the number or says why there is none. */
    static void require(OperationService.Request r) {
        if (r.factureId() == null && !"ADVANCE".equals(r.moneyKind()) && r.nature() != null
                && PROVED_BY_DELIVERY.contains(r.nature().trim().toUpperCase(Locale.ROOT))
                && read(r.deliveryRefs()).isEmpty() && (r.noInvoiceReason() == null || r.noInvoiceReason().isBlank())) {
            throw new BadRequestException("DELIVERY_REF_REQUIRED",
                    "Indiquez le numéro du bon de livraison, ou expliquez pourquoi il n'y en a pas.");
        }
    }

    /** Written on the draft, before any visa: what the visa sees is what is kept. */
    public void write(UUID org, UUID movementId, List<String> refs) {
        jdbc.update("""
                update cash_movement set delivery_refs = string_to_array(nullif(?, ''), chr(10))
                 where id = ? and org_id = ? and status = 'DRAFT' and delivery_refs is distinct from string_to_array(nullif(?, ''), chr(10))
                """, lines(refs), movementId, org, lines(refs));
    }

    /** For the forms: an invoice brings the number of its own delivery. */
    public List<String> check(AppUser me, UUID party, UUID facture, List<String> typed, UUID except) {
        List<String> refs = facture == null ? typed : jdbc.queryForList("""
                select delivery_ref from facture_delivery_ref where facture_id = ? and org_id = ?
                """, String.class, facture, me.getOrgId());
        return warnings(me, party, facture, refs, except);
    }

    public View of(AppUser me, UUID movementId) {
        return jdbc.query("""
                select array_to_string(m.delivery_refs, chr(10)) as refs,
                       case when m.delivery_refs is null then m.party_id else hydra_delivery_party(m.id, m.party_id) end as party_id, m.facture_id, m.no_invoice_reason,
                       m.status = 'DRAFT' and m.movement_type = 'OUT' and m.facture_id is null and m.delivery_refs is null
                         and coalesce(m.money_kind, 'REAL') <> 'ADVANCE' and coalesce(m.nature, '') in ('MATERIEL', 'LOCATION') as no_number
                  from cash_movement m
                 where m.id = ? and m.org_id = ? and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                """, (rs, i) -> {
            List<String> refs = read(rs.getString("refs"));
            UUID facture = rs.getObject("facture_id", UUID.class);
            return new View(refs, rs.getBoolean("no_number"), rs.getString("no_invoice_reason"),
                    check(me, rs.getObject("party_id", UUID.class), facture, refs, movementId));
        }, movementId, me.getOrgId(), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Opération introuvable"));
    }

    /** BL4 and BL5: other living payments with one of these numbers, then a validated invoice of the same delivery. */
    private List<String> warnings(AppUser me, UUID party, UUID facture, List<String> refs, UUID except) {
        List<String> out = new ArrayList<>();
        if (party == null || refs.isEmpty()) return out;
        out.addAll(jdbc.query("""
                select x.ref, m.amount, m.movement_date, m.status, coalesce(m.number, '') as number
                  from cash_movement m cross join lateral unnest(m.delivery_refs) as x(ref)
                 where m.org_id = ? and m.delivery_refs is not null and hydra_delivery_party(m.id, m.party_id) = ? and m.movement_type = 'OUT' and m.id is distinct from ?::uuid and m.reverses_id is null
                   and not exists (select 1 from cash_movement r where r.reverses_id = m.id)
                   and (m.status = 'POSTED' or m.status = 'DRAFT' and exists (
                         select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))
                   and hydra_bl_key(x.ref) in (select hydra_bl_key(y) from unnest(string_to_array(?, chr(10))) y)
                   and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                 order by m.movement_date desc, m.created_at desc limit 3
                """, (rs, i) -> "Bon de livraison " + rs.getString("ref") + " : "
                + ("POSTED".equals(rs.getString("status")) ? "déjà payé " : "un paiement de ") + tnd(rs.getBigDecimal("amount")) + " TND"
                + ("POSTED".equals(rs.getString("status")) ? " le " : " attend déjà une validation, daté du ") + day(rs.getObject("movement_date", LocalDate.class))
                + (rs.getString("number").isEmpty() ? "" : " (" + rs.getString("number") + ")") + ". Vérifiez avant de payer une deuxième fois.",
                me.getOrgId(), party, except, lines(refs), me.getId()));
        if (facture == null) {
            out.addAll(jdbc.query("""
                    select d.delivery_ref as ref, f.reference as invoice
                      from facture f join facture_delivery_ref d on d.facture_id = f.id and d.org_id = f.org_id
                     where f.org_id = ? and f.supplier_party_id = ? and f.status = 'VALIDATED'
                       and hydra_bl_key(d.delivery_ref) in (select hydra_bl_key(y) from unnest(string_to_array(?, chr(10))) y)
                       and hydra_sees_project(f.project_id, ?, 'CASH_READ')
                     order by f.invoice_date desc limit 3
                    """, (rs, i) -> "Bon de livraison " + rs.getString("ref") + " : il est dans la facture "
                    + (rs.getString("invoice") == null ? "sans numéro" : rs.getString("invoice")) + ". Payez cette facture plutôt que le bon seul.",
                    me.getOrgId(), party, lines(refs), me.getId()));
        }
        return out;
    }

    /** T69: BL4 and BL5 for several payments at once, yes or no: another living payment has one of their numbers, or a validated invoice has it. */
    public Set<UUID> seenElsewhere(UUID org, Collection<UUID> movements) {
        return Set.copyOf(jdbc.queryForList("""
                with mine as (
                  select m.id, m.facture_id, hydra_delivery_party(m.id, m.party_id) as party_id, hydra_bl_key(x.ref) as key
                    from cash_movement m
                   cross join lateral (select unnest(m.delivery_refs) as ref where m.facture_id is null
                                        union all select d.delivery_ref from facture_delivery_ref d where d.facture_id = m.facture_id and d.org_id = m.org_id) x
                   where m.org_id = ? and m.id = any (?))
                select distinct mine.id from mine
                 where exists (select 1 from cash_movement o cross join lateral unnest(o.delivery_refs) as y(ref)
                                where o.org_id = ? and o.id <> mine.id and o.movement_type = 'OUT' and o.reverses_id is null
                                  and hydra_delivery_party(o.id, o.party_id) = mine.party_id and hydra_bl_key(y.ref) = mine.key
                                  and not exists (select 1 from cash_movement r where r.reverses_id = o.id)
                                  and (o.status = 'POSTED' or o.status = 'DRAFT' and exists (
                                        select 1 from process_instance i where i.id = o.process_instance_id and i.status = 'RUNNING')))
                    or mine.facture_id is null and exists (
                         select 1 from facture f join facture_delivery_ref d on d.facture_id = f.id and d.org_id = f.org_id
                          where f.org_id = ? and f.supplier_party_id = mine.party_id and f.status = 'VALIDATED' and hydra_bl_key(d.delivery_ref) = mine.key)
                """, UUID.class, org, movements.toArray(UUID[]::new), org, org));
    }

    /** As the database reads them: one number a line. */
    public static String lines(List<String> refs) {
        return String.join("\n", refs);
    }

    private static String day(LocalDate d) {
        return d.format(DAY);
    }

    private static String tnd(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRANCE);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.000", symbols).format(amount);
    }
}
