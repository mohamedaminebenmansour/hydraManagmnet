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

    /** RO2: from here the line comes first on the home page: a letter still has to be written, signed and stamped. */
    private static final int LAST_DAYS = 5;

    private final MarketAccess access;
    private final DelayClocks clocks;
    private final StopQuery stops;
    private final DelayQuery orders;

    public DelayHome(MarketAccess access, DelayClocks clocks, StopQuery stops, DelayQuery orders) {
        this.access = access;
        this.clocks = clocks;
        this.stops = stops;
        this.orders = orders;
    }

    public List<Todo> todo(AppUser me) {
        List<Todo> out = new ArrayList<>();
        Map<UUID, DelayClocks.Line> all = clocks.of(me.getOrgId(), Words.today());
        List<DelayQuery.ToRead> asked = orders.toRead(me.getOrgId());
        List<UUID> mine = all.isEmpty() && asked.isEmpty() ? List.of() : access.headers(me, MarketAccess.WRITE).stream().map(MarketAccess.Header::id).toList();
        List<UUID> ending = mine.stream().filter(all::containsKey)
                .filter(id -> List.of(DelayClock.State.SOON, DelayClock.State.URGENT, DelayClock.State.LATE, DelayClock.State.CAPPED).contains(all.get(id).state())).toList();
        long late = ending.stream().filter(id -> all.get(id).daysLeft() < 0).count();
        out.add(new Todo("CONTRACT_DELAY", ending.size(), late, null, ending.size() == 1 ? ending.getFirst() : null));
        List<DelayQuery.ToRead> toRead = asked.stream().filter(r -> mine.contains(r.marketId())).toList();
        out.add(new Todo("ORDER_RESERVES", toRead.size(), toRead.stream().filter(r -> !r.due().isAfter(Words.today().plusDays(LAST_DAYS))).count(), toRead.stream().map(DelayQuery.ToRead::due).min(LocalDate::compareTo).orElse(null),
                toRead.stream().map(DelayQuery.ToRead::marketId).distinct().count() == 1 ? toRead.getFirst().marketId() : null));
        List<StopQuery.Row> todo = stops.toDo(me);
        out.add(new Todo("STOP_TODO", todo.size(), todo.stream().filter(StopQuery.Row::late).count(), todo.stream().map(StopQuery.Row::startedOn).min(LocalDate::compareTo).orElse(null),
                todo.size() == 1 ? todo.getFirst().id() : null));
        return out;
    }
}
