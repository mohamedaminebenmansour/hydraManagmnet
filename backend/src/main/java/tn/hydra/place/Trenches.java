package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.place.LineMath.Span;
import tn.hydra.place.RockPieces.Cut;
import tn.hydra.place.TrenchMath.Piece;
import tn.hydra.place.TrenchMath.Result;
import tn.hydra.place.TrenchMath.Sum;
import tn.hydra.place.TrenchSettings.Book;
import tn.hydra.place.TrenchSettings.Sizes;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static tn.hydra.place.TrenchMath.say;

/** T378 (docs/modules/line/quantites.md): what was dug on a line, with the rock apart, in metres and in m³, each number with its formula. Read only, no amount. */
@Service
public class Trenches {

    /** PLAN: all the line. SAID: what the site said or measured. ACCEPTED: what the office accepted. PART: between two places. */
    public enum What { PLAN, SAID, ACCEPTED, PART }

    /** volume null: the plan does not give it. unit: M or M3 said by the contract, null = the one of the article. */
    public record Row(String key, String label, BigDecimal metres, BigDecimal volume, String formula, String unit) {}

    public record Cutting(BigDecimal from, BigDecimal to, String where, boolean rock, boolean sand, BigDecimal digFrom, BigDecimal digTo, BigDecimal volume, String formula) {}

    public record Trench(UUID lineId, String line, What what, String where, BigDecimal metres, UUID bookId, String book, Sizes sizes, List<Row> rows, List<Cutting> cuttings, List<String> missing) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final Lines lines;
    private final RockPieces rocks;
    private final TrenchSettings settings;

    public Trenches(JdbcTemplate jdbc, PlaceAccess access, Lines lines, RockPieces rocks, TrenchSettings settings) {
        this.jdbc = jdbc;
        this.access = access;
        this.lines = lines;
        this.rocks = rocks;
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public Trench of(AppUser me, UUID lineId, What what, BigDecimal from, BigDecimal to, UUID bookId) {
        UUID site = jdbc.queryForList("select project_id from lin_line where id = ? and org_id = ? and archived_at is null and hydra_sees_project(project_id, ?, 'SITE_DAY_READ')", UUID.class, lineId, me.getOrgId(), me.getId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("LINE_NOT_FOUND", "Cette ligne n'existe plus : rechargez la page."));
        Lines.Line line = lines.of(me, site, lineId).getFirst();
        Book book = settings.one(me, site, bookId);
        List<Span> stretches = stretches(line, what, from, to);
        Result r = read(me, site, line, stretches, book.sizes());
        return new Trench(line.id(), line.name(), what, String.join(" ; ", LineMath.union(stretches).stream().map(s -> Lines.stretch(line.points(), s.from(), s.to())).toList()), LineMath.round(LineMath.length(stretches)),
                bookId, book.name(), book.sizes(), rows(r, book.sizes()), r.pieces().stream().map(p -> cutting(line, p)).toList(), r.missing());
    }

    /** The same numbers for the check of a stretch (T379) and for the paper: one calculation. */
    Result read(AppUser me, UUID site, Lines.Line line, List<Span> stretches, Sizes sizes) {
        List<Cut> rock = RockPieces.cuts(rocks.rows(me.getOrgId(), site).stream().filter(x -> x.line().equals(line.id())).toList());
        List<Span> sand = line.steps().stream().filter(s -> s.ground() != null).flatMap(s -> s.ground().pieces().stream()).filter(g -> Grounds.SAND.equals(g.kind())).map(g -> new Span(g.from().doubleValue(), g.to().doubleValue())).toList();
        return TrenchMath.of(line.points(), stretches, rock.stream().map(Cut::span).toList(), rock.stream().filter(c -> RockPieces.ACCEPTED.equals(c.row().state())).map(Cut::span).toList(), sand, sizes);
    }

    private static List<Span> stretches(Lines.Line line, What what, BigDecimal from, BigDecimal to) {
        double start = line.from().doubleValue(), end = line.to().doubleValue();
        if (what == What.PLAN) return end > start ? List.of(new Span(start, end)) : List.of();
        if (what == What.PART) {
            if (from == null || to == null || from.compareTo(to) >= 0 || from.doubleValue() < start - 0.01 || to.doubleValue() > end + 0.01) throw new BadRequestException("LINE_WHERE", "Choisissez deux endroits de la ligne, dans son sens.");
            return List.of(new Span(from.doubleValue(), to.doubleValue()));
        }
        return LineMath.union(line.steps().stream().filter(Lines.Step::asksGround).flatMap(s -> Lines.spans(s.parts(), p -> what == What.SAID || "ACCEPTED".equals(p.state())).stream()).toList());
    }

    static List<Row> rows(Result r, Sizes s) {
        List<Row> out = new ArrayList<>();
        out.add(row("DIG", "Fouille en terrain ordinaire", r.earth(), many(r.pieces(), false), s.digUnit()));
        out.add(row("ROCK", "Fouille en rocher", r.rock(), many(r.pieces(), true), s.rockUnit()));
        if (r.rock().metres().signum() > 0) out.add(row("ROCK_ACCEPTED", "dont accepté par le client", r.rockAccepted(), null, s.rockUnit()));
        out.add(row("PIPE", "Tuyau", r.pipe(), "3,14 × diamètre² / 4 × longueur : la place qu'il prend", "M"));
        out.add(row("SAND", "Sable", r.sand(), "(largeur × (" + say(s.bed(), 2) + " + diamètre + " + say(s.cover(), 2) + ") − place du tuyau) × longueur", s.sandUnit()));
        boolean known = r.fill().volume() != null;
        out.add(row("FILL", "Remblai", r.fill(), known ? say(r.earth().volume().add(r.rock().volume()), 2) + " − " + say(r.pipe().volume(), 2) + " − " + say(r.sand().volume(), 2) + " = " + say(r.fill().volume(), 2) + " m³" : null, s.fillUnit()));
        out.add(row("LEFT", "Terre en trop", r.left(), known ? "fouille − remblai ; en camion : × " + say(s.swelling(), 2) + " = " + say(r.trucks().volume(), 2) + " m³" : null, "M3"));
        return out;
    }

    private static String many(List<Piece> all, boolean rock) {
        List<String> said = all.stream().filter(p -> p.rock() == rock && p.formula() != null).map(Piece::formula).toList();
        return said.isEmpty() ? null : said.size() == 1 ? said.getFirst() : said.size() + " morceaux, un à chaque point du plan et à chaque changement de sol";
    }

    private static Row row(String key, String label, Sum sum, String formula, String unit) { return new Row(key, label, LineMath.round(sum.metres().doubleValue()), volume(sum.volume()), formula, unit); }

    private static Cutting cutting(Lines.Line line, Piece p) {
        return new Cutting(p.from(), p.to(), Lines.stretch(line.points(), p.from().doubleValue(), p.to().doubleValue()), p.rock(), p.sand(), digits(p.digFrom()), digits(p.digTo()), volume(p.dig()), p.formula());
    }

    /** m³ with three digits, as every quantity of a contract. */
    static BigDecimal volume(BigDecimal v) { return v == null ? null : v.setScale(3, RoundingMode.HALF_UP); }

    private static BigDecimal digits(BigDecimal v) { return v == null ? null : v.setScale(3, RoundingMode.HALF_UP); }
}
