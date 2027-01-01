package tn.hydra.mobile;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.NotedEntry;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.answer.RefuseReason;
import tn.hydra.ticket.TicketStatus;
import tn.hydra.ticket.TicketVoices;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.voice.VoiceMine;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * T129 (SV5): what became of the entries of this person, from the phone or typed at the office. The whole list each time, not
 * « since the last time »: it is short (90 days), it repairs a phone that missed something, and no change can be skipped.
 */
@Service
public class MobileMine {

    private static final int DAYS = 90, MAX = 1000;

    /**
     * state: PENDING, ACCEPTED or REFUSED; for a PROBLEM the state of its ticket, with its words in stateLabel.
     * MONEY: ACCEPTED when somebody sends the money, stateLabel says where it is. TEAM: ACCEPTED, the sheet of the day is written.
     * files: the ids already received. result: what the office kept (« 38 ML »). article: null while the entry waits, the phone knows the name of articleId.
     * step: of the transfer of a MONEY (DRAFT, IN_TRANSIT, POSTED, VOID); NOTED for the mark of a rock (T415): PENDING, and nobody has to answer. reasonCode: a reason that the phone says in its language, reasonNote what was
     * added to it; reason: both in French, for an older app. reasonVoice: the office spoke, GET /api/mobile/answers/{id}/voice (T141); reasonVoiceErased: it spoke, and the delay of the company deleted the sound (T197).
     * NEED (T371): stateLabel is the line of « Besoins », step DECIDE, SERVE, ORDER_VISA, ORDERED or DONE; taken true for « J'ai pris ».
     * answer (T391): RECEPTION where something was missing or damaged, who has it and what was answered.
     * message: MESSAGE only (T183), what the office did with it; partyName: who said it when it was shared.
     */
    public record Item(UUID id, String kind, UUID projectId, String state, String stateLabel, Instant capturedAt, Instant decidedAt,
                       String decidedBy, String reason, String result, String note, String partyName, String paperRef, BigDecimal quantity,
                       String uom, BigDecimal amount, UUID articleId, String article, UUID correctsId, List<UUID> files,
                       String step, String reasonCode, String reasonNote, boolean reasonVoice, boolean reasonVoiceErased, VoiceMine.Said message,
                       @JsonInclude(JsonInclude.Include.NON_NULL) Boolean taken, @JsonInclude(JsonInclude.Include.NON_NULL) MobileArrivals.Answer answer) {

        Item(UUID id, String kind, UUID projectId, String state, String stateLabel, Instant capturedAt, Instant decidedAt, String decidedBy, String reason, String result, String note, String partyName, String paperRef,
             BigDecimal quantity, String uom, BigDecimal amount, UUID articleId, String article, UUID correctsId, List<UUID> files, String step, String reasonCode, String reasonNote, boolean reasonVoice, boolean reasonVoiceErased,
             VoiceMine.Said message, Boolean taken) {
            this(id, kind, projectId, state, stateLabel, capturedAt, decidedAt, decidedBy, reason, result, note, partyName, paperRef, quantity, uom, amount, articleId, article, correctsId, files, step, reasonCode, reasonNote,
                    reasonVoice, reasonVoiceErased, message, taken, null);
        }

        private Item with(MobileArrivals.Answer a) {
            return a == null ? this : new Item(id, kind, projectId, state, stateLabel, capturedAt, decidedAt, decidedBy, reason, result, note, partyName, paperRef, quantity, uom, amount, articleId, article, correctsId, files, step,
                    reasonCode, reasonNote, reasonVoice, reasonVoiceErased, message, taken, a);
        }
    }

    public record Mine(List<Item> items) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final AnswerVoice voices;
    private final VoiceMine messages;
    private final TicketVoices map;
    private final MobileNeeds needs;
    private final MobileEvening evening;
    private final MobileArrivals arrivals;

