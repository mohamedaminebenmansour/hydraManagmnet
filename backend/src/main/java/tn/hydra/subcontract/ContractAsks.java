package tn.hydra.subcontract;

import org.springframework.stereotype.Component;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.subcontract.ContractFacts.Fact;
import tn.hydra.subcontract.ContractFacts.Kind;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

/** T177: what a signed contract asks before a payment. The sentences say what is written in the contract, never what the law asks, and name no amount of the client. */
@Component
public class ContractAsks {

    private final ContractFacts facts;
    private final SubDues dues;
    private final ContractService contracts;

    ContractAsks(ContractFacts facts, SubDues dues, ContractService contracts) {
        this.facts = facts;
        this.dues = dues;
        this.contracts = contracts;
    }

    /** facture null: the payment is of his work, not of one invoice. */
    public void beforePayment(AppUser me, UUID contractId, String contract, UUID facture, BigDecimal amount, List<Found> out) {
        if (!contracts.signed(me, contractId)) return;
        Fact papers = ContractFacts.counting(facts.all(me.getOrgId(), contractId), LocalDate.now(SubcontractAccess.TUNIS)).get(Kind.PAPERS);
        // His workers have their own question (SUB_WORKERS_PAID), asked for each situation.
        String asked = papers == null ? "" : Arrays.stream(papers.choice().split(",")).filter(c -> !"WORKERS".equals(c)).map(Kind.PAPERS::said).collect(Collectors.joining(", "));
        if (!asked.isEmpty()) out.add(new Found(Control.SUB_PAPERS_DUE, amount, "Contrat " + contract + " : il doit donner avec chaque paiement : " + asked + ". Les avez-vous ?"));
        SubDues.Due due = dues.of(me).get(facture == null ? contractId : facture);
        if (due == null || due.waiting().signum() == 0 || amount == null) return;
        BigDecimal free = due.parts().stream().filter(p -> p.due() != null).map(SubDues.Part::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (amount.compareTo(free) > 0) {
            String why = due.parts().stream().filter(p -> p.due() == null).map(SubDues.Part::why).distinct().collect(Collectors.joining(" ; "));
            out.add(new Found(Control.SUB_BEFORE_CLIENT, amount, "Contrat " + contract + " : " + why.toLowerCase(Locale.FRANCE) + ". " + SubcontractWords.tnd(free) + " seulement ne l'attend pas."));
        }
    }
}
