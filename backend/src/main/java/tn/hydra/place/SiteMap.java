package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.PhotoProof;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.ticket.TicketPlaces;
import tn.hydra.ticket.TicketProblems;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T250, T251 (docs/modules/place/README.md): where the chantier is, its photos, its messages, its lines and its structures, on one page. */
@Service
public class SiteMap {

    public record Photo(UUID entryId, String url, String title, String who, Instant at, BigDecimal lat, BigDecimal lng, BigDecimal accuracy, String proof) {}

    /** background: streets drawn by OpenStreetMap. stockDays: under this number of days, the stock is said in the evening report. coverRule: OFF, WARN or REASON when a step covers what has no test or no photo.
     * holeDays, warnDays, warnMetres: from when « Ce soir » says a hole or a difficult place. canSwitch: the gérant. */
    public record Setting(boolean background, int stockDays, String coverRule, int holeDays, int warnDays, int warnMetres, boolean canSwitch) {}

    /** What a person chooses from, written by the company. parties: the subcontractors of this chantier. */
    public record Words(List<String> jumps, List<String> problems, List<CompanyLists.Item> specials, List<PlaceAccess.Choice> parties) {}

    public record Position(BigDecimal lat, BigDecimal lng) {}

    /** proposed: the last photo with a position, when nobody said where the chantier is. tickets, readers null: this person does not see the « signalements ». stuck: how many problems are open on each piece. waiting (T395): said on site without a plan, no place yet. works: those that nobody drew. rocks (T398): begun and not ended, or an end alone. rockPieces (T399): from where to where, each in one state. */
    public record Page(List<PlaceAccess.Choice> sites, UUID projectId, Position position, Position proposed, List<Photo> photos, long unplaced, List<TicketPlaces.Spot> spots, List<TicketPlaces.Reader> readers,
                       List<Lines.Line> lines, List<String> steps, List<Pieces.Structure> structures, List<PlaceAccess.Choice> free, Setting setting, boolean mayPlan, boolean maySay, boolean mayMessage,
                       List<SpecialPlaces.Special> specials, Words words, Map<UUID, Integer> stuck, List<FreeWorks.Waiting> waiting, List<FreeWorks.Work> works, List<Rocks.Mark> rocks, List<RockPieces.Piece> rockPieces) {}

    public record Change(Boolean background, Integer stockDays, String coverRule, Integer holeDays, Integer warnDays, Integer warnMetres) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final Lines lines;
    private final Pieces pieces;
    private final TicketPlaces tickets;
    private final TicketProblems problems;
    private final SpecialPlaces specials;
    private final CompanyLists lists;
    private final FreeWorks free;
    private final Rocks rocks;
    private final RockPieces rockPieces;
    private final EventLogService audit;

    public SiteMap(JdbcTemplate jdbc, PlaceAccess access, Lines lines, Pieces pieces, TicketPlaces tickets, TicketProblems problems, SpecialPlaces specials, CompanyLists lists, EventLogService audit, FreeWorks free, Rocks rocks, RockPieces rockPieces) {
        this.rockPieces = rockPieces;
        this.free = free;
        this.rocks = rocks;
        this.jdbc = jdbc;
        this.access = access;
        this.lines = lines;
        this.pieces = pieces;
        this.tickets = tickets;
        this.problems = problems;
        this.specials = specials;
        this.lists = lists;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID projectId) {
        List<PlaceAccess.Choice> sites = access.sites(me);
        UUID site = projectId != null ? access.site(me, projectId) : sites.isEmpty() ? null : sites.getFirst().id();
        if (site == null) return new Page(sites, null, null, null, List.of(), 0, null, null, List.of(), List.of(), List.of(), List.of(), setting(me), false, false, false, List.of(), new Words(List.of(), List.of(), List.of(), List.of()), Map.of(), List.of(), List.of(), List.of(), List.of());
        boolean reads = access.may(me, site, "TICKET_READ"), plan = access.may(me, site, PlaceAccess.PLAN);
        Setting set = setting(me);
        List<Lines.Line> drawn = lines.of(me, site);
        List<Pieces.Structure> structures = pieces.of(me, site);
        List<Photo> photos = photos(me, site);
        Position said = jdbc.query("select lat, lng from project where id = ? and org_id = ? and lat is not null", (rs, i) -> new Position(rs.getBigDecimal(1), rs.getBigDecimal(2)), site, me.getOrgId()).stream().findFirst().orElse(null);
        long unplaced = jdbc.queryForObject("select count(*) from site_media m join site_entry e on e.id = m.entry_id where e.org_id = ? and e.project_id = ? and e.kind = 'WORK' and e.status <> 'REFUSED' and m.kind = 'PHOTO' "
                + "and (e.lat is null or e.position_mocked) and e.captured_at > now() - interval '60 days'", Long.class, me.getOrgId(), site);
        return new Page(sites, site, said, said == null && !photos.isEmpty() ? new Position(photos.getFirst().lat(), photos.getFirst().lng()) : null, photos, unplaced, reads ? tickets.of(me, site) : null,
                reads ? tickets.readers(me, site) : null, drawn, lines.steps(me.getOrgId()), structures, plan ? pieces.free(me, site) : List.of(), set, plan,
                access.may(me, site, PlaceAccess.SAY), reads && access.may(me, site, "TICKET_WRITE"), specials.of(me, site, drawn, structures, new SpecialPlaces.Limits(set.warnDays(), set.warnMetres())), words(me, site),
                reads ? problems.stuck(me, site) : Map.of(), free.waiting(me, site), free.of(me, site), rocks.marks(me, site), rockPieces.of(me, site, drawn));
    }

