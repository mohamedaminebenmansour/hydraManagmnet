package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.ticket.TicketPlaces;
import tn.hydra.ticket.TicketService.TicketResponse;
import tn.hydra.ticket.TicketProblems;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** T267, T268, T270 (docs/modules/place/problemes.md): a problem said at its place on a line or on the map, then solved with what worked. The ticket module keeps it; here the place is checked. */
@Service
public class SiteProblems {

    /** Three questions: kind, where, a few words (PB2). lineId with fromPk (and toPk), or pieceId, or lat and lng, or no place. happenedAt null: now. */
    public record Say(UUID id, UUID projectId, String kind, String text, UUID lineId, String step, BigDecimal fromPk, BigDecimal toPk, UUID pieceId, BigDecimal lat, BigDecimal lng, UUID partyId, Instant happenedAt, UUID assignedToId, boolean urgent) {}

    /** solvedAt null: now. lostHours, cost null: « je ne sais pas ». */
    public record Solve(String solution, Instant solvedAt, BigDecimal lostHours, BigDecimal cost) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final Lines lines;
    private final TicketProblems problems;
    private final TicketPlaces tickets;
    private final CompanyLists lists;
    private final EventLogService audit;

    public SiteProblems(JdbcTemplate jdbc, PlaceAccess access, Lines lines, TicketProblems problems, TicketPlaces tickets, CompanyLists lists, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.lines = lines;
        this.problems = problems;
        this.tickets = tickets;
        this.lists = lists;
        this.audit = audit;
    }

