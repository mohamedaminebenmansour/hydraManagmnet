package tn.hydra.process;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService.CompleteStepRequest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T69 (DL4, DL5): several visas in one click. It is not a second way to approve: each one goes through {@link ProcessService#completeStep}, alone, in
 * its own transaction, with every check of a single approval. Before that, a line that has something to look at is left out, whatever the screen sent.
 */
@Service
public class DecisionService {

    private static final Logger log = LoggerFactory.getLogger(DecisionService.class);

    /** One page of the list. */
    static final int MOST = 50;

    public record Request(List<UUID> steps) {}

    /** done false: nothing was approved for this line, and why. */
    public record Outcome(UUID stepInstanceId, boolean done, String message) {}

    public record Result(int done, BigDecimal amount, List<Outcome> items) {}

    private final DecisionQuery query;
    private final ProcessService processes;

    public DecisionService(DecisionQuery query, ProcessService processes) {
        this.query = query;
        this.processes = processes;
    }

    public Result approve(Authentication auth, Request req) {
        Set<UUID> steps = req == null || req.steps() == null ? Set.of() : new LinkedHashSet<>(req.steps());
        steps.remove(null);
        if (steps.isEmpty()) throw new BadRequestException("NOTHING_CHOSEN", "Choisissez au moins un paiement.");
        if (steps.size() > MOST) throw new BadRequestException("TOO_MANY", "Au plus " + MOST + " paiements à la fois.");
        Map<UUID, DecisionQuery.Decision> now = query.of(auth, steps).stream()
                .collect(Collectors.toMap(DecisionQuery.Decision::stepInstanceId, Function.identity()));
        List<Outcome> out = new ArrayList<>();
        int done = 0;
        BigDecimal amount = BigDecimal.ZERO;
        for (UUID step : steps) {
            DecisionQuery.Decision d = now.get(step);
            Outcome o = d == null ? new Outcome(step, false, "Ce paiement ne vous attend plus.")
                    : !d.bulk() ? new Outcome(step, false, "À ouvrir et à décider seul.") : one(auth, d);
            if (o.done()) {
                done++;
                amount = amount.add(d.amount());
            }
            out.add(o);
        }
        return new Result(done, amount, out);
    }

    private Outcome one(Authentication auth, DecisionQuery.Decision d) {
        try {
            String state = processes.completeStep(auth, d.instanceId(), d.stepInstanceId(), new CompleteStepRequest(null, null)).newStatus();
            return new Outcome(d.stepInstanceId(), true, "PENDING".equals(state) ? "Votre accord est noté. Une autre personne doit aussi valider." : null);
        } catch (BusinessRuleException | BadRequestException | ResourceNotFoundException e) {
            return new Outcome(d.stepInstanceId(), false, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Visa of step {} failed inside a group", d.stepInstanceId(), e);
            return new Outcome(d.stepInstanceId(), false, "Erreur : ce paiement n'est pas validé. Réessayez.");
        }
    }
}
