package tn.hydra.ticket;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.answer.Refusal;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T251 (docs/modules/place/README.md PL4): the « signalements » that have a place, with the visibility of the list of tickets, and a message left on a place of the map. */
@Service
public class TicketPlaces {

    public record Spot(UUID ticketId, String title, String type, String status, boolean open, String forWhom, Instant at, BigDecimal lat, BigDecimal lng, String kind, Voice voice, String photo) {}

    /** T276: the office spoke. erased: the delay of the company deleted the sound. heard: who played it, the first one first, never the person who spoke. */
    public record Voice(boolean erased, List<String> heard) {}

    /** id is made by the sender: sent twice = one message. problem: true = something is wrong; false = something to do or to answer. voice: a recording, instead of the words or with them. */
    public record NewSpot(UUID id, UUID projectId, BigDecimal lat, BigDecimal lng, String text, UUID assignedToId, boolean problem, boolean urgent, byte[] voice) {}

    /** For the phone of a person: what somebody else left on the map, for this person or for everybody. No amount. */
    public record Left(UUID id, UUID projectId, String title, String text, String from, boolean forMe, boolean problem, Instant at, BigDecimal lat, BigDecimal lng, boolean voice, boolean erased, boolean heard) {}

    private final JdbcTemplate jdbc;
    private final TicketService tickets;
    private final AnswerVoice voices;

    public TicketPlaces(JdbcTemplate jdbc, TicketService tickets, AnswerVoice voices) {
        this.voices = voices;
        this.jdbc = jdbc;
        this.tickets = tickets;
    }

    @Transactional(readOnly = true)
    public List<Spot> of(AppUser me, UUID site) {
        List<Object> args = new ArrayList<>(List.of(me.getOrgId(), site));
        String seen = tickets.readVisibilityFragment(me, args);
        return jdbc.query("""
                select t.id, t.title, t.type, t.status, coalesce(a.full_name, a.email), t.created_at, coalesce(s.lat, x.lat), coalesce(s.lng, x.lng), q.kind, v.id is not null, v.erased_at is not null,
                       (select array_agg(coalesce(u.full_name, u.email) order by h.heard_at) from ticket_heard h join app_user u on u.id = h.user_id where h.ticket_id = t.id and h.user_id <> t.created_by), """ + TicketPhotoService.FIRST + """

                  from ticket t left join ticket_spot s on s.ticket_id = t.id left join plc_problem q on q.ticket_id = t.id left join site_problem x on x.ticket_id = t.id and not x.position_mocked left join app_user a on a.id = t.assigned_to left join answer_voice v on v.id = t.id
                 where t.org_id = ? and t.project_id = ? and coalesce(s.lat, x.lat) is not null and (t.status not in ('RESOLVED', 'CLOSED', 'CANCELLED') or t.created_at > now() - interval '30 days')
                """ + (seen == null ? "" : seen) + " order by t.created_at desc limit 200", (rs, i) -> new Spot(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                !List.of("RESOLVED", "CLOSED", "CANCELLED").contains(rs.getString(4)), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getString(9),
                rs.getBoolean(10) ? new Voice(rs.getBoolean(11), rs.getArray(12) == null ? List.of() : List.of((String[]) rs.getArray(12).getArray())) : null, TicketPhotoService.url(rs.getObject(1, UUID.class), rs.getObject(13, UUID.class))), args.toArray());
    }

