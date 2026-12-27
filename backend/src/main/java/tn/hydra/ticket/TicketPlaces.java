package tn.hydra.ticket;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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

    public record Spot(UUID ticketId, String title, String type, String status, boolean open, String forWhom, Instant at, BigDecimal lat, BigDecimal lng, String kind) {}

    /** id is made by the sender: sent twice = one message. problem: true = something is wrong; false = something to do or to answer. */
    public record NewSpot(UUID id, UUID projectId, BigDecimal lat, BigDecimal lng, String text, UUID assignedToId, boolean problem, boolean urgent) {}

    private final JdbcTemplate jdbc;
    private final TicketService tickets;

    public TicketPlaces(JdbcTemplate jdbc, TicketService tickets) {
        this.jdbc = jdbc;
        this.tickets = tickets;
    }

    @Transactional(readOnly = true)
    public List<Spot> of(AppUser me, UUID site) {
        List<Object> args = new ArrayList<>(List.of(me.getOrgId(), site));
        String seen = tickets.readVisibilityFragment(me, args);
        return jdbc.query("""
                select t.id, t.title, t.type, t.status, coalesce(a.full_name, a.email), t.created_at, coalesce(s.lat, x.lat), coalesce(s.lng, x.lng), q.kind
                  from ticket t left join ticket_spot s on s.ticket_id = t.id left join plc_problem q on q.ticket_id = t.id left join site_problem x on x.ticket_id = t.id and not x.position_mocked left join app_user a on a.id = t.assigned_to
                 where t.org_id = ? and t.project_id = ? and coalesce(s.lat, x.lat) is not null and (t.status not in ('RESOLVED', 'CLOSED', 'CANCELLED') or t.created_at > now() - interval '30 days')
                """ + (seen == null ? "" : seen) + " order by t.created_at desc limit 200", (rs, i) -> new Spot(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                !List.of("RESOLVED", "CLOSED", "CANCELLED").contains(rs.getString(4)), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getString(9)), args.toArray());
    }

    @Transactional
    public UUID leave(Authentication auth, AppUser me, NewSpot n) {
        if (n == null || n.id() == null || n.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        if (n.lat() == null || n.lng() == null || n.lat().abs().doubleValue() > 90 || n.lng().abs().doubleValue() > 180) throw new BadRequestException("SPOT_PLACE", "Touchez l'endroit sur la carte.");
        String text = n.text() == null ? "" : n.text().trim();
        if (text.length() < 3 || text.length() > 1000) throw new BadRequestException("SPOT_TEXT", "Écrivez le message : de 3 à 1 000 lettres.");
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
        return n.id();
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
