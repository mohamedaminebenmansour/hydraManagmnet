package tn.hydra.notice.push;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.process.WaitingFor;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** PT3, PT8: what is new and still waits, for these persons. Whose turn it is comes from « À faire » ({@link WaitingFor}); here only what became of what they said or asked. */
@Service
class PushQuery {

    /** T339: a step of any other circuit is a TURN too. */
    private static final Map<String, PushKind> TURN = Map.of("CASH_MOVEMENT", PushKind.PAYMENT, "PROBLEM", PushKind.TURN, "SITE_NEED", PushKind.TURN, "VOICE_REPLY", PushKind.QUESTION, "CASH_TO_FIX", PushKind.REFUSED, "ORDER_TO_FIX", PushKind.REFUSED);

    private record Voice(boolean danger, boolean urgent, UUID heardBy, UUID heldBy, Instant givenAt, UUID answeredBy) {}

    private final JdbcTemplate jdbc;
    private final WaitingFor waits;

    PushQuery(JdbcTemplate jdbc, WaitingFor waits) {
        this.jdbc = jdbc;
        this.waits = waits;
    }

    /** since: the first yes of each person. */
    List<PushRules.Thing> read(UUID org, Map<UUID, Instant> since, Instant oldest) {
        UUID[] people = since.keySet().toArray(UUID[]::new);
        List<PushRules.Thing> out = new ArrayList<>();
        List<String> subjects = new ArrayList<>(TURN.keySet());
        subjects.add("VOICE");
        List<WaitingFor.Wait> turns = waits.read(org, people, subjects);
        Map<UUID, Voice> voices = voices(org, turns.stream().filter(w -> w.subject().equals("VOICE")).map(WaitingFor.Wait::id).distinct().toArray(UUID[]::new));
        for (WaitingFor.Wait w : turns) {
            if (!w.subject().equals("VOICE")) out.add(new PushRules.Thing(w.person(), TURN.getOrDefault(w.subject(), PushKind.TURN), w.id(), w.since()));
            else voice(w, voices.get(w.id()), out);
        }
        out.addAll(told(org, people, oldest));
        out.addAll(replies(org, people, oldest));
        out.removeIf(t -> t.at().isBefore(oldest) || t.at().isBefore(since.get(t.person())));
        return out;
    }

    /** A message that is my turn: the site answered what I asked, or it is urgent and I have not heard it. */
    private static void voice(WaitingFor.Wait w, Voice v, List<PushRules.Thing> out) {
        if (v == null) return;
        if (v.answeredBy() != null && w.person().equals(v.heldBy()) && !w.person().equals(v.answeredBy())) {
            out.add(new PushRules.Thing(w.person(), PushKind.ANSWER, w.id(), w.since()));
        } else if ((v.danger() || v.urgent()) && !w.person().equals(v.heardBy())) {
            Instant at = w.person().equals(v.heldBy()) && v.givenAt() != null && v.givenAt().isAfter(w.since()) ? v.givenAt() : w.since();
            out.add(new PushRules.Thing(w.person(), v.danger() ? PushKind.DANGER : PushKind.URGENT, w.id(), at));
        }
    }

