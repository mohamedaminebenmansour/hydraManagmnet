package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.alert.AlertRules;
import tn.hydra.cash.operation.OperationPreview.Ask;
import tn.hydra.cash.UsualAmounts;
import tn.hydra.cash.rib.AccountCheck;
import tn.hydra.cash.voucher.PaymentModes;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static tn.hydra.cash.operation.OperationPreview.tnd;

/**
 * D249: what makes a payment look like a mistake: one that looks like another, a cheque number already used on the account, too much cash. The form says it before
 * sending and the sending asks again; what happens is a setting of the company (« Entreprise », tab « Contrôles »).
 */
@Component
public class PayChecks {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    /** Paid, or waiting for its approval: a draft, a cancelled or a refused one is not money. */
    static final String ALIVE = """
             and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id)
             and (m.status = 'POSTED' or m.status = 'DRAFT' and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))
            """;

    private final JdbcTemplate jdbc;
    private final ControlRules rules;
    private final ControlGate gate;
    private final AlertRules alerts;
    private final SubcontractorPapers papers;
    private final UsualAmounts usual;
    private final PaperNumber numbers;
    private final EndedPapers ended;
    private final HisMoney his;
    private final PaymentModes modes;
    private final AccountCheck accounts;

    PayChecks(JdbcTemplate jdbc, ControlRules rules, ControlGate gate, AlertRules alerts, SubcontractorPapers papers, UsualAmounts usual, PaperNumber numbers, EndedPapers ended, HisMoney his, PaymentModes modes, AccountCheck accounts) {
        this.accounts = accounts;
        this.modes = modes;
        this.his = his;
        this.ended = ended;
        this.numbers = numbers;
        this.usual = usual;
        this.papers = papers;
        this.jdbc = jdbc;
        this.rules = rules;
        this.gate = gate;
        this.alerts = alerts;
    }

    List<ControlGate.Point> points(AppUser me, Ask a, BigDecimal whole) { return gate.points(me.getOrgId(), found(me, a, whole)); }

    /** T338: money sent to a box. Only said. */
    List<ControlGate.Point> toBox(AppUser me, Ask a) { return usual.forBox(me.getOrgId(), a.toPotId(), a.amount()); }

    Optional<String> reckoning(AppUser me, Ask a, BigDecimal whole) { return his.reckoning(me, a, whole); }

    /** found: read before the payment was written, so that it does not see itself. */
    void pass(AppUser me, UUID movement, UUID project, UUID party, List<Found> found, String reason) {
        boolean second = accounts.waitsForSecond(me.getOrgId(), found);          // T461: the other person answers, not who sends
        List<Found> asked = second ? found.stream().filter(f -> f.control() != Control.PAY_ACCOUNT).toList() : found;
        gate.pass(me, "cash_movement", movement, project, asked, reason);
        if (gate.points(me.getOrgId(), asked).stream().anyMatch(p -> p.code() == Control.PAY_ACCOUNT && p.mode() == Control.Mode.REASON)) accounts.reasonAtSending(me, movement, party, reason);
    }

    /** a.amount: the money that leaves, after the tax kept. whole: with that tax, what this person is settled for (RS7). */
    List<Found> found(AppUser me, Ask a, BigDecimal whole) {
        List<Found> out = new ArrayList<>();
        if (a.partyId() != null) same(me, a, out);
        if (a.partyId() != null) credit(me, a, out);
        if ("CHEQUE".equals(a.paymentMode()) && a.fromPotId() != null && a.paymentRef() != null && !a.paymentRef().isBlank()) cheque(me, a, out);
        out.addAll(numbers.found(me, a.voucherNo(), a.projectId(), a.fromPotId(), a.partyId(), a.amount(), a.replaces()));
        // OP3: HYDRA makes no bon for it, so without its photo nothing shows what he signed.
        if (a.voucherNo() != null && !a.voucherNo().isBlank() && !a.paper() && modes.own(me.getOrgId()))
            out.add(new Found(Control.PAY_HAND_PHOTO, a.amount(), "Le bon n° " + a.voucherNo().trim() + " est écrit à la main : joignez sa photo ou son PDF."));
        if ("ESPECE".equals(a.paymentMode())) cash(me, a, out);
        accounts.found(me.getOrgId(), a.partyId(), a.paymentMode(), a.amount()).ifPresent(out::add);
        if (a.partyId() != null && a.factureId() == null && !"ADVANCE".equals(a.moneyKind())) withoutInvoice(me, a, out);
        if (a.factureId() == null) out.addAll(UsualAmounts.found(a.amount(), usual.ofPayment(me.getOrgId(), a.fromPotId(), a.partyId(), a.replaces(), a.amount())));
        his.found(me, a, whole, out.stream().anyMatch(f -> f.control() == Control.THOUSAND), out);
        out.addAll(papers.found(me, a));
        out.addAll(ended.found(me, a));
        return out;
    }

