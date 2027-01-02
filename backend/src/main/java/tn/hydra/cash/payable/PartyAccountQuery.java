package tn.hydra.cash.payable;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T451 (docs/modules/cash/compte-fournisseur.md CO1 to CO6): the account of a supplier as we read it, and why his own statement may say another balance.
 * Nothing is stored: the rest of each invoice comes from « facture_balance », the same as « À payer ».
 */
@Service
public class PartyAccountQuery {

    /** kind: INVOICE or CREDIT. state: DRAFT, TO_PAY, LATE, PAID or CREDIT. amount: TTC, negative for a credit note. left: 0 for a draft, which is not owed yet. paper: the scan, or null. */
    public record InvoiceRow(UUID id, String reference, UUID projectId, String projectName, LocalDate date, LocalDate dueDate, String state, BigDecimal amount, BigDecimal paid, BigDecimal left, UUID creditOf, UUID documentId) {}

    /** unlinked: money already paid to him that no invoice explains; it is not taken off « left ». */
    public record Account(BigDecimal left, BigDecimal unlinked, int drafts, BigDecimal draftAmount, List<InvoiceRow> invoices) {}

    /** difference: his balance less ours. why: what explains it, the surest first. */
    public record Compared(BigDecimal ours, BigDecimal his, BigDecimal difference, List<String> why) {}

    /** What could make his balance differ from ours, and by how much. */
    record Cause(BigDecimal effect, String text) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public PartyAccountQuery(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Account read(Authentication auth, UUID party) { return account(me(auth, party), party); }

    @Transactional(readOnly = true)
    public Compared compare(Authentication auth, UUID party, BigDecimal his) {
        if (his == null || his.scale() > 3) throw new BadRequestException("STATEMENT_AMOUNT", "Écrivez le solde de son relevé, avec 3 chiffres après la virgule au plus.");
        AppUser me = me(auth, party);
        BigDecimal ours = account(me, party).left(), difference = his.subtract(ours);
        return new Compared(ours, his, difference, why(difference, causes(me, party)));
    }

    private AppUser me(Authentication auth, UUID party) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        if (jdbc.queryForList("select 1 from party where id = ? and org_id = ?", party, me.getOrgId()).isEmpty()) throw new ResourceNotFoundException("PARTY_NOT_FOUND", "Tiers introuvable");
        return me;
    }

