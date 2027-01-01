package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.guard.CompanyLists.Nature;
import tn.hydra.place.LineMath.Span;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * T369 (docs/modules/place/lignes.md LI16): earth, rock and sand of a trench, said by stretch. Metres only: no volume, no amount. A piece hangs on what was said of the line (lin_seen), so the line,
 * the step and the person are written once, and what is taken back there is taken back here.
 */
@Component
public class Grounds {

    static final String EARTH = "EARTH", ROCK = "ROCK", SAND = "SAND";
    private static final int MOST = 60;
    /** An order by: what was marked at its beginning and its end is said after the rough pieces of a day: these do not move it (T398). s: the name of lin_seen. */
    static final String MARKED_LAST = " exists (select 1 from lin_rock_mark k where k.seen_id = s.id)";
    /** The office measured here: what the site had said of this rock is no longer counted (T399). Never written in the base. */
    private static final String OVER = "OVER";

    /** kind: EARTH, ROCK or SAND, from and to in metres from the start of the line. A kind that HYDRA does not know is left out: what the site said is never refused for it. */
    public record Ground(String kind, BigDecimal from, BigDecimal to) {}

    /** Metres said earth, rock and sand; the same metres count once, the last word wins between earth and rock. pieces: where, in the order of the line. */
    public record Said(BigDecimal earth, BigDecimal rock, BigDecimal sand, List<Ground> pieces) {}

    private final JdbcTemplate jdbc;

    Grounds(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Only where the ground is opened. */
    static boolean asked(String step, Nature nature) {
        return nature == Nature.WORK && Normalizer.normalize(step, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim().matches("(tranch|fouille|terrass|deblai|excav).*");
    }

    /** What is outside of the stretch said is cut off. */
    void keep(UUID org, UUID seen, Span stretch, List<Ground> said) {
        if (said == null || said.isEmpty()) return;
        List<Ground> in = said.stream().limit(MOST).filter(g -> g != null && g.kind() != null && g.from() != null && g.to() != null && List.of(EARTH, ROCK, SAND).contains(g.kind()))
                .map(g -> new Ground(g.kind(), LineMath.round(Math.max(stretch.from(), g.from().doubleValue())), LineMath.round(Math.min(stretch.to(), g.to().doubleValue())))).filter(g -> g.to().compareTo(g.from()) > 0).toList();
        jdbc.batchUpdate("insert into lin_ground (org_id, seen_id, kind, from_pk, to_pk) values (?, ?, ?, ?, ?)", pieces(in).stream().map(g -> new Object[] {org, seen, g.kind(), g.from(), g.to()}).toList());
    }

    /** By line, then by step. The last word wins: the days, then the marks, then what the office measured. The same order as {@link RockPieces}: the same metres. */
    Map<UUID, Map<String, Said>> of(UUID org, UUID site) {
        record Row(UUID line, String step, Ground ground) {}
        List<Row> rows = jdbc.query("""
                select s.line_id, s.step, g.kind, g.from_pk, g.to_pk, g.over_from, g.over_to from lin_ground g join lin_seen s on s.id = g.seen_id
                 where g.org_id = ? and s.project_id = ? and s.cancelled_at is null and s.id not in (select hydra_seen_away(?)) order by g.measured,""" + MARKED_LAST + ", s.seen_on, s.created_at, s.id, g.from_pk",
                (rs, i) -> List.of(new Row(rs.getObject(1, UUID.class), rs.getString(2), new Ground(OVER, rs.getBigDecimal(6), rs.getBigDecimal(7))), new Row(rs.getObject(1, UUID.class), rs.getString(2), new Ground(rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5)))),
                org, site, org).stream().flatMap(List::stream).filter(r -> r.ground().from() != null).toList();
        return rows.stream().collect(Collectors.groupingBy(Row::line, TreeMap::new, Collectors.groupingBy(Row::step, Collectors.collectingAndThen(Collectors.mapping(Row::ground, Collectors.toList()), Grounds::said))));
    }

    static Said said(List<Ground> inOrder) {
        List<Ground> all = pieces(inOrder);
        return new Said(metres(all, EARTH), metres(all, ROCK), metres(all, SAND), all);
    }

    /** « terre 80 m, rocher 20 m, sable 20 m »; null when nothing was said. */
    static String words(List<Ground> said) {
        if (said == null || said.isEmpty()) return null;
        Said s = said(said.stream().filter(g -> g != null && g.kind() != null && g.from() != null && g.to() != null && g.to().compareTo(g.from()) > 0).toList());
        String all = Stream.of(word("terre", s.earth()), word("rocher", s.rock()), word("sable", s.sand())).filter(java.util.Objects::nonNull).collect(Collectors.joining(", "));
        return all.isEmpty() ? null : all;
    }

    private static String word(String name, BigDecimal metres) { return metres.signum() == 0 ? null : name + " " + Math.max(1, Math.round(metres.doubleValue())) + " m"; }

    private static BigDecimal metres(List<Ground> all, String kind) { return LineMath.round(LineMath.length(spans(all, kind))); }

    private static List<Span> spans(List<Ground> all, String kind) {
        return all.stream().filter(g -> g.kind().equals(kind)).map(g -> new Span(g.from().doubleValue(), g.to().doubleValue())).toList();
    }

    /** Earth and rock cover each other, the last one said on top; sand lies on both. */
    private static List<Ground> pieces(List<Ground> inOrder) {
        List<Span> earth = new ArrayList<>(), rock = new ArrayList<>();
        for (Ground g : inOrder) {
            if (SAND.equals(g.kind())) continue;
            Span s = new Span(g.from().doubleValue(), g.to().doubleValue());
            if (OVER.equals(g.kind())) {
                List<Span> kept = rock.stream().flatMap(o -> LineMath.minus(o, List.of(s)).stream()).toList();
                rock.clear();
                rock.addAll(kept);
                continue;
            }
            List<Span> mine = EARTH.equals(g.kind()) ? earth : rock, other = mine == earth ? rock : earth;
            List<Span> left = other.stream().flatMap(o -> LineMath.minus(o, List.of(s)).stream()).toList();
            other.clear();
            other.addAll(left);
            mine.add(s);
        }
        return Stream.of(pieces(EARTH, earth), pieces(ROCK, rock), pieces(SAND, spans(inOrder, SAND))).flatMap(x -> x).sorted(java.util.Comparator.comparing(Ground::from)).toList();
    }

    private static Stream<Ground> pieces(String kind, List<Span> spans) { return LineMath.union(spans).stream().map(s -> new Ground(kind, LineMath.round(s.from()), LineMath.round(s.to()))); }
}
