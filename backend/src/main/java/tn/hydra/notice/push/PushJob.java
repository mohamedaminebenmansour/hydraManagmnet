package tn.hydra.notice.push;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.notice.push.PushRules.Hours;
import tn.hydra.notice.push.PushRules.Last;
import tn.hydra.notice.push.PushRules.Thing;
import tn.hydra.notice.push.PushRules.Words;
import tn.hydra.notice.push.PushSender.Result;
import tn.hydra.tenant.TenantContext;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * T184 (docs/modules/platform/prevenu.md): one turn of the clock. It reads what is written and told to nobody yet, writes « told », then gives it to the service.
 * No transaction stays open while a notice leaves, and nothing here can stop the act that made it (PT6).
 */
@Service
class PushJob {

    private static final Logger log = LoggerFactory.getLogger(PushJob.class);
    static final String KIND = "PUSH";

    private record Device(UUID id, UUID person, String endpoint, String p256dh, String auth, Instant since) {}

    /** Owner connection: only to list the companies where somebody said yes (docs/core/DB-ROLES.md). */
    private final JdbcTemplate system;
    private final JdbcTemplate jdbc;
    private final PushKeys keys;
    private final PushQuery query;
    private final PushSender sender;

    PushJob(@Qualifier("system") JdbcTemplate system, JdbcTemplate jdbc, PushKeys keys, PushQuery query, PushSender sender) {
        this.system = system;
        this.jdbc = jdbc;
        this.keys = keys;
        this.query = query;
        this.sender = sender;
    }

    void turn(Instant now) {
        if (!keys.ready()) return;
        List<UUID> companies = system.queryForList("""
                select d.org_id from push_device d left join notice_setting s on s.org_id = d.org_id where coalesce(s.push_on, true) and d.removed_at is null group by d.org_id order by 1
                """, UUID.class);
        for (UUID org : companies) {
            try {
                TenantContext.runAs(org, null, () -> company(org, now));
            } catch (RuntimeException e) {
                log.warn("[PUSH] company {} skipped this turn", org, e);
            }
        }
    }

    private void company(UUID org, Instant now) {
        Map<UUID, List<Device>> devices = devices(org);
        if (devices.isEmpty()) return;
        Map<UUID, Instant> since = new HashMap<>();
        devices.forEach((person, list) -> since.put(person, list.stream().map(Device::since).min(Instant::compareTo).orElseThrow()));
        Instant oldest = now.minus(PushRules.OLD);
        List<Thing> all = query.read(org, since, oldest);
        if (all.isEmpty()) return;
        Set<String> told = told(org, oldest, now);
        Map<UUID, List<Thing>> waiting = new HashMap<>();
        for (Thing t : all) if (!told.contains(t.person() + t.key())) waiting.computeIfAbsent(t.person(), p -> new ArrayList<>()).add(t);
        if (waiting.isEmpty()) return;
        Hours hours = hours(org);
        Map<UUID, Last> last = last(org, now);
        waiting.forEach((person, things) -> {
            List<Thing> leaves = PushRules.leaves(things, hours, last.get(person), now);
            if (!leaves.isEmpty()) one(org, person, leaves, devices.get(person), now);
        });
    }

    private void one(UUID org, UUID person, List<Thing> things, List<Device> devices, Instant now) {
        List<Thing> mine = things.stream().filter(t -> claim(org, t, now)).toList();
        if (mine.isEmpty()) return;
        String state = "FAILED";
        try {
            state = give(PushRules.words(mine), mine.stream().anyMatch(t -> t.kind().compareTo(PushKind.URGENT) <= 0), devices);
        } finally {
            jdbc.update("update notice_sent set state = ?, last_try = ? where org_id = ? and user_id = ? and item = any(?)", state, Timestamp.from(now), org, person,
                    mine.stream().map(Thing::key).toArray(String[]::new));
        }
    }