    private Map<UUID, Voice> voices(UUID org, UUID[] ids) {
        Map<UUID, Voice> out = new HashMap<>();
        if (ids.length == 0) return out;
        jdbc.query("""
                select m.id, m.kind = 'DANGER', m.urgent, m.heard_by, m.held_by, m.given_at, l.created_by
                  from site_message m left join lateral (select p.way, p.created_by from site_message_part p where p.message_id = m.id order by p.position desc limit 1) l
                    on l.way = 'IN' and exists (select 1 from site_message_part k where k.message_id = m.id and k.way = 'ASK')
                 where m.org_id = ? and m.id = any(?) and m.status = 'OPEN'
                """, rs -> {
            out.put(rs.getObject(1, UUID.class), new Voice(rs.getBoolean(2), rs.getBoolean(3), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class),
                    rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant(), rs.getObject(7, UUID.class)));
        }, org, ids);
        return out;
    }

    /** The office answered or closed my message; somebody else refused what I asked. */
    private List<PushRules.Thing> told(UUID org, UUID[] people, Instant oldest) {
        Timestamp from = Timestamp.from(oldest);
        return jdbc.query("""
                select who, kind, id, at from (
                  select coalesce(m.sender_id, h.author_id) as who, 'ANSWER' as kind, m.id, m.ended_at as at, m.ended_by as by from site_message m
                    left join lateral (select x.author_id from site_message_phone x where x.message_id = m.id order by x.received_at limit 1) h on true
                   where m.org_id = ? and m.status in ('ANSWERED', 'CLOSED') and m.ended_at > ?
                  union all select r.asked_by, 'REFUSED', r.id, r.ended_at, r.ended_by from site_request r where r.org_id = ? and r.status = 'REFUSED' and r.ended_at > ?
                  union all select e.author_id, 'REFUSED', e.id, e.decided_at, e.decided_by from site_entry e where e.org_id = ? and e.status = 'REFUSED' and e.decided_at > ?
                  union all select q.asked_by, 'REFUSED', q.id, q.decided_at, q.decided_by from money_request q where q.org_id = ? and q.status = 'REFUSED' and q.decided_at > ?) t
                 where who = any(?) and who is distinct from by
                """, (rs, i) -> new PushRules.Thing(rs.getObject(1, UUID.class), PushKind.valueOf(rs.getString(2)), rs.getObject(3, UUID.class), rs.getTimestamp(4).toInstant()),
                org, from, org, from, org, from, org, from, people);
    }

    /** T339: my request came to its end by somebody else, in any circuit; what I asked is ordered; the signalement I made is closed. A refusal already told above, or that comes back to me to correct, is not said twice. */
    private List<PushRules.Thing> replies(UUID org, UUID[] people, Instant oldest) {
        Timestamp from = Timestamp.from(oldest);
        return jdbc.query("""
                with ended as (select i.id, i.subject_type, i.subject_id, i.status, i.created_by, s.completed_at as at, s.completed_by as by
                                 from process_instance i join lateral (select x.completed_at, x.completed_by from process_step_instance x
                                                                        where x.instance_id = i.id and x.completed_at is not null order by x.completed_at desc limit 1) s on true
                                where i.org_id = ? and i.status in ('COMPLETED', 'REJECTED') and i.updated_at > ?)
                select who, kind, id, at from (
                  select e.created_by as who, case e.status when 'COMPLETED' then 'REPLY' else 'REFUSED' end as kind, e.id, e.at, e.by from ended e
                   where e.status = 'COMPLETED' or e.subject_type not in ('CASH_MOVEMENT', 'PURCHASE_ORDER', 'SITE_REQUEST')
                  union all
                  select r.asked_by, 'REPLY', a.id, greatest(a.created_at, e.at), coalesce(e.by, a.created_by) from site_request_act a join site_request r on r.id = a.request_id
                    join purchase_order o on o.id = a.order_id and o.status = 'CONFIRMED' left join ended e on e.subject_type = 'PURCHASE_ORDER' and e.status = 'COMPLETED' and e.subject_id = o.id
                   where a.org_id = ? and a.kind = 'ORDER' and (a.created_at > ? or e.at is not null)
                  union all
                  select t.created_by, 'REPLY', t.id, c.created_at, c.author_id from ticket_comment c join ticket t on t.id = c.ticket_id
                   where c.org_id = ? and c.created_at > ? and c.kind = 'STATUS_CHANGE' and c.to_status in ('CLOSED', 'CANCELLED') and t.status = c.to_status) t
                 where who = any(?) and who is distinct from by
                """, (rs, i) -> new PushRules.Thing(rs.getObject(1, UUID.class), PushKind.valueOf(rs.getString(2)), rs.getObject(3, UUID.class), rs.getTimestamp(4).toInstant()),
                org, from, org, from, org, from, people);
    }
}
