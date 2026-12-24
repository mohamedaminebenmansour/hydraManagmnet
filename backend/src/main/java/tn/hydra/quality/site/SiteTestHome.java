package tn.hydra.quality.site;

import org.springframework.stereotype.Component;
import tn.hydra.quality.site.SiteTestLogic.State;
import tn.hydra.user.AppUser;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** T123, « À faire »: SITE_TEST_CHECK (to make a report), SITE_TEST_BACK (mine, to correct), SITE_TEST_RESULT (the laboratory is late). */
@Component
public class SiteTestHome {

    /** target: the test, when there is only one. */
    public record Todo(String code, long count, long late, LocalDate oldest, UUID target) {}

    private final SiteTestQuery tests;

    public SiteTestHome(SiteTestQuery tests) {
        this.tests = tests;
    }

    public List<Todo> todo(AppUser me) {
        List<SiteTestQuery.Row> all = tests.toDo(me);
        return List.of(line("SITE_TEST_CHECK", all, State.TO_CHECK), line("SITE_TEST_BACK", all, State.BACK), line("SITE_TEST_RESULT", all, State.WAITING_RESULT));
    }

    private static Todo line(String code, List<SiteTestQuery.Row> all, State state) {
        List<SiteTestQuery.Row> mine = all.stream().filter(r -> r.state() == state).toList();
        return new Todo(code, mine.size(), mine.stream().filter(SiteTestQuery.Row::late).count(), mine.stream().map(SiteTestQuery.Row::day).min(Comparator.naturalOrder()).orElse(null),
                mine.size() == 1 ? mine.getFirst().id() : null);
    }
}
