package tn.hydra.market.claim;

import org.springframework.stereotype.Component;
import tn.hydra.market.extra.ExtraQuery;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/** R-54-12, « À faire » and the morning e-mail: the money nobody asked for yet, and the requests without an answer. */
@Component
public class ClaimHome {

    /** target: the claim, when there is only one and it exists. */
    public record Todo(long count, long late, UUID target) {}

    private final ClaimQuery claims;
    private final ExtraQuery extras;

    public ClaimHome(ClaimQuery claims, ExtraQuery extras) {
        this.claims = claims;
        this.extras = extras;
    }

    public Todo todo(AppUser me) {
        List<ClaimQuery.Row> all = claims.toDo(me);
        return new Todo(all.size(), all.stream().filter(ClaimQuery.Row::late).count(), all.size() == 1 ? all.getFirst().id() : null);
    }

    /** T122: the works in addition that nobody can ask to the client, because they have no price. */
    public Todo extraToPrice(AppUser me) {
        List<ExtraQuery.Row> all = extras.toPrice(me);
        return new Todo(all.size(), all.stream().filter(ExtraQuery.Row::late).count(), all.size() == 1 ? all.getFirst().id() : null);
    }
}