    public MobileMine(JdbcTemplate jdbc, AppUserRepository users, AnswerVoice voices, VoiceMine messages, TicketVoices map, MobileNeeds needs, MobileEvening evening, MobileArrivals arrivals) {
        this.arrivals = arrivals;
        this.evening = evening;
        this.needs = needs;
        this.map = map;
        this.messages = messages;
        this.voices = voices;
        this.jdbc = jdbc;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Mine read(Authentication auth) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        List<Item> items = new ArrayList<>(jdbc.query("""
                select e.id, e.kind, e.project_id, e.status as state, case when x.id is not null then 'Quantité annulée' end as state_label, e.captured_at, e.decided_at, d.full_name as decided_by, coalesce(x.note, e.refuse_reason) as reason,
                       case when e.done_quantity is not null then trim(to_char(e.done_quantity, 'FM999999999990.###'), '.') || ' ' || e.done_uom
                            when e.facture_id is not null then 'Facture ' || (select f.reference from facture f where f.id = e.facture_id)
                            when e.kind = 'PAPER' and e.bl_id is not null then concat_ws(' ', 'Livraison', (select b.reference from bon_livraison b where b.id = e.bl_id)) end as result,
                       e.note, e.party_name, e.paper_ref, e.quantity, e.uom, e.amount, coalesce(e.article_id, e.asked_article_id) as article_id,
                       e.article_label as article, e.corrects_id,
                       (select array_agg(m.id order by m.created_at, m.id) from site_media m where m.entry_id = e.id) as files, e.received_at,
                       case when e.status = 'PENDING' and""" + NotedEntry.is("e") + """
                            then 'NOTED' end as step, e.refuse_code, v.content is not null as refuse_voice, v.erased_at is not null as voice_erased
                  from site_entry e left join answer_voice v on v.id = e.id left join app_user d on d.id = e.decided_by
                       left join site_entry x on x.corrects_id = e.id and x.cancels
                 where e.org_id = ? and e.author_id = ? and not e.cancels and e.beside_id is null and (""" + NotedEntry.waits("e") + """
                       or coalesce(e.decided_at, e.received_at) > now() - make_interval(days => ?))
                union all
                select s.id, 'PROBLEM', t.project_id, t.status, t.status, s.captured_at, t.closed_at, null, null, null,
                       t.description, null, null, null, null, null, null, t.title, null,
                       (select array_agg(m.id order by m.created_at, m.id) from site_problem_media m where m.problem_id = s.id), s.received_at, null, null, false, false
                  from site_problem s join ticket t on t.id = s.ticket_id
                 where s.org_id = ? and s.author_id = ? and (t.status not in ('CLOSED', 'CANCELLED') or s.received_at > now() - make_interval(days => ?))
                union all
                select r.id, 'MONEY', coalesce(r.project_id, p.project_id), case r.status when 'SENT' then 'ACCEPTED' else r.status end,
                       case when r.status = 'SENT' then case m.status when 'DRAFT' then 'Accordé, envoi à valider' when 'IN_TRANSIT' then 'Argent en route'
                                                                      when 'POSTED' then 'Argent reçu' else 'Envoi annulé' end end,
                       r.captured_at, r.decided_at, d.full_name, r.refuse_reason,
                       case when m.id is not null then trim(to_char(m.amount, 'FM999999999990.###'), '.') || ' TND' end,
                       r.reason, null, null, null, null, r.amount, null, p.name, null, null, r.created_at,
                       m.status, r.refuse_code, v.content is not null, v.erased_at is not null
                  from money_request r join cash_pot p on p.id = r.pot_id left join app_user d on d.id = r.decided_by left join cash_movement m on m.id = r.movement_id left join answer_voice v on v.id = r.id
                 where r.org_id = ? and r.asked_by = ? and (r.status = 'PENDING' or r.decided_at > now() - make_interval(days => ?))
                union all
                select h.id, 'TEAM', y.project_id, 'ACCEPTED', 'Reçu', h.captured_at, h.received_at, null, null, null,
                       null, null, null, h.people, null, null, null, null, null, null, h.received_at, null, null, false, false
                  from site_day_phone h join site_day y on y.id = h.day_id
                 where h.org_id = ? and h.author_id = ? and h.received_at > now() - make_interval(days => ?)
                 order by received_at desc, id limit ?
                """, (rs, i) -> item(rs), me.getOrgId(), me.getId(), DAYS, me.getOrgId(), me.getId(), DAYS,
                me.getOrgId(), me.getId(), DAYS, me.getOrgId(), me.getId(), DAYS, MAX));
        Map<UUID, MobileArrivals.Answer> answers = arrivals.answers(me);
        if (!answers.isEmpty()) items.replaceAll(i -> i.with(answers.get(i.id())));
        messages.read(me, DAYS, MAX).forEach(m -> items.add(new Item(m.id(), "MESSAGE", m.projectId(), m.state(), null, m.saidAt(), m.endedAt(), m.endedBy(), m.said().closed(), null, m.note(), m.speaker(),
                null, null, null, null, null, null, null, m.files(), null, null, null, false, false, m.said(), null)));
        items.addAll(needs.mine(me));
        items.addAll(evening.mine(me, DAYS));
        return new Mine(items);
    }

    /** The voice of the office, for the person who sent this entry, asked for this money or said this message (id: of the question or of the answer). */
    @Transactional(readOnly = true)
    public AnswerVoice.Sound voice(Authentication auth, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Optional<AnswerVoice.Sound> said = messages.sound(me, id);
        if (said.isPresent()) return said.get();
        if (map.spoken(auth, id)) return map.sound(auth, id);                                  // T276: left on the map for this person
        boolean mine = !jdbc.queryForList("select 1 from site_entry where id = ? and author_id = ? union all select 1 from money_request where id = ? and asked_by = ?", id, me.getId(), id, me.getId()).isEmpty();
        return voices.read(me.getOrgId(), mine ? id : null);
    }

    private static Item item(ResultSet rs) throws SQLException {
        String label = rs.getString("state_label");
        Array files = rs.getArray("files");
        return new Item(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getObject("project_id", UUID.class), rs.getString("state"),
                label == null ? null : "PROBLEM".equals(rs.getString("kind")) ? TicketStatus.from(label).label() : label, at(rs, "captured_at"), at(rs, "decided_at"), rs.getString("decided_by"),
                rs.getString("reason"), rs.getString("result"), rs.getString("note"), rs.getString("party_name"), rs.getString("paper_ref"),
                rs.getBigDecimal("quantity"), rs.getString("uom"), rs.getBigDecimal("amount"), rs.getObject("article_id", UUID.class),
                rs.getString("article"), rs.getObject("corrects_id", UUID.class), files == null ? List.of() : List.of((UUID[]) files.getArray()),
                rs.getString("step"), rs.getString("refuse_code"), RefuseReason.note(rs.getString("refuse_code"), rs.getString("reason")), rs.getBoolean("refuse_voice"), rs.getBoolean("voice_erased"), null, null);
    }

    private static Instant at(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
