package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.operation.OperationPreview.Ask;
import tn.hydra.cash.source.PaymentSources;
import tn.hydra.cash.voucher.Reckoning;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.subcontract.Account;
import tn.hydra.subcontract.HisAccount;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static tn.hydra.cash.operation.OperationPreview.tnd;

/**
 * T431 (docs/product/FINANCE-FAULTS.md FF8 to FF11): the payment of a subcontractor against his own account: more than what is left to him, a comma in the wrong place, no paper behind it, or paid to somebody else in his place.
 * The amount due is the one of his account, never calculated here. whole: what he is settled for, before the tax kept for the State.
 */
@Component
class HisMoney {

    private static final List<BigDecimal> COMMAS = List.of(BigDecimal.TEN, new BigDecimal(100), new BigDecimal(1000));

    private final JdbcTemplate jdbc;
    private final SubcontractorDue due;
    private final PaymentSources sources;

    HisMoney(JdbcTemplate jdbc, SubcontractorDue due, PaymentSources sources) {
        this.jdbc = jdbc;
        this.due = due;
        this.sources = sources;
    }

    void found(AppUser me, Ask a, BigDecimal whole, boolean unusual, List<Found> out) {
        if ("ADVANCE".equals(a.moneyKind())) return;                                     // an advance has its own sentence, with the limit of the contract
        BigDecimal left = ofSomethingElse(me, a) ? null : left(me, a);
        if (left != null) {
            Optional<Account.Lines> seen = due.account(me, a);
            if (!unusual && a.factureId() == null && seen.isPresent()) comma(left, whole).or(() -> commaOfBefore(me, a, whole)).ifPresent(out::add);
            if (whole.compareTo(left) > 0) out.add(new Found(Control.PAY_OVER_DUE, whole.subtract(left.max(BigDecimal.ZERO)),
                    seen.map(x -> SubcontractorDue.line(x, whole).text()).orElse("Ce paiement dépasse ce qui reste dû à ce sous-traitant. Demandez son compte au bureau avant de payer.")));
        }
        if (!a.explained()) noPaper(me, a, left, out);
        if (a.forPartyId() != null && a.factureId() == null && !a.forPartyId().equals(a.partyId())) otherPerson(me, a, out);
    }

    /** FF15: how the amount was found, kept with the bon. Empty: not a payment of his work. */
    Optional<String> reckoning(AppUser me, Ask a, BigDecimal whole) {
        if ("ADVANCE".equals(a.moneyKind()) || ofSomethingElse(me, a)) return Optional.empty();
        return due.account(me, a).map(x -> {
            List<Reckoning.Row> out = new ArrayList<>(HisAccount.rows(x, x.vat().signum() != 0).stream().map(r -> new Reckoning.Row(r.code(), r.amount(), r.sign())).toList());
            out.add(new Reckoning.Row("THIS", whole, 0));
            if (whole.compareTo(a.amount()) != 0) {
                out.add(new Reckoning.Row("WITHHELD", whole.subtract(a.amount()), -1));
                out.add(new Reckoning.Row("NET", a.amount(), 0));
            }
            return Reckoning.json(out);
        });
    }

    /** What is left to him on this chantier, whoever asks; null when he has no contract there. */
    private BigDecimal left(AppUser me, Ask a) {
        if (a.partyId() == null) return null;
        return jdbc.queryForObject("""
                select (select hydra_sub_left(c.id, ?) from sub_contract c where c.org_id = ? and c.party_id = ? and c.project_id = hydra_cash_project(?, ?, null) and c.archived_at is null order by c.created_at limit 1)
                """, BigDecimal.class, a.replaces(), me.getOrgId(), a.partyId(), a.projectId(), a.fromPotId());
    }

    /** The invoice of a hired machine, not of his work: it does not move his account (FS5). */
    private boolean ofSomethingElse(AppUser me, Ask a) {
        return a.factureId() != null && jdbc.queryForObject("select count(*) from facture where id = ? and org_id = ? and sub_contract_id is null", Integer.class, a.factureId(), me.getOrgId()) > 0;
    }