    @Transactional
    public UUID say(Authentication auth, AppUser me, Say s) {
        if (s == null || s.id() == null || s.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        access.require(me, s.projectId(), "TICKET_WRITE");
        String kind = PlaceAccess.words(s.kind(), 80), text = s.text() == null || s.text().isBlank() ? null : s.text().trim();
        if (kind == null || lists.active(me.getOrgId(), CompanyLists.Kind.PROBLEM_KIND).stream().noneMatch(i -> i.label().equals(kind))) throw new BadRequestException("PROBLEM_KIND", "Choisissez la sorte de problème.");
        if (text != null && text.length() > 1000) throw new BadRequestException("TEXT_TOO_LONG", "Texte trop long : 1 000 lettres au plus.");
        if (s.partyId() != null && jdbc.queryForList("select 1 from sub_contract where org_id = ? and project_id = ? and party_id = ? limit 1", me.getOrgId(), s.projectId(), s.partyId()).isEmpty()) {
            throw new BadRequestException("PROBLEM_PARTY", "Ce sous-traitant ne travaille pas sur ce chantier.");
        }
        if (s.assignedToId() != null && tickets.readers(me, s.projectId()).stream().noneMatch(r -> r.id().equals(s.assignedToId()))) throw new BadRequestException("SPOT_READER", "Cette personne ne voit pas les signalements de ce chantier.");
        Instant now = Instant.now(), happened = s.happenedAt() == null ? now : s.happenedAt();
        if (happened.isAfter(now.plusSeconds(300))) throw new BadRequestException("PROBLEM_WHEN", "Cette heure n'est pas encore arrivée.");
        if (happened.isBefore(now.minus(Duration.ofDays(60)))) throw new BadRequestException("PROBLEM_WHEN", "Trop ancien : 60 jours au plus.");
        TicketProblems.At at = where(me, s.projectId(), new TicketProblems.At(s.lineId(), s.step(), s.fromPk(), s.toPk(), s.pieceId(), s.lat(), s.lng()));
        if (problems.say(auth, me, new TicketProblems.Write(s.id(), s.projectId(), kind, text, at, s.partyId(), happened.isAfter(now) ? now : happened, s.assignedToId(), s.urgent()))) {
            audit.log("PROBLEM_SAID", "ticket", s.id(), "{}");
        }
        return s.id();
    }

    /** The place as it is written: on the line, on a piece of this chantier, or nowhere. A half position is left out. */
    TicketProblems.At where(AppUser me, UUID site, TicketProblems.At s) {
        if (s.lineId() != null && s.pieceId() != null) throw new BadRequestException("PROBLEM_PLACE", "Un problème est sur une ligne ou sur un ouvrage, pas les deux.");
        BigDecimal lat = s.lat(), lng = s.lng(), from = null, to = null;
        String step = null;
        if (s.pieceId() != null && jdbc.queryForList("select 1 from pce_piece i join pce_plan p on p.id = i.plan_id where i.id = ? and i.org_id = ? and p.project_id = ?", s.pieceId(), me.getOrgId(), site).isEmpty()) {
            throw new BadRequestException("PIECE_NOT_FOUND", "Ce morceau n'existe plus : rechargez la page.");
        }
        if (s.lineId() != null) {
            Lines.Line line = lines.of(me, site, s.lineId()).stream().findFirst().orElseThrow(() -> new BadRequestException("LINE_NOT_FOUND", "Cette ligne n'existe plus : rechargez la page."));
            if (s.fromPk() == null) throw new BadRequestException("LINE_WHERE", "Dites à quel point de la ligne.");
            from = s.fromPk();
            to = s.toPk() == null || s.toPk().compareTo(from) < 0 ? from : s.toPk();
            if (from.compareTo(line.from()) < 0 || to.compareTo(line.to()) > 0) throw new BadRequestException("LINE_OUTSIDE", "Cet endroit n'est pas sur la ligne.");
            step = line.steps().stream().map(Lines.Step::label).filter(l -> l.equals(s.step())).findFirst().orElse(null);
            double[] at = lat != null && lng != null ? null : LineMath.at(line.points(), (from.doubleValue() + to.doubleValue()) / 2);
            if (at != null) { lat = degrees(at[0]); lng = degrees(at[1]); }
        }
        boolean known = lat != null && lng != null && lat.abs().doubleValue() <= 90 && lng.abs().doubleValue() <= 180;
        return new TicketProblems.At(s.lineId(), step, from, to, s.pieceId(), known ? lat : null, known ? lng : null);
    }

    @Transactional
    public void solve(Authentication auth, AppUser me, UUID id, Solve s) {
        TicketResponse t = problems.held(auth, id);
        boolean done = List.of("RESOLVED", "CLOSED").contains(t.status());
        if (done && !me.getId().equals(t.createdById()) && !me.getId().equals(t.assignedToId()) && !me.getId().equals(t.resolvedById()) && !access.may(me, t.projectId(), PlaceAccess.PLAN)) {
            throw new AccessDeniedException("The numbers are completed by who said it, who solved it or who checks the chantier");
        }
        String solution = s == null || s.solution() == null ? "" : s.solution().trim();
        if (!done && (solution.length() < 5 || solution.length() > 1000)) throw new BadRequestException("PROBLEM_SOLUTION", "Écrivez ce qui a réglé le problème : quelques mots suffisent, ils serviront la prochaine fois.");
        number(s == null ? null : s.lostHours(), 100_000, "PROBLEM_HOURS", "Les heures perdues : un nombre, comme 12.");
        number(s == null ? null : s.cost(), 1_000_000_000, "PROBLEM_COST", "Le coût : un montant, comme 350.");
        problems.solve(auth, me, t, solution, s == null ? null : s.solvedAt(), s == null ? null : s.lostHours(), s == null ? null : s.cost());
        audit.log(done ? "PROBLEM_COUNTED" : "PROBLEM_SOLVED", "ticket", id, "{}");
    }

    private static void number(BigDecimal n, long max, String code, String say) { if (n != null && (n.signum() < 0 || n.doubleValue() >= max)) throw new BadRequestException(code, say); }

    private static BigDecimal degrees(double d) { return BigDecimal.valueOf(Math.round(d * 1e6), 6); }
}