    @Transactional
    public UUID leave(Authentication auth, AppUser me, NewSpot n) {
        if (n == null || n.id() == null || n.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        if (n.lat() == null || n.lng() == null || n.lat().abs().doubleValue() > 90 || n.lng().abs().doubleValue() > 180) throw new BadRequestException("SPOT_PLACE", "Touchez l'endroit sur la carte.");
        String text = n.text() == null ? "" : n.text().trim();
        boolean spoken = n.voice() != null && n.voice().length > 0;
        if (text.isEmpty() && spoken) text = "Message vocal";
        if (text.length() < 3 || text.length() > 1000) throw new BadRequestException("SPOT_TEXT", "Parlez, ou écrivez le message : de 3 à 1 000 lettres.");
        if (n.assignedToId() != null) requireReader(me, n.projectId(), n.assignedToId());
        List<Map<String, Object>> sent = jdbc.queryForList("select t.created_by, t.org_id from ticket t where t.id = ?", n.id());
        if (!sent.isEmpty()) {
            if (me.getId().equals(sent.getFirst().get("created_by"))) return n.id();
            throw new ResourceNotFoundException("TICKET_NOT_FOUND", "Message introuvable.");
        }
        String title = text.lines().findFirst().orElse(text);
        tickets.create(auth, n.id(), title.length() > 120 ? title.substring(0, 119) + "…" : title, text, n.projectId(), n.assignedToId(), n.urgent() ? "HIGH" : "MEDIUM", null, null, null,
                n.problem() ? "PROBLEME" : "DEMANDE", "AUTRE", null, null, null, null, false);
        jdbc.update("insert into ticket_spot (ticket_id, org_id, project_id, lat, lng, created_by) values (?, ?, ?, ?, ?, ?)", n.id(), me.getOrgId(), n.projectId(), n.lat(), n.lng(), me.getId());
        if (spoken) voices.keep(me, n.id(), new Refusal(null, null, n.voice()));
        return n.id();
    }

    /** Null: nobody spoke on this ticket, or this is the voice of something else (a refusal has its own door). The person is already allowed to read it, or it is asked through {@link #sound}. */
    @Transactional(readOnly = true)
    public Voice voice(AppUser me, UUID ticket) {
        return jdbc.query("select v.erased_at is not null from answer_voice v join ticket t on t.id = v.id where v.id = ? and v.org_id = ?", (rs, i) -> new Voice(rs.getBoolean(1), List.of()), ticket, me.getOrgId()).stream().findFirst().orElse(null);
    }

    @Transactional(readOnly = true)
    public AnswerVoice.Sound sound(Authentication auth, AppUser me, UUID ticket) {
        if (tickets.get(auth, ticket) == null) throw new ResourceNotFoundException("VOICE_NOT_FOUND", "Message vocal introuvable.");
        return voices.read(me.getOrgId(), ticket);
    }

    /** This person played the voice. Said once; again, or for a ticket without voice or not seen by this person, changes nothing. */
    @Transactional
    public void heard(Authentication auth, AppUser me, List<UUID> ids) {
        if (ids == null) return;
        ids.stream().filter(java.util.Objects::nonNull).distinct().limit(200).filter(id -> tickets.get(auth, id) != null).forEach(id -> jdbc.update(
                "insert into ticket_heard (ticket_id, user_id, org_id) select v.id, ?, v.org_id from answer_voice v where v.id = ? and v.org_id = ? on conflict do nothing", me.getId(), id, me.getOrgId()));
    }

    /** The open ones, and the voices of the last week, of the chantiers of this person. The oldest leave first: 100 at most. */
    @Transactional(readOnly = true)
    public List<Left> left(AppUser me) {
        List<Object> args = new ArrayList<>(List.of(me.getId(), me.getId(), me.getOrgId(), me.getId(), me.getId()));
        String seen = tickets.readVisibilityFragment(me, args);
        return jdbc.query("""
                select t.id, t.project_id, t.title, t.description, coalesce(c.full_name, c.email), coalesce(t.assigned_to = ?, false), t.type = 'PROBLEME', t.created_at, s.lat, s.lng, v.id is not null and v.erased_at is null, v.erased_at is not null,
                       exists (select 1 from ticket_heard h where h.ticket_id = t.id and h.user_id = ?)
                  from ticket t join ticket_spot s on s.ticket_id = t.id left join plc_problem q on q.ticket_id = t.id left join answer_voice v on v.id = t.id join app_user c on c.id = t.created_by
                 where t.org_id = ? and q.ticket_id is null and t.created_by <> ? and (t.assigned_to is null or t.assigned_to = ?)
                   and (t.status not in ('RESOLVED', 'CLOSED', 'CANCELLED') or v.id is not null and t.created_at > now() - interval '7 days')
                """ + (seen == null ? "" : seen) + " order by t.created_at desc, t.id limit 100", (rs, i) -> new Left(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(3).equals(rs.getString(4)) ? null : rs.getString(4), rs.getString(5), rs.getBoolean(6), rs.getBoolean(7), rs.getTimestamp(8).toInstant(), rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getBoolean(11), rs.getBoolean(12), rs.getBoolean(13)), args.toArray());
    }

    /** A message for a person who cannot open it would wait for ever. */
    private void requireReader(AppUser me, UUID site, UUID who) {
        if (readers(me, site).stream().noneMatch(r -> r.id().equals(who))) throw new BadRequestException("SPOT_READER", "Cette personne ne voit pas les signalements de ce chantier.");
    }

    public record Reader(UUID id, String name) {}

    @Transactional(readOnly = true)
    public List<Reader> readers(AppUser me, UUID site) {
        return jdbc.query("select u.id, coalesce(u.full_name, u.email) from app_user u where u.org_id = ? and u.is_active and hydra_has_permission(u.id, 'TICKET_READ') and hydra_sees_project(?, u.id, 'TICKET_READ') order by 2",
                (rs, i) -> new Reader(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), site);
    }
}
