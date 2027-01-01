package tn.hydra.auth.phone;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.user.AppUserRepository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * T408 (TP12): « État du téléphone ». The phone says how it is, by the button of the person, and alone when something does not leave.
 * Nothing of the work of the person can enter here: numbers, hours, yes or no, and words of a closed list. Anything else is left out, never refused:
 * a phone in trouble must be heard even when it says it badly.
 */
@Component
public class PhoneStates {

    /** Something that waits since longer than this does not leave by itself. */
    static final Duration STUCK = Duration.ofDays(1);
    private static final int MOST = 1_000_000, FAILURES = 5;
    private static final Set<String> WHAT = Set.of("ENTRY", "PHOTO", "VOICE"), WHY = Set.of("NETWORK", "SERVER", "REFUSED", "GONE");
    private static final Pattern VERSION = Pattern.compile("[0-9A-Za-z.+_-]{1,40}"), NOT_A_NAME = Pattern.compile("[^\\p{L}\\p{N} .()+_-]");

    /** camera, place, microphone: null = the phone does not know. since: the oldest thing that waits, sentAt: both by the clock of the phone. */
    public record Sent(OffsetDateTime sentAt, Boolean byPerson, String version, String model, String system, Integer freeMb, Boolean camera, Boolean place, Boolean microphone,
                       Integer entries, Integer files, OffsetDateTime since, Integer stopped, List<Failure> failures) {}

    public record Failure(String what, String why, OffsetDateTime at) {}

    /** What the office reads. stuck: what was typed on this phone does not leave, call the person. */
    public record State(OffsetDateTime at, boolean byPerson, String version, String model, String system, Integer freeMb, Boolean camera, Boolean place, Boolean microphone,
                        int entries, int files, OffsetDateTime since, int stopped, List<Failure> failures, boolean stuck) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final ObjectMapper json;

    public PhoneStates(JdbcTemplate jdbc, AppUserRepository users, ObjectMapper json) {
        this.jdbc = jdbc;
        this.users = users;
        this.json = json;
    }

    /** The state replaces the one before: the office needs to know how the phone is, not how it was. */
    @Transactional
    public void keep(Authentication auth, Sent s) {
        UUID phone = PhoneTokens.phoneOf(auth), org = users.findByEmail(auth.getName()).orElseThrow().getOrgId();
        OffsetDateTime now = OffsetDateTime.now();
        // Only the time between two hours of the phone is right: its clock can be wrong.
        Duration wrong = s.sentAt() == null ? Duration.ZERO : Duration.between(s.sentAt(), now);
        int entries = count(s.entries()), files = count(s.files());
        List<Failure> failures = s.failures() == null ? List.of() : s.failures().stream().filter(Objects::nonNull)
                .map(f -> new Failure(known(WHAT, f.what(), "ENTRY"), known(WHY, f.why(), "OTHER"), onServer(f.at(), wrong, now))).limit(FAILURES).toList();
        jdbc.update("""
                insert into mobile_phone_state (phone_id, org_id, received_at, by_person, version, model, system, free_mb, camera, place, microphone, entries, files, waiting_since, stopped, failures)
                values (?, ?, now(), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, cast(? as jsonb))
                on conflict (phone_id) do update set received_at = excluded.received_at, by_person = excluded.by_person, version = excluded.version, model = excluded.model, system = excluded.system,
                       free_mb = excluded.free_mb, camera = excluded.camera, place = excluded.place, microphone = excluded.microphone, entries = excluded.entries, files = excluded.files,
                       waiting_since = excluded.waiting_since, stopped = excluded.stopped, failures = excluded.failures
                """, phone, org, Boolean.TRUE.equals(s.byPerson()), s.version() != null && VERSION.matcher(s.version()).matches() ? s.version() : null, name(s.model(), 80), name(s.system(), 40),
                s.freeMb() == null ? null : Math.max(0, s.freeMb()), s.camera(), s.place(), s.microphone(), entries, files,
                entries + files == 0 ? null : onServer(s.since(), wrong, now), count(s.stopped()), json.writeValueAsString(failures));
    }

    /** By phone. */
    @Transactional(readOnly = true)
    public Map<UUID, State> of(UUID org) {
        Map<UUID, State> out = new HashMap<>();
        jdbc.query("select * from mobile_phone_state where org_id = ?", rs -> { out.put(rs.getObject("phone_id", UUID.class), state(rs)); }, org);
        return out;
    }

    /** The phones where something does not leave, the oldest first: only the last phone of each person, still connected. */
    @Transactional(readOnly = true)
    public List<LocalDate> stuck(UUID org) {
        return jdbc.query("""
                select s.* from mobile_phone_state s
                  join (select distinct on (m.user_id) m.id, m.last_seen_at
                          from mobile_phone m join app_user u on u.id = m.user_id and u.is_active
                         where m.org_id = ? and m.revoked_at is null
                         order by m.user_id, m.last_seen_at desc) last on last.id = s.phone_id
                 where s.org_id = ? and (s.stopped > 0 or s.entries + s.files > 0)
                   and last.last_seen_at > now() - make_interval(days => coalesce((select signed_in_days from mobile_setting where org_id = ?), 30))
                """, (rs, i) -> state(rs), org, org, org).stream().filter(State::stuck).map(s -> (s.since() == null ? s.at() : s.since()).atZoneSameInstant(ZoneId.of("Africa/Tunis")).toLocalDate()).sorted().toList();
    }

    private State state(ResultSet rs) throws SQLException {
        OffsetDateTime at = rs.getObject("received_at", OffsetDateTime.class), since = rs.getObject("waiting_since", OffsetDateTime.class);
        int stopped = rs.getInt("stopped");
        return new State(at, rs.getBoolean("by_person"), rs.getString("version"), rs.getString("model"), rs.getString("system"), rs.getObject("free_mb", Integer.class),
                rs.getObject("camera", Boolean.class), rs.getObject("place", Boolean.class), rs.getObject("microphone", Boolean.class), rs.getInt("entries"), rs.getInt("files"), since, stopped,
                json.readValue(rs.getString("failures"), new TypeReference<>() {}), stopped > 0 || since != null && since.plus(STUCK).isBefore(at));
    }

    private static String known(Set<String> words, String word, String other) { return word != null && words.contains(word) ? word : other; }

    private static int count(Integer n) { return n == null ? 0 : Math.clamp(n, 0, MOST); }

    /** Never after now: the office would read an hour that has not come. */
    private static OffsetDateTime onServer(OffsetDateTime phone, Duration wrong, OffsetDateTime now) {
        if (phone == null) return now;
        OffsetDateTime at = phone.plus(wrong);
        return at.isAfter(now) ? now : at;
    }

    private static String name(String text, int most) {
        if (text == null) return null;
        String clean = NOT_A_NAME.matcher(text).replaceAll("").strip();
        return clean.isEmpty() ? null : clean.substring(0, Math.min(most, clean.length()));
    }
}
