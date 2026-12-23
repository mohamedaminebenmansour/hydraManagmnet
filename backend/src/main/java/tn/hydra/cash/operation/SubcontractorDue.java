package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.operation.OperationPreview.Ask;
import tn.hydra.cash.operation.OperationPreview.Line;
import tn.hydra.subcontract.Account;
import tn.hydra.subcontract.AccountQuery;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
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

    Optional<Line> before(AppUser me, Ask a) {
        if (a.partyId() == null) return Optional.empty();
        UUID project = jdbc.queryForObject("select hydra_cash_project(?, ?, null)", UUID.class, a.projectId(), a.fromPotId());
        return accounts.beforePaying(me, a.partyId(), project, a.replaces()).map(account -> line(account, a.amount()));
    }

    static Line line(Account.Lines account, BigDecimal amount) {
        BigDecimal due = account.left().max(BigDecimal.ZERO), after = account.left().subtract(amount);
        if (after.signum() >= 0) {
            return new Line("INFO", "money", "Reste dû à ce sous-traitant : " + tnd(due) + " TND, puis " + tnd(after) + " TND.");
        }
        BigDecimal advance = after.negate();
        return new Line("WARN", "money", (due.signum() == 0 ? "Rien n'est dû à ce sous-traitant aujourd'hui" : "Seulement " + tnd(due) + " TND sont dus à ce sous-traitant")
                + " : après ce paiement, il aura " + tnd(advance) + " TND d'avance"
                + (advance.compareTo(account.advanceCap()) > 0 ? ", plus que l'avance permise par le contrat (" + tnd(account.advanceCap()) + " TND)." : "."));
    }

    private static String tnd(BigDecimal amount) {
        return OperationPreview.tnd(amount);
    }
}