    /** One device took it: told. Every device is gone: nobody to tell, and nothing to try again. */
    private String give(Words words, boolean urgent, List<Device> devices) {
        boolean sent = false, failed = false;
        for (Device d : devices) {
            Result r = sender.send(d.endpoint(), d.p256dh(), d.auth(), body(words), urgent);
            if (r == Result.SENT) jdbc.update("update push_device set told_at = now() where id = ?", d.id());
            if (r == Result.GONE) jdbc.update("delete from push_device where id = ?", d.id());
            sent |= r == Result.SENT;
            failed |= r == Result.FAILED;
        }
        return sent ? "SENT" : failed ? "FAILED" : "NOTHING";
    }

    /** The words are ours, without quotes inside: no need of a writer. */
    static String body(Words w) { return "{\"text\":\"" + w.text() + "\",\"page\":\"" + w.page() + "\"}"; }

    /** PT7: true for one server only. Written before the notice: after a crash in between, nobody is told twice. */
    private boolean claim(UUID org, Thing t, Instant now) {
        return !jdbc.queryForList("""
                insert into notice_sent as s (org_id, user_id, kind, day, state, item, last_try) values (?, ?, 'PUSH', ?, 'SENDING', ?, ?)
                on conflict (org_id, user_id, item) where item is not null do update set state = 'SENDING', tries = s.tries + 1, last_try = excluded.last_try
                      where s.state = 'FAILED' and s.tries < ?
                returning id
                """, UUID.class, org, t.person(), now.atZone(ZoneId.of("Africa/Tunis")).toLocalDate(), t.key(), Timestamp.from(now), PushRules.TRIES).isEmpty();
    }

    /** What is done with: told, given up, or tried less than a minute ago (two after the second time). */
    private Set<String> told(UUID org, Instant oldest, Instant now) {
        return new HashSet<>(jdbc.queryForList("""
                select user_id || item from notice_sent where org_id = ? and kind = 'PUSH' and day >= ?::timestamptz::date - 1
                   and (state <> 'FAILED' or tries >= ? or last_try > ?::timestamptz - make_interval(mins => tries))
                """, String.class, org, Timestamp.from(oldest), PushRules.TRIES, Timestamp.from(now)));
    }

    private Map<UUID, Last> last(UUID org, Instant now) {
        Map<UUID, Last> out = new HashMap<>();
        jdbc.query("""
                select distinct on (user_id) user_id, last_try, exists (select 1 from notice_sent d where d.org_id = s.org_id and d.user_id = s.user_id and d.item like 'DANGER:%' and d.state = 'SENT'
                                                                                                    and d.last_try > ?::timestamptz)
                  from notice_sent s where org_id = ? and kind = 'PUSH' and state = 'SENT' and last_try > ?::timestamptz order by user_id, last_try desc
                """, rs -> { out.put(rs.getObject(1, UUID.class), new Last(rs.getTimestamp(2).toInstant(), rs.getBoolean(3))); },
                Timestamp.from(now.minus(PushRules.QUIET)), org, Timestamp.from(now.minus(PushRules.QUIET)));
        return out;
    }

    private Hours hours(UUID org) {
        return jdbc.query("select push_from, push_to, push_sunday from notice_setting where org_id = ?",
                rs -> rs.next() ? new Hours(rs.getObject(1, LocalTime.class), rs.getObject(2, LocalTime.class), rs.getBoolean(3)) : PushService.USUAL, org);
    }

    /** An account closed or never opened, or a person who is away, is told nothing. */
    private Map<UUID, List<Device>> devices(UUID org) {
        Map<UUID, List<Device>> out = new HashMap<>();
        jdbc.query("""
                select d.id, d.user_id, d.endpoint, d.p256dh, d.auth, d.created_at from push_device d join app_user u on u.id = d.user_id
                 where d.org_id = ? and d.removed_at is null and u.is_active and not coalesce(u.must_change_password, false) and (u.absent_until is null or u.absent_until < current_date) order by d.created_at
                """, rs -> {
            Device d = new Device(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant());
            out.computeIfAbsent(d.person(), p -> new ArrayList<>()).add(d);
        }, org);
        return out;
    }
}
