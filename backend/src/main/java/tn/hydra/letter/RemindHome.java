package tn.hydra.letter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.letter.RemindRules.Kind;
import tn.hydra.letter.RemindRules.Next;
import tn.hydra.user.AppUser;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** T191 (RL8), « Accueil »: a reminder written and not said sent since yesterday, or sent and without effect after the delay of the company. Only what somebody began: nothing new is asked. */
@Component
public class RemindHome {

    /** target: « SUPPLIER_ORDER:id », the oldest; « CLIENT_BILL:id:market », because a décompte is read on its market. */
    public record Todo(long count, LocalDate oldest, String target) {}

    private record Last(Kind kind, UUID id, LocalDate unsent, LocalDate sent) {}

    private record Do(String target, LocalDate day) {}

    private final JdbcTemplate jdbc;
    private final RemindFacts facts;
    private final LetterSettings settings;

    public RemindHome(JdbcTemplate jdbc, RemindFacts facts, LetterSettings settings) {
        this.jdbc = jdbc;
        this.facts = facts;
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public Todo todo(AppUser me) {
        int delay = settings.of(me.getOrgId()).remindDays();
        LocalDate today = LetterWords.today();
        List<Last> all = jdbc.query("""
                select about_kind, about_id, min(dated_on) filter (where sent_on is null), max(sent_on) from let_letter where org_id = ? and about_id is not null and cancelled_at is null
                 group by 1, 2 having min(dated_on) filter (where sent_on is null) < ? or (count(*) filter (where sent_on is null) = 0 and max(sent_on) <= ?)
                """, (rs, n) -> new Last(Kind.valueOf(rs.getString(1)), rs.getObject(2, UUID.class), rs.getObject(3, LocalDate.class), rs.getObject(4, LocalDate.class)),
                me.getOrgId(), java.sql.Date.valueOf(today), java.sql.Date.valueOf(today.minusDays(delay)));
        List<Do> out = new ArrayList<>();
        for (Kind k : Kind.values()) {
            List<Last> of = all.stream().filter(l -> l.kind() == k && facts.project(me, k, l.id(), true) != null).toList();
            if (of.isEmpty()) continue;
            Set<UUID> late = facts.late(me, k, null).stream().map(RemindFacts.Late::id).collect(Collectors.toSet());
            for (Last l : of) {
                Next n = RemindRules.next(l.unsent() != null, l.sent(), late.contains(l.id()), delay, today);
                if (n == Next.SAY_SENT || n == Next.AGAIN) out.add(new Do(k + ":" + l.id(), n == Next.SAY_SENT ? l.unsent() : l.sent()));
            }
        }
        out.sort(Comparator.comparing(Do::day).thenComparing(Do::target));
        if (out.isEmpty()) return null;
        String first = out.getFirst().target();
        if (first.startsWith(Kind.CLIENT_BILL + ":")) first += ":" + jdbc.queryForObject("select market_id from mkt_decompte where id = ?::uuid", UUID.class, first.substring(first.indexOf(':') + 1));
        return new Todo(out.size(), out.getFirst().day(), first);
    }
}
