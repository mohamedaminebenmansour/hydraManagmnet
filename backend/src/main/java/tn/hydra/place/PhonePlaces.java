package tn.hydra.place;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.guard.CompanyLists.Nature;
import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;
import tn.hydra.ticket.TicketPlaces;
import tn.hydra.ticket.TicketProblems;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * T259 (docs/modules/place/hors-ligne.md HL1 to HL3): what a phone keeps of the places of its chantiers, to say « jusqu'où » without network. Words and numbers only: no picture, no amount, no
 * duration that runs, so that the ETag says « nothing changed ».
 */
@Service
public class PhonePlaces {

    /** sites: the last ones where this person worked first, {@link #SITES} at most, only those that have a line, a work or an open problem. messages: of all the chantiers. bigWorks (T395): the steps of each big work, for what the office has not drawn. */
    public record Places(List<Site> sites, List<TicketPlaces.Left> messages, List<FreeWorks.KindSteps> bigWorks) {}

    /** says: this person may say how far the work is. works (T395): those of the chantier without a line and without a piece. rocks (T398): begun and not ended. rockToMeasure (T400): said and not measured; the phone asks a reason before a step that hides it. */
    public record Site(UUID id, boolean says, List<Line> lines, List<Structure> structures, List<Difficult> difficult, List<Trouble> problems, List<Solved> solved, List<FreeWorks.Work> works, List<Rocks.Open> rocks, List<RockThere> rockToMeasure) {}

    public record RockThere(UUID lineId, BigDecimal from, BigDecimal to) {}

    public record Line(UUID id, String name, BigDecimal from, BigDecimal to, List<Point> points, List<Step> steps) {}

    /** picture: of this step (T394). next: where the work starts again. done: the metres said or measured, the same metres once. holes: left behind. asksGround (T369): true where the phone asks earth or rock, and sand; absent elsewhere. hidesRock (T400): true for the steps after the trench that hide it. */
    public record Step(String label, Nature nature, String picture, BigDecimal next, List<Stretch> done, List<Stretch> holes, @JsonInclude(JsonInclude.Include.NON_NULL) Boolean asksGround, @JsonInclude(JsonInclude.Include.NON_NULL) Boolean hidesRock) {}

    public record Stretch(BigDecimal from, BigDecimal to) {}

    /** kind: the big work, TANK, STATION or OTHER (T393). A line is always PIPE. */
    public record Structure(UUID id, String name, WorkKind kind, List<Piece> pieces) {}

    /** done: the steps said (STEEL, FORM, POUR, DONE). beforePour: why HYDRA would ask a reason before « Béton coulé » (STEEL_PHOTO, BELOW). */
    public record Piece(UUID id, String label, int level, List<String> done, List<String> beforePour) {}

    /** missing: what is not ready. from, to null: on a piece. */
    public record Difficult(UUID id, UUID lineId, UUID pieceId, BigDecimal from, BigDecimal to, String kind, String where, String note, List<String> missing) {}

    public record Trouble(UUID id, UUID lineId, UUID pieceId, BigDecimal from, BigDecimal to, String kind, String where, String text, boolean urgent, Instant happenedAt) {}

    /** « Déjà vu »: what worked. */
    public record Solved(String kind, String where, String text, String solution) {}

    private static final int SITES = 4, OPEN = 100, SEEN = 20, WORDS = 300;

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final Lines lines;
    private final Pieces pieces;
    private final SpecialPlaces specials;
    private final SiteMap map;
    private final TicketProblems problems;
    private final TicketPlaces tickets;
    private final FreeWorks free;
    private final Rocks rocks;
    private final RockPieces rockPieces;

    public PhonePlaces(JdbcTemplate jdbc, PlaceAccess access, Lines lines, Pieces pieces, SpecialPlaces specials, SiteMap map, TicketProblems problems, TicketPlaces tickets, FreeWorks free, Rocks rocks, RockPieces rockPieces) {
        this.rockPieces = rockPieces;
        this.free = free;
        this.rocks = rocks;
        this.jdbc = jdbc;
        this.access = access;
        this.lines = lines;
        this.pieces = pieces;
        this.specials = specials;
        this.map = map;
        this.problems = problems;
        this.tickets = tickets;
    }

    @Transactional(readOnly = true)
    public Places read(Authentication auth) {
        AppUser me = access.me(auth);
        SiteMap.Setting set = map.setting(me);
        SpecialPlaces.Limits limits = new SpecialPlaces.Limits(set.warnDays(), set.warnMetres());
        return new Places(sites(me).stream().map(s -> site(me, s, limits)).toList(), tickets.left(me), free.steps(me.getOrgId()));
    }

