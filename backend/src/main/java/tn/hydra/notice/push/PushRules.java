package tn.hydra.notice.push;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** T184 (docs/modules/platform/prevenu.md): what may leave now, and in which words. Pure: the clock is an argument. */
final class PushRules {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    /** PT5. */
    static final Duration QUIET = Duration.ofMinutes(10);
    /** PT8. */
    static final Duration OLD = Duration.ofDays(3);
    static final int TRIES = 3;

    /** The choice of the company (PT4). */
    record Hours(LocalTime from, LocalTime to, boolean sunday) {}

    /** key: what is written in notice_sent, so the same thing is never told twice to the same person. */
    record Thing(UUID person, PushKind kind, UUID id, Instant at) {
        String key() { return kind + ":" + id + ":" + at.toEpochMilli(); }
    }

    /** last: the last notice of this person, danger or not. */
    record Last(Instant at, boolean danger) {}

    record Words(String text, String page) {}

    private PushRules() {}

    static boolean open(Hours h, Instant now) {
        ZonedDateTime here = now.atZone(TUNIS);
        LocalTime t = here.toLocalTime();
        return (h.sunday() || here.getDayOfWeek() != DayOfWeek.SUNDAY) && !t.isBefore(h.from()) && t.isBefore(h.to());
    }

    /** What leaves now for one person, in one notice. A danger goes alone when the rest must wait: the rest keeps its turn. */
    static List<Thing> leaves(List<Thing> waiting, Hours h, Last last, Instant now) {
        boolean soon = last != null && last.at().isAfter(now.minus(QUIET));
        if (open(h, now) && !soon) return waiting;
        List<Thing> dangers = waiting.stream().filter(t -> t.kind() == PushKind.DANGER).toList();
        return soon && last.danger() ? List.of() : dangers;
    }

    static Words words(List<Thing> things) {
        List<PushKind> kinds = things.stream().map(Thing::kind).distinct().sorted(Comparator.naturalOrder()).toList();
        PushKind first = kinds.getFirst();
        if (kinds.size() == 1) return new Words(things.size() == 1 ? first.one : first.many.formatted(things.size()), first.page);
        String all = things.size() + " choses vous attendent.";
        return first.compareTo(PushKind.URGENT) <= 0
                ? new Words((first == PushKind.DANGER ? "Un danger est signalé" : "Un message urgent attend") + ". En tout, " + all, first.page)
                : new Words(all, "/");
    }
}
