package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.operation.OperationPreview.Ask;
import tn.hydra.cash.operation.OperationPreview.Line;
import tn.hydra.subcontract.Account;
import tn.hydra.subcontract.AccountQuery;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * D223: what is due to a subcontractor, said before he is paid. The figure is the one of his account (ST1), never calculated here. Above it the payment is an
 * advance: allowed, but nobody should learn it from the alert of the next day.
 */
@Component
class SubcontractorDue {

    private final JdbcTemplate jdbc;
    private final AccountQuery accounts;

    SubcontractorDue(JdbcTemplate jdbc, AccountQuery accounts) {
        this.jdbc = jdbc;
        this.accounts = accounts;
    }

    /** T431: more than what is left is a control of the company (PAY_OVER_DUE, {@link HisMoney}), no longer a line of this page. */
    Optional<Line> before(AppUser me, Ask a) {
        boolean advance = "ADVANCE".equals(a.moneyKind());
        return account(me, a).filter(x -> advance || x.left().compareTo(a.amount()) >= 0).map(x -> advance ? advance(x, a.amount()) : line(x, a.amount()));
    }

    /** His account before this payment, for who may read it. */
    Optional<Account.Lines> account(AppUser me, Ask a) {
        if (a.partyId() == null) return Optional.empty();
        UUID project = jdbc.queryForObject("select hydra_cash_project(?, ?, null)", UUID.class, a.projectId(), a.fromPotId());
        return accounts.beforePaying(me, a.partyId(), project, a.replaces());
    }

    /** T295 (AR5): he gives money back. What is due to him goes up by it, except when he gives back an advance that his work was to repay. */
    Optional<Line> givingBack(AppUser me, Ask a) {
        if (a.partyId() == null || a.moneyKind() != null && !List.of("REAL", "ADVANCE").contains(a.moneyKind())) return Optional.empty();
        UUID project = jdbc.queryForObject("select hydra_cash_project(?, null, ?)", UUID.class, a.projectId(), a.toPotId());
        return accounts.beforePaying(me, a.partyId(), project, a.replaces()).map(account -> back(account, a.amount(), "ADVANCE".equals(a.moneyKind())));
    }

    static Line back(Account.Lines account, BigDecimal amount, boolean advance) {
        BigDecimal open = account.advanceOpen();
        if (advance && open.signum() > 0) {
            return new Line("INFO", "money", "Il rend son avance : encore ouverte " + tnd(open) + " TND, puis " + tnd(open.subtract(amount).max(BigDecimal.ZERO)) + " TND.");
        }
        BigDecimal after = account.left().add(amount);
        String said = "Argent rendu par ce sous-traitant : " + (after.signum() < 0 ? "il aura encore reçu " + tnd(after.negate()) + " TND de trop." : "il lui restera dû " + tnd(after) + " TND.");
        return open.signum() > 0 ? new Line("WARN", "money", said + " Il a aussi une avance ouverte de " + tnd(open) + " TND : si c'est elle qu'il rend, choisissez « Avance » dans « Type d'argent ».")
                : new Line("INFO", "money", said);
    }

    static Line line(Account.Lines account, BigDecimal amount) {
        BigDecimal due = account.left().max(BigDecimal.ZERO), after = account.left().subtract(amount);
        if (after.signum() >= 0) {
            String said = "Reste dû à ce sous-traitant : " + tnd(due) + " TND, puis " + tnd(after) + " TND.";
            int open = account.toDecideCount() + account.handed();
            // T182: the last situation was paid in full while the pipes given to him waited for a decision.
            return open == 0 ? new Line("INFO", "money", said) : new Line("WARN", "money", said + (open == 1 ? " Une chose donnée à ce sous-traitant attend" : " " + open + " choses données à ce sous-traitant attendent")
                    + " une décision sur son contrat. Déduire laisse moins à payer.");
        }
        BigDecimal advance = after.negate();
        return new Line("WARN", "money", (due.signum() == 0 ? "Rien n'est dû à ce sous-traitant aujourd'hui" : "Seulement " + tnd(due) + " TND sont dus à ce sous-traitant")
                + " : après ce paiement, il aura " + tnd(advance) + " TND d'avance"
                + (advance.compareTo(account.advanceCap()) > 0 ? ", plus que l'avance permise par le contrat (" + tnd(account.advanceCap()) + " TND)." : "."));
    }

    /** T167, AV7: said before it leaves. More than the work that is left can never be repaid by his situations: said first, and in red. */
    static Line advance(Account.Lines account, BigDecimal amount) {
        BigDecimal open = account.left().signum() < 0 ? account.advancePaid() : account.advanceOpen(), after = open.add(amount);
        BigDecimal rest = account.contractAmount().subtract(account.worksTtc()).max(BigDecimal.ZERO);
        if (after.compareTo(rest) > 0) {
            return new Line("DANGER", "money", "Avance trop grande : il aurait " + tnd(after) + " TND d'avance, et il ne reste que " + tnd(rest)
                    + " TND de travail à faire. Ses situations ne pourront pas tout rembourser.");
        }
        String held = "Avance encore ouverte après ce paiement : " + tnd(after) + " TND";
        return after.compareTo(account.advanceCap()) > 0
                ? new Line("WARN", "money", held + ", plus que l'avance permise par le contrat (" + tnd(account.advanceCap()) + " TND).")
                : new Line("INFO", "money", held + ". Le contrat permet " + tnd(account.advanceCap()) + " TND.");
    }

    private static String tnd(BigDecimal amount) {
        return OperationPreview.tnd(amount);
    }
}