    /** FF9: the amount due with its comma one, two or three places too far. Exact: any other amount is not guessed. */
    static Optional<Found> comma(BigDecimal left, BigDecimal whole) {
        if (left == null || left.signum() <= 0) return Optional.empty();
        return COMMAS.stream().filter(t -> left.multiply(t).compareTo(whole) == 0).findFirst().map(t -> new Found(Control.THOUSAND, whole,
                tnd(whole) + " TND : c'est " + t.toPlainString() + " fois ce qui lui reste dû. Vérifiez la virgule, dinars ou millimes. Vouliez-vous dire " + tnd(left) + " TND ?", left));
    }

    /** FF9, when nothing is left: the same amount was just paid to him, and comes back with its comma elsewhere. Exact too. */
    private Optional<Found> commaOfBefore(AppUser me, Ask a, BigDecimal whole) {
        return jdbc.queryForList("""
                select w.whole from cash_movement m cross join lateral (select m.amount + hydra_movement_withheld(m.id) as whole) w where m.org_id = ? and m.party_id = ? and m.project_id = hydra_cash_project(?, ?, null) and m.movement_type = 'OUT' and m.status <> 'VOID' and m.reverses_id is null and m.amount > 0
                   and m.id is distinct from ? and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED') and ? in (w.whole * 10, w.whole * 100, w.whole * 1000)
                 order by m.movement_date desc, m.created_at desc limit 1
                """, BigDecimal.class, me.getOrgId(), a.partyId(), a.projectId(), a.fromPotId(), a.replaces(), whole).stream().findFirst()
                .map(was -> new Found(Control.THOUSAND, whole, tnd(whole) + " TND : c'est " + whole.divide(was).toPlainString() + " fois un paiement déjà fait à ce sous-traitant (" + tnd(was) + " TND). Vérifiez la virgule, dinars ou millimes.", was));
    }

    /** FF10: his account is a proof while work is due to him. When nothing is due, it proves nothing. */
    private void noPaper(AppUser me, Ask a, BigDecimal left, List<Found> out) {
        boolean deliveries = !DeliveryRefs.read(a.deliveryRefs()).isEmpty();
        Optional<String> source = sources.before(me, a.projectId(), a.fromPotId(), a.partyId(), a.forPartyId(), a.factureId() != null, deliveries, a.order(), a.paper());
        boolean nothingDue = source.filter("SUBCONTRACT"::equals).isPresent() && a.forPartyId() == null && left != null && left.signum() <= 0 && !deliveries && !a.order() && !a.paper();
        if (source.isEmpty() || nothingDue) out.add(new Found(Control.PAY_NO_PAPER, a.amount(), NO_PAPER));
    }

    static final String NO_PAPER = "Aucun document lié : ajoutez le justificatif, ou choisissez la raison.";

    /** FF11: the money goes to one, and counts on the account of another. A supplier paid for him is usual; another subcontractor or a person is not. */
    private void otherPerson(AppUser me, Ask a, List<Found> out) {
        jdbc.query("""
                select p.name, f.name from party p join party f on f.id = ? and f.org_id = p.org_id
                 where p.id = ? and p.org_id = ? and (p.is_sub or not p.is_supplier) and hydra_on_sub_account(p.org_id, hydra_cash_project(?, ?, null), null, f.id)
                """, rs -> {
            out.add(new Found(Control.PAY_OTHER_PERSON, a.amount(), "L'argent part chez " + rs.getString(1) + ", et il compte pour " + rs.getString(2) + ". Gardez l'accord écrit de " + rs.getString(2)
                    + " : sans lui, il peut dire qu'une autre personne a reçu son argent."));
        }, a.forPartyId(), a.partyId(), me.getOrgId(), a.projectId(), a.fromPotId());
    }
}
