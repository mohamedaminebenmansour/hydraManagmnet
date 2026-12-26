package tn.hydra.voice;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.hydra.answer.AnswerVoice;
import tn.hydra.answer.SoundStore;
import tn.hydra.user.AppUser;

/** T183 (DT-9): what became of what I said, or shared from this phone. Never an amount. */
@Service
public class VoiceMine {

    /** voice: the id for GET /api/mobile/answers/{id}/voice, empty when the office wrote. erased: it spoke, and the sound was deleted (T197). */
    public record Office(UUID voice, String words, Instant at, boolean erased) {}

    /** kind: NEED or PROBLEM. state: the code of the request (DECIDE, SERVE, DONE, REFUSED, CANCELLED) or of the ticket (OPEN, IN_PROGRESS, BLOCKED, DONE, CLOSED, CANCELLED). */
    public record Became(String kind, String title, String state) {}

    /** heardBy: who heard it first (T197). asked: a question that waits for me. closed: why it was closed with nothing made. */
    public record Said(boolean heard, String heardBy, Office asked, Office answer, List<Became> became, String closed) {
        /** T210: the company does not say the names to the site. */
        public Said by(String name) { return new Said(heard, name, asked, answer, became, closed); }
    }

    /** state: PENDING, ACCEPTED or REFUSED, like the other entries of the phone. speaker: empty when I said it. */
    public record Row(UUID id, UUID projectId, String state, Instant saidAt, Instant endedAt, String endedBy, String note, String speaker, List<UUID> files, Said said) {}

    private final JdbcTemplate jdbc;
    private final SoundStore store;

    public VoiceMine(JdbcTemplate jdbc, SoundStore store) {
        this.jdbc = jdbc;
        this.store = store;
    }

    private static final String MINE = "m.org_id = ? and (m.sender_id = ? or exists (select 1 from site_message_phone h where h.message_id = m.id and h.author_id = ?))";

    @Transactional(readOnly = true)
    public List<Row> read(AppUser me, int days, int most) {
        String which = MINE + " and (m.status in ('OPEN', 'ASKED') or m.ended_at > now() - make_interval(days => ?))";
        Map<UUID, List<Became>> became = jdbc.query("""
                select l.message_id, l.kind, case l.kind when 'NEED' then concat_ws(' ', trim(to_char(r.quantity, 'FM999999990.999'), '.'), r.unit, r.what) else t.title end, coalesce(r.state, t.status)
                  from site_message m join site_message_link l on l.message_id = m.id
                  left join site_request_now r on l.kind = 'NEED' and r.id = l.target_id left join ticket t on l.kind = 'PROBLEM' and t.id = l.target_id
                 where %s order by l.created_at, l.target_id
                """.formatted(which), (rs, i) -> Map.entry(rs.getObject(1, UUID.class), new Became(rs.getString(2), rs.getString(3), rs.getString(4))), me.getOrgId(), me.getId(), me.getId(), days)
                .stream().collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
        return jdbc.query("""
                select m.id, m.project_id, m.status, m.said_at, m.ended_at, coalesce(e.full_name, e.email) as ended_name, m.heard_at, coalesce(hu.full_name, hu.email) as heard_name, m.end_reason,
                       case when m.sender_id is distinct from ? then %s end as speaker,
                       (select c.words from site_message_part c where c.message_id = m.id and c.way = 'IN' and c.words is not null order by c.position limit 1) as note,
                       (select array_agg(c.id order by c.position) from site_message_part c where c.message_id = m.id and c.way = 'IN' and c.words is null) as files,
                       q.at as asked_at, q.words as asked_words, q.voice as asked_voice, q.erased as asked_erased, a.at as answer_at, a.words as answer_words, a.voice as answer_voice, a.erased as answer_erased
                  from site_message m left join app_user e on e.id = m.ended_by left join app_user hu on hu.id = m.heard_by left join app_user su on su.id = m.sender_id left join party sp on sp.id = m.party_id
                  left join lateral (%s) q on m.status = 'ASKED'
                  left join lateral (%s) a on m.status not in ('OPEN', 'ASKED')
                 where %s order by m.created_at desc, m.id limit ?
                """.formatted(VoiceQuery.SENDER, last("ASK"), last("ANSWER"), which), (rs, i) -> row(rs, became), me.getId(), me.getOrgId(), me.getId(), me.getId(), days, most);
    }

    /** The last thing the office said this way: its words and its sound were kept at the same moment. */
    private static String last(String way) {
        return """
                select c.created_at as at, max(c.words) as words, (array_agg(c.id order by c.position) filter (where c.playable))[1] as voice, bool_or(c.erased_at is not null) as erased
                  from site_message_part c where c.message_id = m.id and c.way = '%s' group by c.created_at order by c.created_at desc limit 1""".formatted(way);
    }

    private static Row row(ResultSet rs, Map<UUID, List<Became>> became) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        String status = rs.getString("status"), state = switch (status) { case "OPEN", "ASKED" -> "PENDING"; case "CLOSED" -> "REFUSED"; default -> "ACCEPTED"; };
        Array files = rs.getArray("files");
        return new Row(id, rs.getObject("project_id", UUID.class), state, at(rs, "said_at"), at(rs, "ended_at"), rs.getString("ended_name"), rs.getString("note"), rs.getString("speaker"),
                files == null ? List.of() : List.of((UUID[]) files.getArray()),
                new Said(rs.getTimestamp("heard_at") != null, rs.getString("heard_name"), office(rs, "asked"), office(rs, "answer"), became.getOrDefault(id, List.of()), "CLOSED".equals(status) ? rs.getString("end_reason") : null));
    }

    private static Office office(ResultSet rs, String what) throws SQLException {
        Instant at = at(rs, what + "_at");
        return at == null ? null : new Office(rs.getObject(what + "_voice", UUID.class), rs.getString(what + "_words"), at, rs.getBoolean(what + "_erased"));
    }

    /** The question or the answer of the office, for who said the message. */
    @Transactional(readOnly = true)
    public Optional<AnswerVoice.Sound> sound(AppUser me, UUID part) {
        return jdbc.query("select c.content_type, c.content, c.storage_key, c.sha256 from site_message_part c join site_message m on m.id = c.message_id where c.id = ? and c.way in ('ASK', 'ANSWER') and c.playable and " + MINE,
                (rs, i) -> new AnswerVoice.Sound(rs.getString(1), store.read(rs.getBytes(2), rs.getString(3), rs.getString(4))), part, me.getOrgId(), me.getId(), me.getId()).stream().findFirst();
    }

    private static Instant at(ResultSet rs, String column) throws SQLException { Timestamp t = rs.getTimestamp(column); return t == null ? null : t.toInstant(); }
}
