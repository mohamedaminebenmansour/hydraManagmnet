package tn.hydra.check;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.subcontract.Account;
import tn.hydra.subcontract.AccountQuery;
import tn.hydra.subcontract.ContractDetail;
import tn.hydra.subcontract.SubcontractAccess;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** ST_PAID (W-10): a subcontractor is not paid more than his validated work and the advance his contract allows. Same figures as the page of the contract. */
@Component
@Order(1)
class PaidAboveWorkCheck implements Check {

    private final AccountQuery accounts;
    private final ContractDetail contracts;

    PaidAboveWorkCheck(AccountQuery accounts, ContractDetail contracts) {
        this.accounts = accounts;
        this.contracts = contracts;
    }

    @Override public String code() { return "ST_PAID"; }

    @Override public String question() { return "Avons-nous payé un sous-traitant plus que son travail ?"; }

    @Override public String sideA() { return "Travail validé et avance permise"; }

    @Override public String sideB() { return "Payé ou en circuit"; }

    @Override public String rule() {
        return "Payé ou en circuit ≤ dû sur les attachements validés (retenue et déductions enlevées) + plafond d'avance du contrat.";
    }

    @Override public String permission() { return SubcontractAccess.READ; }

    @Override
    public List<Line> lines(AppUser me, BigDecimal limit) {
        return accounts.standings(me).stream().map(s -> {
            BigDecimal a = s.account().due().add(s.account().advanceCap()), b = s.account().paid().add(s.account().inCircuit());
            return new Line(s.head().id().toString(), s.head().reference() + " — " + s.head().title(), s.head().partyName(), List.of(s.head().projectId()),
                    s.head().projectName(), a, b, s.lastPaid(), a.toPlainString() + "|" + b.toPlainString(), s.payers());
        }).toList();
    }

    @Override
    public Proofs proofs(AppUser me, String key, BigDecimal limit) {
        ContractDetail.Detail d = contracts.read(me, id(key));
        Account.Lines a = d.account();
        String page = "/sous-traitants/" + d.contract().id();
        List<Proof> left = new ArrayList<>();
        d.attachments().stream().filter(x -> "VALIDATED".equals(x.status()))
                .forEach(x -> left.add(new Proof(d.opening() != null && x.id().equals(d.opening().id()) ? "Situation de départ (n°" + x.number() + ")" : "Attachement n°" + x.number(), "Validé par " + (x.validatedBy() == null ? "—" : x.validatedBy()), x.periodEnd(),
                        x.periodAmount(), page)));
        add(left, "TVA", a.vat());
        add(left, "Retenue de garantie", a.retention().negate());
        add(left, "Fournitures données", a.supplied().negate());
        add(left, "Payé pour son compte", a.paidForHim().negate());
        if (a.late().signum() != 0) add(left, "Retard", a.late().negate());
        add(left, "Plafond d'avance du contrat", a.advanceCap());
        List<Proof> right = d.payments().stream().filter(p -> !"COVERED".equals(p.state()))
                .map(p -> p.id() == null ? new Proof("Situation de départ", p.label(), p.date(), p.amount(), page)
                        : new Proof(p.number() == null ? "Paiement sans numéro" : p.number(), p.label() + ("PAID".equals(p.state()) ? "" : " (en circuit)"), p.date(),
                                p.amount(), "/tresorerie/operations/" + p.id())).toList();
        return new Proofs(left, right);
    }

    private static void add(List<Proof> to, String label, BigDecimal amount) {
        if (amount.signum() != 0) to.add(new Proof(label, null, null, amount, null));
    }

    private static UUID id(String key) {
        try {
            return UUID.fromString(key);
        } catch (IllegalArgumentException e) {
            throw new ResourceNotFoundException("CHECK_LINE_NOT_FOUND", "Ligne de contrôle introuvable.");
        }
    }
}
