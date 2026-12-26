package tn.hydra.voice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.answer.SoundStore;
import tn.hydra.audit.EventLogService;
import tn.hydra.tenant.TenantContext;

import java.util.List;
import java.util.UUID;

/**
 * T186 (docs/modules/field/sons-gardes.md): one turn of the clock. It moves the old sounds to files (SK5), deletes what the delay says (SK2, SK3), and the files of deleted sounds.
 * One sound, one transaction: stopped anywhere, the next turn goes on; two servers never take the same one.
 */
@Service
class SoundJob {

    private static final Logger log = LoggerFactory.getLogger(SoundJob.class);
    static final int MOVES = 20, ERASED = 200, TRIES = 3;

    /** entity: the thing it answered, for the journal. */
    private record Gone(UUID id, String entity) {}

    private record Old(UUID id, byte[] content, String type, String sha256) {}

    /** Owner connection: only to list the companies with something to do (docs/core/DB-ROLES.md). */
    private final JdbcTemplate system;
    private final JdbcTemplate jdbc;
    private final SoundStore store;
    private final EventLogService audit;
    private final TransactionTemplate tx;

    SoundJob(@Qualifier("system") JdbcTemplate system, JdbcTemplate jdbc, SoundStore store, EventLogService audit, PlatformTransactionManager transactions) {
        this.system = system;
        this.jdbc = jdbc;
        this.store = store;
        this.audit = audit;
        this.tx = new TransactionTemplate(transactions);
    }

    void turn() {
        List<UUID> companies = system.queryForList("""
                select org_id from site_message_part where ? and content is not null and coalesce(move_next <= now(), true) union select org_id from site_message_part where erased_at < now() - interval '2 hours' and storage_key is not null
                 union select org_id from voice_setting where erase_from <= current_date
                """, UUID.class, store.lasts());
        for (UUID org : companies) {
            try {
                TenantContext.runAs(org, null, () -> company(org));
            } catch (RuntimeException e) {
                log.warn("[VOICE] sounds of company {} skipped this turn", org, e);
            }
        }
    }

    private void company(UUID org) {
        // In any order: one that cannot move does not stop the others at each turn.
        if (store.lasts()) for (UUID id : jdbc.queryForList("select id from site_message_part where org_id = ? and content is not null and coalesce(move_next <= now(), true) order by random() limit " + MOVES, UUID.class, org)) tx.executeWithoutResult(t -> move(org, id));
        erase(org);
        for (UUID id : jdbc.queryForList("select id from site_message_part where org_id = ? and erased_at < now() - interval '2 hours' and storage_key is not null limit " + ERASED, UUID.class, org)) tx.executeWithoutResult(t -> sweep(id));
    }

    private void move(UUID org, UUID id) {
        jdbc.query("select id, content, content_type, sha256 from site_message_part where id = ? and content is not null and coalesce(move_next <= now(), true) for update skip locked",
                (rs, i) -> new Old(id, rs.getBytes(2), rs.getString(3), rs.getString(4)), id).forEach(o -> {
            String key = store.put(org, o.id(), o.content(), o.type(), o.sha256());
            if (key != null) jdbc.update("update site_message_part set storage_key = ?, content = null, size_bytes = ?, move_tries = 0, move_next = null, stuck_at = null where id = ?", key, o.content().length, o.id());
            // T197: the sound stays in the database and is played from there. Three tries, then once a day; the gérant is told (« À faire »).
            else jdbc.update("""
                    update site_message_part set move_tries = move_tries + 1, move_next = case when move_tries + 1 >= ? then now() + interval '1 day' end,
                           stuck_at = case when move_tries + 1 >= ? then coalesce(stuck_at, now()) end where id = ?
                    """, TRIES, TRIES, o.id());
        });
    }

    private void erase(UUID org) {
        tx.executeWithoutResult(t -> {
            Integer months = jdbc.query("select erase_months from voice_setting where org_id = ? and project_id is null and erase_from <= current_date", (rs, i) -> rs.getInt(1), org).stream().findFirst().orElse(null);
            if (months == null) return;
            List<UUID> messages = jdbc.queryForList("""
                    with gone as (update site_message_part c set erased_at = now(), content = null from (select o.part_id from hydra_old_sounds(?, ?) o limit %d) x
                      where c.id = x.part_id and c.erased_at is null returning c.message_id) select distinct message_id from gone
                    """.formatted(ERASED), UUID.class, org, months);
            messages.forEach(m -> audit.logAs(org, null, "VOICE_ERASED", "site_message", m, "{\"months\":" + months + "}"));
            // The voices of the refusals, of the requests and of « Un souci ? »: hydra_old_answers says which ones nobody needs any more (T197).
            jdbc.query("""
                    update answer_voice v set erased_at = now(), content = null from (select o.voice_id, o.entity from hydra_old_answers(?, ?) o limit %d) x
                     where v.id = x.voice_id and v.org_id = ? and v.erased_at is null returning v.id, x.entity
                    """.formatted(ERASED), (rs, i) -> new Gone(rs.getObject(1, UUID.class), rs.getString(2)), org, months, org)
                    .forEach(g -> audit.logAs(org, null, "VOICE_ERASED", g.entity(), g.id(), "{\"months\":" + months + "}"));
        });
    }

    /** Two hours after: a backup that copied the database just before must still find the file. */
    private void sweep(UUID id) {
        jdbc.query("select storage_key from site_message_part where id = ? and erased_at is not null and storage_key is not null for update skip locked", (rs, i) -> rs.getString(1), id)
                .forEach(key -> { if (store.delete(key)) jdbc.update("update site_message_part set storage_key = null where id = ?", id); });
    }
}
