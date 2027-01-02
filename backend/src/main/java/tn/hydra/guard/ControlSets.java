package tn.hydra.guard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.user.AppUser;

/** CT8, CT9: what each ready set would change, what it would have done in the last 30 days, and the press that writes it. */
@Service
public class ControlSets {

    static final int DAYS = 30;

    /** times: how many times the check spoke and somebody went on, in 30 days. bare: those without a written reason. */
    public record Change(Control code, String label, Control.Mode now, Control.Mode then, int times, int bare) {}

    /** asked: how many times a reason would have been asked and was not written. stopped: how many times HYDRA would have refused. No change: this set is the one in place. */
    public record Look(String code, String label, String who, List<Change> changes, int asked, int stopped) {}

    private record Spoken(int times, int bare) {}

    private final JdbcTemplate jdbc;
    private final ControlRules rules;
    private final EventLogService audit;

    public ControlSets(JdbcTemplate jdbc, ControlRules rules, EventLogService audit) {
        this.jdbc = jdbc;
        this.rules = rules;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Look> looks(AppUser me) {
        Map<String, Spoken> month = new java.util.HashMap<>();
        jdbc.query("select code, count(*), count(*) filter (where reason is null) from control_pass where org_id = ? and passed_at > now() - make_interval(days => ?) group by code",
                rs -> { month.put(rs.getString(1), new Spoken(rs.getInt(2), rs.getInt(3))); }, me.getOrgId(), DAYS);
        Map<Control, ControlRules.Setting> now = now(me);
        return Arrays.stream(ControlSet.values()).map(s -> {
            List<Change> changes = new ArrayList<>();
            s.modes().forEach((c, then) -> {
                ControlRules.Setting was = now.get(c);
                Spoken k = month.getOrDefault(c.name(), new Spoken(0, 0));
                if (was.mode() != then) changes.add(new Change(c, was.label(), was.mode(), then, k.times(), k.bare()));
            });
            changes.sort((a, b) -> b.times() - a.times());
            return new Look(s.name(), s.label, s.who, changes, changes.stream().filter(x -> x.then() == Control.Mode.REASON || x.then() == Control.Mode.SECOND).mapToInt(Change::bare).sum(),
                    changes.stream().filter(x -> x.then() == Control.Mode.BLOCK).mapToInt(Change::times).sum());
        }).toList();
    }

    /** Amounts and limits stay. Each check is then changed alone as before, and each change is in the history. */
    @Transactional
    public void choose(AppUser me, ControlSet set) {
        Map<Control, ControlRules.Setting> now = now(me);
        set.modes().forEach((c, then) -> {
            ControlRules.Setting was = now.get(c);
            if (was.mode() != then) rules.change(me, c, then, was.fromAmount(), was.limit());
        });
        audit.log("CONTROL_SET_CHOSEN", "organization", me.getOrgId(), "{\"set\":\"" + set + "\"}");
    }

    private Map<Control, ControlRules.Setting> now(AppUser me) {
        return rules.settings(me).stream().collect(Collectors.toMap(ControlRules.Setting::code, s -> s, (a, b) -> a, () -> new EnumMap<>(Control.class)));
    }
}