    private Account account(AppUser me, UUID party) {
        List<InvoiceRow> rows = jdbc.query("""
                select f.id, f.reference, f.project_id, p.name, f.invoice_date, f.due_date, f.status, f.amount_ttc, b.paid, b.left_to_pay, f.credit_of, f.document_id, f.due_date < current_date
                  from facture f join project p on p.id = f.project_id join facture_balance b on b.facture_id = f.id
                 where f.org_id = ? and f.supplier_party_id = ? and f.status <> 'CANCELLED' and (? or hydra_sees_project(f.project_id, ?, 'INVOICE_READ')) order by f.invoice_date desc, f.created_at desc
                """, (rs, i) -> {
            boolean draft = "DRAFT".equals(rs.getString(7));
            BigDecimal amount = rs.getBigDecimal(8) == null ? BigDecimal.ZERO : rs.getBigDecimal(8), left = draft ? BigDecimal.ZERO : rs.getBigDecimal(10);
            String state = draft ? "DRAFT" : amount.signum() < 0 ? "CREDIT" : left.signum() <= 0 ? "PAID" : rs.getBoolean(13) ? "LATE" : "TO_PAY";
            return new InvoiceRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class), state, amount,
                    rs.getBigDecimal(9), left, rs.getObject(11, UUID.class), rs.getObject(12, UUID.class));
        }, me.getOrgId(), party, Boolean.TRUE.equals(me.getIsOwner()), me.getId());
        List<InvoiceRow> drafts = rows.stream().filter(r -> "DRAFT".equals(r.state())).toList();
        BigDecimal unlinked = unlinked(me, party).stream().map(Cause::effect).reduce(BigDecimal.ZERO, BigDecimal::add).negate();
        return new Account(rows.stream().map(InvoiceRow::left).reduce(BigDecimal.ZERO, BigDecimal::add), unlinked, drafts.size(), drafts.stream().map(InvoiceRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add), rows);
    }

    /** CO4: an advance or a payment without its invoice. He counted it, we did not take it off. */
    private List<Cause> unlinked(AppUser me, UUID party) {
        return jdbc.query("""
                select m.movement_date, m.amount - coalesce((select sum(a.amount) from payment_allocation a where a.movement_id = m.id), 0) as rest from cash_movement m
                 where m.org_id = ? and m.party_id = ? and m.movement_type = 'OUT' and m.status = 'POSTED' and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id)
                   and not exists (select 1 from sub_contract c where c.party_id = m.party_id and c.org_id = m.org_id) and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                   and m.amount > coalesce((select sum(a.amount) from payment_allocation a where a.movement_id = m.id), 0) order by m.movement_date desc
                """, (rs, i) -> new Cause(rs.getBigDecimal(2).negate(), "Le paiement du " + day(rs.getObject(1, LocalDate.class)) + " de " + AllocationService.tnd(rs.getBigDecimal(2))
                + " TND n'est lié à aucune facture : liez-le dans « Sans facture »."), me.getOrgId(), party, me.getId());
    }

    private List<Cause> causes(AppUser me, UUID party) {
        List<Cause> out = new ArrayList<>();
        for (InvoiceRow r : account(me, party).invoices()) {
            String name = (r.reference() == null ? "sans numéro" : r.reference()) + " du " + day(r.date());
            if ("DRAFT".equals(r.state())) out.add(new Cause(r.amount(), (r.amount().signum() < 0 ? "L'avoir " : "La facture ") + name + " est encore en brouillon chez vous : " + AllocationService.tnd(r.amount().abs()) + " TND."));
            else if ("CREDIT".equals(r.state())) out.add(new Cause(r.amount().negate(), "Il n'a peut-être pas compté son avoir " + name + " : " + AllocationService.tnd(r.amount().negate()) + " TND."));
            else if (r.left().signum() > 0) out.add(new Cause(r.left().negate(), "Il n'a peut-être pas compté la facture " + name + " : " + AllocationService.tnd(r.left()) + " TND."));
        }
        out.addAll(unlinked(me, party));
        jdbc.query("""
                select m.movement_date, sum(a.amount), a.state from payment_allocation_state a join facture f on f.id = a.facture_id join cash_movement m on m.id = a.movement_id
                 where f.org_id = ? and f.supplier_party_id = ? and a.state <> 'NONE' and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?) group by m.id, m.movement_date, a.state order by m.movement_date desc limit 50
                """, rs -> {
            out.add(new Cause(rs.getBigDecimal(2), ("IN_PROGRESS".equals(rs.getString(3)) ? "Un paiement de " + AllocationService.tnd(rs.getBigDecimal(2)) + " TND attend encore une validation : il ne l'a pas reçu."
                    : "Il n'a peut-être pas compté votre paiement du " + day(rs.getObject(1, LocalDate.class)) + " : " + AllocationService.tnd(rs.getBigDecimal(2)) + " TND.")));
        }, me.getOrgId(), party, me.getId());
        jdbc.query("""
                select m.movement_date, sum(w.amount) from payment_withholding_state w join facture f on f.id = w.facture_id join cash_movement m on m.id = w.movement_id
                 where f.org_id = ? and f.supplier_party_id = ? and w.state <> 'NONE' and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?) group by m.id, m.movement_date order by m.movement_date desc limit 50
                """, rs -> {
            out.add(new Cause(rs.getBigDecimal(2), "Il n'a peut-être pas compté la retenue à la source du " + day(rs.getObject(1, LocalDate.class)) + " : " + AllocationService.tnd(rs.getBigDecimal(2)) + " TND. Donnez-lui son certificat."));
        }, me.getOrgId(), party, me.getId());
        return out;
    }

    /** CO5: one paper that is exactly the difference, then two papers together, then what goes the same way. */
    static List<String> why(BigDecimal difference, List<Cause> causes) {
        if (difference.signum() == 0) return List.of("Les deux soldes sont égaux.");
        List<String> one = causes.stream().filter(c -> c.effect().compareTo(difference) == 0).map(Cause::text).limit(3).toList();
        if (!one.isEmpty()) return one;
        for (int i = 0; i < causes.size(); i++) {
            for (int j = i + 1; j < causes.size(); j++) {
                if (causes.get(i).effect().add(causes.get(j).effect()).compareTo(difference) == 0) return List.of(causes.get(i).text(), causes.get(j).text());
            }
        }
        List<String> out = new ArrayList<>();
        out.add(difference.signum() > 0 ? "Aucun papier ne fait juste cette différence. Il compte peut-être une facture que vous n'avez pas : demandez-lui son relevé ligne par ligne."
                : "Aucun papier ne fait juste cette différence. Il compte peut-être un paiement ou un avoir que vous n'avez pas : demandez-lui son relevé ligne par ligne.");
        causes.stream().filter(c -> c.effect().signum() == difference.signum()).limit(4).map(Cause::text).forEach(out::add);
        return out;
    }

    private static String day(LocalDate d) { return d.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")); }
}