    /** T155 (FS4): the part of this payment that pays work already validated, whose invoice did not come. Money ahead of the work is said by {@link SubcontractorDue}. */
    private void withoutInvoice(AppUser me, Ask a, List<Found> out) {
        jdbc.query("""
                select least(?, greatest(hydra_sub_left(c.id, ?), 0))
                       - coalesce((select sum(hydra_sub_invoice_left(f.id, ?)) from facture f where f.sub_contract_id = c.id and f.status = 'VALIDATED'), 0)
                  from sub_contract c where c.org_id = ? and c.party_id = ? and c.project_id = hydra_cash_project(?, ?, null) and c.archived_at is null
                """, rs -> {
            BigDecimal bare = rs.getBigDecimal(1);
            if (bare != null && bare.signum() > 0) out.add(new Found(Control.SUB_NO_INVOICE, bare, tnd(bare) + " TND de ce paiement n'ont pas de facture. Demandez-la, ou écrivez pourquoi il n'y en a pas."));
        }, a.amount(), a.replaces(), a.replaces(), me.getOrgId(), a.partyId(), a.projectId(), a.fromPotId());
    }

    /** T451 (CF9): money received twice, said before it is written. */
    List<Found> received(AppUser me, Ask a) {
        List<Found> out = new ArrayList<>();
        if (a.partyId() == null) return out;
        int days = rules.limit(me.getOrgId(), Control.IN_SAME).intValue();
        jdbc.query("""
                select coalesce(m.number, ''), m.movement_date from cash_movement m
                 where m.org_id = ? and m.party_id = ? and m.movement_type = 'IN' and m.amount = ? and m.id is distinct from ?::uuid and m.status in ('POSTED', 'DRAFT')
                   and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id)
                   and m.movement_date between ?::date - ? and ?::date + ? and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                 order by m.movement_date desc limit 1
                """, rs -> {
            out.add(new Found(Control.IN_SAME, a.amount(), "Même client et même montant le " + rs.getDate(2).toLocalDate().format(DAY) + (rs.getString(1).isEmpty() ? "" : " (" + rs.getString(1) + ")")
                    + ". Regardez la banque : si c'est le même virement, n'écrivez rien."));
        }, me.getOrgId(), a.partyId(), a.amount(), a.replaces(), a.date(), days, a.date(), days, me.getId());
        return out;
    }

    List<ControlGate.Point> receivedPoints(AppUser me, Ask a) { return gate.points(me.getOrgId(), received(me, a)); }

    /** T451 (CF4): a credit note still in draft takes nothing off. */
    private void credit(AppUser me, Ask a, List<Found> out) {
        jdbc.query("""
                select coalesce(f.reference, 'sans numéro'), -f.amount_ttc from facture f
                 where f.org_id = ? and f.supplier_party_id = ? and f.status = 'DRAFT' and f.amount_ttc < 0 and hydra_sees_money(f.project_id, null, null, f.created_by, ?) order by f.amount_ttc limit 1
                """, rs -> {
            out.add(new Found(Control.PAY_CREDIT, rs.getBigDecimal(2), "L'avoir " + rs.getString(1) + " de " + tnd(rs.getBigDecimal(2)) + " TND n'est pas encore déduit. Écrivez-le depuis sa facture, puis payez le reste."));
        }, me.getOrgId(), a.partyId(), me.getId());
    }