    private List<UUID> sites(AppUser me) {
        Set<UUID> seen = access.sites(me).stream().map(PlaceAccess.Choice::id).collect(java.util.stream.Collectors.toSet());
        return jdbc.queryForList("""
                select p.id from project p where p.org_id = ?
                   and (exists (select 1 from lin_line l where l.project_id = p.id and l.archived_at is null) or exists (select 1 from ouvrage c where c.project_id = p.id and c.type <> 'COMMUN')
                        or exists (select 1 from plc_problem x join ticket t on t.id = x.ticket_id where x.project_id = p.id and t.status not in ('RESOLVED', 'CLOSED', 'CANCELLED')))
                 order by (select max(e.received_at) from site_entry e where e.org_id = p.org_id and e.project_id = p.id and e.author_id = ?) desc nulls last, p.name, p.id
                """, UUID.class, me.getOrgId(), me.getId()).stream().filter(seen::contains).limit(SITES).toList();
    }

    private Site site(AppUser me, UUID site, SpecialPlaces.Limits limits) {
        List<Lines.Line> all = lines.of(me, site);
        List<Pieces.Structure> structures = pieces.of(me, site);
        boolean reads = access.may(me, site, "TICKET_READ");
        return new Site(site, access.may(me, site, PlaceAccess.SAY), all.stream().map(PhonePlaces::line).toList(),
                structures.stream().map(s -> new Structure(s.id(), s.name(), s.kind(), s.pieces().stream().map(PhonePlaces::piece).toList())).toList(),
                specials.of(me, site, all, structures, limits).stream().map(s -> new Difficult(s.id(), s.lineId(), s.pieceId(), s.from(), s.to(), s.kind(), where(all, s.lineId(), s.where()), s.note(),
                        s.needs().stream().filter(n -> !n.ready()).map(SpecialPlaces.Need::label).toList())).toList(),
                !reads ? List.of() : problems.last(me, site, true, OPEN).stream().map(t -> new Trouble(t.id(), t.lineId(), t.pieceId(), t.from(), t.to(), t.kind(), where(all, t), cut(t.text() == null ? t.title() : t.text()), t.urgent(), t.happenedAt())).toList(),
                !reads ? List.of() : problems.last(me, site, false, SEEN).stream().map(t -> new Solved(t.kind(), where(all, t), cut(t.text() == null ? t.title() : t.text()), cut(t.solution()))).toList(), free.of(me, site), rocks.open(me, site),
                all.stream().flatMap(l -> rockPieces.toMeasure(me.getOrgId(), site, l.id()).stream().map(r -> new RockThere(l.id(), LineMath.round(r.from()), LineMath.round(r.to())))).toList());
    }

    private static Line line(Lines.Line l) {
        return new Line(l.id(), l.name(), l.from(), l.to(), l.points(), l.steps().stream().map(s -> new Step(s.label(), s.nature(), s.picture(), s.next(),
                LineMath.union(Lines.spans(s.parts(), p -> true)).stream().map(PhonePlaces::stretch).toList(), s.holes().stream().map(h -> new Stretch(h.from(), h.to())).toList(), s.asksGround() ? true : null, RockPieces.hides(l, s) ? true : null)).toList());
    }

    private static Stretch stretch(Span s) { return new Stretch(LineMath.round(s.from()), LineMath.round(s.to())); }

    private static Piece piece(Pieces.Piece p) {
        List<String> ask = new java.util.ArrayList<>();
        if (p.steps().stream().noneMatch(s -> s.step().equals("POUR"))) {
            if (p.steps().stream().noneMatch(s -> s.step().equals("STEEL") && s.pictured())) ask.add("STEEL_PHOTO");
            if (!p.below().isEmpty()) ask.add("BELOW");
        }
        return new Piece(p.id(), p.label(), p.level(), p.steps().stream().map(Pieces.Done::step).toList(), ask);
    }

    private static String where(List<Lines.Line> all, TicketProblems.Problem t) {
        if (t.piece() != null) return t.piece();
        return all.stream().filter(l -> l.id().equals(t.lineId())).findFirst().map(l -> l.name() + ", " + Lines.stretch(l.points(), t.from().doubleValue(), t.to().doubleValue())).orElse(null);
    }

    private static String where(List<Lines.Line> all, UUID line, String words) {
        return all.stream().filter(l -> l.id().equals(line)).findFirst().map(l -> l.name() + ", " + words).orElse(words);
    }

    private static String cut(String text) { return text == null || text.length() <= WORDS ? text : text.substring(0, WORDS - 1) + "…"; }
}