    private Words words(AppUser me, UUID site) {
        return new Words(labels(me, CompanyLists.Kind.JUMP_REASON), labels(me, CompanyLists.Kind.PROBLEM_KIND), lists.active(me.getOrgId(), CompanyLists.Kind.SPECIAL_KIND),
                jdbc.query("select distinct y.id, y.name from sub_contract c join party y on y.id = c.party_id where c.org_id = ? and c.project_id = ? order by y.name", (rs, i) -> new PlaceAccess.Choice(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), site));
    }

    private List<String> labels(AppUser me, CompanyLists.Kind kind) { return lists.active(me.getOrgId(), kind).stream().map(CompanyLists.Item::label).toList(); }

    /** Photos of the work, sixty days, the last ones first. A position that the phone said false is not shown. */
    private List<Photo> photos(AppUser me, UUID site) {
        return jdbc.query("""
                select e.id, m.id, coalesce(e.article_label, e.note, ''), coalesce(u.full_name, u.email), e.captured_at, e.lat, e.lng, e.accuracy_m,""" + PhotoProof.entry("e", "m") + """
                  from site_entry e join app_user u on u.id = e.author_id
                  join lateral (select x.id, x.imported, x.created_at from site_media x join document_revision r on r.document_id = x.document_id and r.mime_type like 'image/%' where x.entry_id = e.id order by x.created_at limit 1) m on true
                 where e.org_id = ? and e.project_id = ? and e.kind = 'WORK' and e.status <> 'REFUSED' and e.lat is not null and not e.position_mocked and e.captured_at > now() - interval '60 days'
                 order by e.captured_at desc limit 200
                """, (rs, i) -> new Photo(rs.getObject(1, UUID.class), "/api/site-days/photos/" + rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getBigDecimal(6),
                rs.getBigDecimal(7), rs.getBigDecimal(8), PhotoProof.of(rs)), me.getOrgId(), site);
    }

    Setting setting(AppUser me) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        return jdbc.query("select background, stock_days, cover_rule, hole_days, warn_days, warn_metres from place_setting where org_id = ?", (rs, i) -> new Setting(rs.getBoolean(1), rs.getInt(2), rs.getString(3), rs.getInt(4), rs.getInt(5), rs.getInt(6), owner), me.getOrgId())
                .stream().findFirst().orElse(new Setting(false, 5, "WARN", 10, 7, 200, owner));
    }

    /** PL3: the gérant alone: with the background, the browser of each person asks a server outside HYDRA for the area looked at. */
    @Transactional
    public void change(AppUser me, Change c) {
        if (!Boolean.TRUE.equals(me.getIsOwner())) throw new BusinessRuleException("OWNER_ONLY", "Seul le gérant change ces réglages.");
        Setting now = setting(me);
        if (c == null) return;
        boolean background = c.background() == null ? now.background() : c.background();
        String cover = c.coverRule() == null ? now.coverRule() : c.coverRule();
        if (!List.of("OFF", "WARN", "REASON").contains(cover)) throw new BadRequestException("COVER_RULE", "Choisissez ce que HYDRA fait avant de couvrir.");
        int stock = number(c.stockDays(), now.stockDays(), 1, 60, "STOCK_DAYS", "De 1 à 60 jours."), hole = number(c.holeDays(), now.holeDays(), 1, 90, "HOLE_DAYS", "De 1 à 90 jours."),
                warn = number(c.warnDays(), now.warnDays(), 1, 60, "WARN_DAYS", "De 1 à 60 jours."), metres = number(c.warnMetres(), now.warnMetres(), 10, 5000, "WARN_METRES", "De 10 à 5 000 mètres.");
        jdbc.update("""
                insert into place_setting (org_id, background, stock_days, cover_rule, hole_days, warn_days, warn_metres, changed_by) values (?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (org_id) do update set background = excluded.background, stock_days = excluded.stock_days, cover_rule = excluded.cover_rule, hole_days = excluded.hole_days, warn_days = excluded.warn_days, warn_metres = excluded.warn_metres,
                       changed_by = excluded.changed_by, changed_at = now()
                """, me.getOrgId(), background, stock, cover, hole, warn, metres, me.getId());
        audit.log("PLACE_SETTING_CHANGED", "place_setting", me.getOrgId(), "{\"background\":" + background + ",\"stockDays\":" + stock + ",\"cover\":\"" + cover + "\",\"holeDays\":" + hole + ",\"warnDays\":" + warn + "}");
    }

    private static int number(Integer asked, int now, int least, int most, String code, String say) {
        if (asked == null) return now;
        if (asked < least || asked > most) throw new BadRequestException(code, say);
        return asked;
    }

    @Transactional
    public void place(AppUser me, UUID projectId, Position p) {
        access.require(me, projectId, PlaceAccess.PLAN);
        if (p == null || p.lat() == null || p.lng() == null || p.lat().abs().doubleValue() > 90 || p.lng().abs().doubleValue() > 180) {
            throw new BadRequestException("PLACE_POSITION", "Collez deux nombres : la latitude puis la longitude, comme 36.80, 10.18.");
        }
        jdbc.update("update project set lat = ?, lng = ? where id = ? and org_id = ?", p.lat(), p.lng(), projectId, me.getOrgId());
        audit.log("PROJECT_PLACED", "project", projectId, "{}");
    }
}