    private void same(AppUser me, Ask a, List<Found> out) {
        int days = rules.limit(me.getOrgId(), Control.PAY_SAME).intValue();
        jdbc.query("""
                select coalesce(m.number, '') as number, m.movement_date, m.status from cash_movement m
                 where m.org_id = ? and m.party_id = ? and m.movement_type = 'OUT' and m.amount = ? and m.id is distinct from ?::uuid
                   and not (? and m.delivery_refs is not null)     -- BL4: both name their deliveries, the numbers decide
                   and m.movement_date between ?::date - ? and ?::date + ? and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                """ + ALIVE + " order by m.movement_date desc limit 1", rs -> {
            out.add(new Found(Control.PAY_SAME, a.amount(), "Même bénéficiaire et même montant le " + rs.getDate(2).toLocalDate().format(DAY)
                    + ("POSTED".equals(rs.getString(3)) ? " (payé" : " (en validation")
                    + (rs.getString(1).isEmpty() ? "" : ", " + rs.getString(1)) + "). Vérifiez que ce n'est pas le même paiement."));
        }, me.getOrgId(), a.partyId(), a.amount(), a.replaces(), !DeliveryRefs.read(a.deliveryRefs()).isEmpty(), a.date(), days, a.date(), days, me.getId());
    }

    /** One paper pays once. The number is read as on an invoice: spaces, dots and capitals do not count. One cheque may pay several invoices of the same person on the same day: that is not said. */
    private void cheque(AppUser me, Ask a, List<Found> out) {
        jdbc.query("""
                select m.payment_ref, m.movement_date, m.amount, p.name, hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?) from cash_movement m left join party p on p.id = m.party_id
                 where m.org_id = ? and m.from_pot_id = ? and m.movement_type = 'OUT' and m.payment_mode = 'CHEQUE' and m.id is distinct from ?::uuid
                   and hydra_invoice_key(m.payment_ref) = hydra_invoice_key(?) and hydra_invoice_key(?) <> ''
                   and (m.party_id is distinct from ?::uuid or m.movement_date <> ?)
                """ + ALIVE + " order by m.movement_date desc, m.created_at desc limit 1", rs -> {
            out.add(new Found(Control.PAY_CHEQUE, a.amount(), "Le chèque n° " + rs.getString(1) + " de ce compte est déjà utilisé le " + rs.getDate(2).toLocalDate().format(DAY)
                    + (rs.getBoolean(5) ? " : " + tnd(rs.getBigDecimal(3)) + " TND" + (rs.getString(4) == null ? "" : " à " + rs.getString(4)) : "") + ". Vérifiez le numéro sur le carnet."));
        }, me.getId(), me.getOrgId(), a.fromPotId(), a.replaces(), a.paymentRef(), a.paymentRef(), a.partyId(), a.date());
    }

    /** T29: cash on one invoice, in one or several payments. Said before the payment: afterwards nobody can repair it. */
    private void cash(AppUser me, Ask a, List<Found> out) {
        BigDecimal limit = alerts.cashLimit(me.getOrgId());
        if (limit == null) return;
        BigDecimal before = a.factureId() == null ? BigDecimal.ZERO : jdbc.queryForObject("""
                select coalesce(sum(p.amount), 0) from payment_allocation p join cash_movement m on m.id = p.movement_id
                 where p.org_id = ? and p.facture_id = ? and m.payment_mode = 'ESPECE' and m.status = 'POSTED'
                   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                """, BigDecimal.class, me.getOrgId(), a.factureId());
        BigDecimal total = before.add(a.amount());
        if (total.compareTo(limit) < 0) return;
        out.add(new Found(Control.PAY_CASH, total, "Espèces : " + tnd(total) + " TND" + (a.factureId() == null ? "" : " sur cette facture") + ", la limite est " + tnd(limit)
                + " TND. Choisissez un virement ou un chèque."));
    }
}
