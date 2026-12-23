package tn.hydra.market.delay;

import org.springframework.stereotype.Component;
import tn.hydra.market.MarketAccess;
import tn.hydra.user.AppUser;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T94, « À faire » and the morning e-mail: the contracts that end soon, and the stops to ask or to chase. Only for who follows the market. */
@Component
public class DelayHome {

    /** oldest: the first day of the oldest one. target: the record, when there is only one. */
    public record Todo(String code, long count, long late, LocalDate oldest, UUID target) {}

    private final MarketAccess access;
    private final DelayClocks clocks;
    private final StopQuery stops;

    public DelayHome(MarketAccess access, DelayClocks clocks, StopQuery stops) {
        this.access = access;
        this.clocks = clocks;
        this.stops = stops;
    }

    public List<Todo> todo(AppUser me) {
        List<Todo> out = new ArrayList<>();
        Map<UUID, DelayClocks.Line> all = clocks.of(me.getOrgId(), Words.today());
        List<UUID> ending = all.isEmpty() ? List.of() : access.headers(me, MarketAccess.WRITE).stream().map(MarketAccess.Header::id).filter(all::containsKey)
                .filter(id -> List.of(DelayClock.State.SOON, DelayClock.State.URGENT, DelayClock.State.LATE, DelayClock.State.CAPPED).contains(all.get(id).state())).toList();
        long late = ending.stream().filter(id -> all.get(id).daysLeft() < 0).count();
        out.add(new Todo("CONTRACT_DELAY", ending.size(), late, null, ending.size() == 1 ? ending.getFirst() : null));
        List<StopQuery.Row> todo = stops.toDo(me);
        out.add(new Todo("STOP_TODO", todo.size(), todo.stream().filter(StopQuery.Row::late).count(), todo.stream().map(StopQuery.Row::startedOn).min(LocalDate::compareTo).orElse(null),
                todo.size() == 1 ? todo.getFirst().id() : null));
        return out;
    }
}
