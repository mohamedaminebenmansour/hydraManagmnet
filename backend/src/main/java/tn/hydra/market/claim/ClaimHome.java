package tn.hydra.market.claim;

import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/** R-54-12, « À faire » and the morning e-mail: the money nobody asked for yet, and the requests without an answer. */
@Component
public class ClaimHome {

    /** target: the claim, when there is only one and it exists. */
    public record Todo(long count, long late, UUID target) {}

    private final ClaimQuery claims;

    public ClaimHome(ClaimQuery claims) {
        this.claims = claims;
    }

    public Todo todo(AppUser me) {
        List<ClaimQuery.Row> all = claims.toDo(me);
        return new Todo(all.size(), all.stream().filter(ClaimQuery.Row::late).count(), all.size() == 1 ? all.getFirst().id() : null);
    }
}
