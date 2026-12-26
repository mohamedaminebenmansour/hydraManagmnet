package tn.hydra.letter;

import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T95, « À faire » and the morning e-mail: our letters without a stamp or without an answer, and the letters we must answer. */
@Component
public class LetterHome {

    public record Todo(String code, long count, long late, LocalDate oldest, UUID target) {}

    private final LetterQuery letters;
    private final RemindHome reminders;

    public LetterHome(LetterQuery letters, RemindHome reminders) {
        this.reminders = reminders;
        this.letters = letters;
    }

    public List<Todo> todo(AppUser me) {
        List<LetterQuery.Row> all = letters.toDo(me);
        return List.of(line("LETTER_ANSWER", all.stream().filter(r -> r.state() == LetterRules.State.TO_ANSWER).toList()),
                line("LETTER_CHASE", all.stream().filter(r -> r.state() != LetterRules.State.TO_ANSWER).toList()));
    }

    /** T191 (RL8): for whoever follows a late client, supplier or subcontractor. Null: nothing. */
    public RemindHome.Todo reminders(AppUser me) { return reminders.todo(me); }

    private static Todo line(String code, List<LetterQuery.Row> rows) {
        return new Todo(code, rows.size(), rows.stream().filter(LetterQuery.Row::late).count(), rows.stream().map(LetterQuery.Row::datedOn).min(LocalDate::compareTo).orElse(null),
                rows.size() == 1 ? rows.getFirst().id() : null);
    }
}
