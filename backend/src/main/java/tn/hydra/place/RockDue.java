package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.field.WorkStretches;
import tn.hydra.guard.CompanyLists.Nature;
import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;
import tn.hydra.place.RockPieces.Cut;
import tn.hydra.place.TrenchMath.Sum;
import tn.hydra.place.TrenchSettings.Sizes;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T401 (docs/modules/line/prix-du-rocher.md RP1 to RP6): how much rock a contract pays, and how much of it leaves the ordinary trench. Quantities, never an amount: the price is the one of the article.
 * Only what the client accepted. Nothing said in the contract: nothing is calculated.
 */
@Component
public class RockDue {

    /** The two contracts that pay rock. Names of columns are constants, never a text of a person. */
    public enum Side {
        CLIENT("market_id", "decompte_id"), SUB("contract_id", "attachment_id");

        final String owner, paper;

        Side(String owner, String paper) { this.owner = owner; this.paper = paper; }
    }

    /** article, dig: identities of the articles. way: FULL or SUPPLEMENT. */
    public record Price(UUID article, UUID dig, String unit, String way) {
        boolean full() { return "FULL".equals(way); }
    }

    /**
     * price null: nothing said. rock: the quantity of its article, cumul; off: what leaves the ordinary trench; null = it cannot be calculated, a person types it. notes: what to know before the paper.
     * accepted, others: the rocks that made these figures, accepted or refused. metres: of this contract, whatever its price says.
     */
    public record Due(Price price, BigDecimal rock, BigDecimal off, List<String> notes, List<UUID> accepted, List<UUID> others, Metres metres) {
        static final Due NOTHING = new Due(null, null, null, List.of(), List.of(), List.of(), Metres.NONE);

        /** Does a paper that moves these articles use the answers of the client? */
        List<UUID> behind(boolean rockMoves, boolean digMoves) {
            Set<UUID> out = new LinkedHashSet<>();
            if (rockMoves || digMoves && price != null && price.full()) out.addAll(accepted);
            if (digMoves && price != null && price.full()) out.addAll(others);
            return List.copyOf(out);
        }
    }

    /** Metres of rock: accepted by the client, without his answer yet, refused by him. */
    public record Metres(BigDecimal accepted, BigDecimal waiting, BigDecimal refused) {
        static final Metres NONE = new Metres(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        public boolean none() { return accepted.signum() == 0 && waiting.signum() == 0 && refused.signum() == 0; }
    }

    /** A trench accepted with its place. sizes: those of its check (T379), else those of the contract. */
    private record Dug(UUID line, Span span, String article, BigDecimal quantity, String unit, Sizes sizes) {}

    private final JdbcTemplate jdbc;
    private final RockPieces rocks;
    private final Lines lines;
    private final TrenchSettings settings;
    private final ObjectMapper json;

    public RockDue(JdbcTemplate jdbc, RockPieces rocks, Lines lines, TrenchSettings settings, ObjectMapper json) {
        this.jdbc = jdbc;
        this.rocks = rocks;
        this.lines = lines;
        this.settings = settings;
        this.json = json;
    }

    Price price(UUID org, Side side, UUID contract) {
        return jdbc.query("select article_id, dig_article_id, unit, way from lin_rock_price where org_id = ? and " + side.owner + " = ?",
                (rs, i) -> new Price(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4)), org, contract).stream().findFirst().orElse(null);
    }

    /**
     * PM2, PM4 (docs/modules/market/papiers-du-mois.md): what the next paper takes of an article. onSite: the cumul accepted, rock already cut; before: what the papers hold. Null = nothing to take.
     * Less than before is taken back in one case only: this much rock was paid as an ordinary trench, and is now paid as rock.
     */
    public static BigDecimal take(Due rock, String article, BigDecimal onSite, BigDecimal before) {
        if (onSite == null) return null;
        BigDecimal more = onSite.subtract(before);
        if (more.signum() > 0) return more;
        boolean trench = rock.price() != null && rock.price().full() && rock.price().dig() != null && rock.price().dig().toString().equals(article) && rock.off() != null;
        return more.signum() < 0 && trench && more.negate().compareTo(rock.off()) <= 0 ? more : null;
    }

    /** after: the day of the starting position, already paid (null = none). until: the last day of the paper (null = today). The caller has checked who reads this contract. */
    public Due of(UUID org, UUID site, Side side, UUID contract, LocalDate after, LocalDate until) {
        Price price = price(org, side, contract);
        Map<UUID, List<Cut>> cuts = rocks.rows(org, site).stream().collect(Collectors.groupingBy(RockPieces.Row::line)).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> RockPieces.cuts(e.getValue())));
        if (cuts.values().stream().allMatch(List::isEmpty)) return price == null ? Due.NOTHING : new Due(price, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(), List.of(), Metres.NONE);
        LocalDate end = until == null ? PlaceAccess.today() : until;
        Sizes sizes = settings.sizes(org, contract);
        List<Dug> dug = dug(org, site, side == Side.SUB ? contract : null, after, end, sizes);
        Map<UUID, List<Point>> points = lines.points(org, site);

        BigDecimal rock = BigDecimal.ZERO, off = BigDecimal.ZERO;
        double paid = 0, waits = 0, refused = 0, alone = 0;
        Set<String> missing = new LinkedHashSet<>();
        Set<UUID> yes = new LinkedHashSet<>(), no = new LinkedHashSet<>();
        List<Dug> ordinary = price == null || price.dig() == null ? List.of() : dug.stream().filter(d -> price.dig().toString().equals(d.article())).toList();
        for (Map.Entry<UUID, List<Cut>> line : cuts.entrySet()) {
            List<Point> plan = points.getOrDefault(line.getKey(), List.of());
            List<Span> his = side == Side.CLIENT ? null : LineMath.union(dug.stream().filter(d -> d.line().equals(line.getKey())).map(Dug::span).toList());
            List<Span> held = new ArrayList<>();                                                                   // rock that is not paid as an ordinary trench
            for (Cut c : line.getValue()) {
                List<Span> here = his == null ? List.of(c.span()) : his.stream().map(s -> common(s, c.span())).filter(s -> s.to() - s.from() >= 0.01).toList();
                if (here.isEmpty()) continue;
                String state = state(c, end);
                if (after != null && c.row().answeredOn() != null && !c.row().answeredOn().isAfter(after)) continue;       // inside the starting position
                double metres = LineMath.length(here);
                if (RockPieces.REFUSED.equals(state)) { refused += metres; no.add(c.row().seen()); continue; }
                held.addAll(here);
                if (!RockPieces.ACCEPTED.equals(state)) { waits += metres; continue; }
                paid += metres;
                yes.add(c.row().seen());
                if (price == null) continue;
                rock = plus(rock, quantity(plan, here, "M3".equals(price.unit()), sizes, missing));
                if (price.full()) alone += metres - here.stream().mapToDouble(s -> LineMath.common(ordinary.stream().filter(d -> d.line().equals(line.getKey())).map(Dug::span).toList(), s)).sum();
            }
            if (price == null || !price.full()) continue;
            for (Dug d : ordinary) {
                if (!d.line().equals(line.getKey())) continue;
                List<Span> in = held.stream().map(s -> common(s, d.span())).filter(s -> s.to() - s.from() >= 0.01).toList();
                if (in.isEmpty()) continue;
                BigDecimal q = WorkStretches.length(d.unit()) || StretchMath.cube(d.unit()) ? quantity(plan, in, StretchMath.cube(d.unit()), d.sizes(), missing) : null;
                off = plus(off, q == null ? null : q.min(d.quantity()));
            }
        }
        return new Due(price, round(rock), round(off), notes(side, price, paid, waits, refused, alone, missing), List.copyOf(yes), List.copyOf(no), new Metres(LineMath.round(paid), LineMath.round(waits), LineMath.round(refused)));
    }

    /** An answer written after the end of the paper still waits for this paper. */
    private static String state(Cut c, LocalDate end) { return c.row().answeredOn() != null && c.row().answeredOn().isAfter(end) ? RockPieces.MEASURED : c.row().state(); }

    /** Metres, or the volume of a trench in rock there. Null: the plan does not give it, and what is missing is said. */
    private static BigDecimal quantity(List<Point> plan, List<Span> rock, boolean cube, Sizes sizes, Set<String> missing) {
        if (!cube) return LineMath.round(LineMath.length(rock));
        TrenchMath.Result r = TrenchMath.of(plan, rock, rock, rock, List.of(), sizes);
        Sum s = r.rock();
        if (s.volume() == null) missing.addAll(r.missing());
        return s.volume();
    }

    private static List<String> notes(Side side, Price price, double paid, double waits, double refused, double alone, Set<String> missing) {
        List<String> out = new ArrayList<>();
        double all = paid + waits + refused;
        if (price == null) {
            if (all >= 0.01) out.add("Pas de prix du rocher dans ce contrat : " + m(all) + " de rocher ne sont pas calculés à part. Dites son prix dans le contrat.");
            return out;
        }
        if (!missing.isEmpty()) out.add("Pas de m³ pour le rocher : il manque " + String.join(", ", missing) + ". Complétez le plan de la ligne, ou écrivez la quantité mesurée.");
        if (waits >= 0.01) out.add(m(waits) + " de rocher attendent la réponse du client : " + (price.full() ? "ils ne sont ni dans le rocher, ni dans la fouille ordinaire." : "leur supplément n'est pas compté."));
        if (refused >= 0.01) out.add(m(refused) + " de rocher refusés par le client" + (price.full() ? " : ils sont comptés en fouille ordinaire." : " : pas de supplément.") + (side == Side.SUB ? " Vous les devez peut-être à ce sous-traitant : à décider par une personne." : ""));
        if (alone >= 0.01) out.add(m(alone) + " de rocher accepté ne sont dans aucun morceau de tranchée vérifié : regardez que la fouille ordinaire ne les compte pas aussi.");
        return out;
    }

    /** The trenches accepted with a place. contract null: whoever dug. A subcontractor: his own, also when the article is not in his contract (T379 keeps who did it). */
    private List<Dug> dug(UUID org, UUID site, UUID contract, LocalDate after, LocalDate end, Sizes usual) {
        Date from = after == null ? null : Date.valueOf(after);
        return jdbc.query("""
                select m.line_id, m.from_pk, m.to_pk, x.article_key, x.done_quantity, x.done_uom, c.sizes::text, m.step
                  from lin_measure m join site_entry x on x.id = hydra_entry_counts(m.entry_id) and hydra_entry_stretch(x.id) = m.entry_id join lin_line l on l.id = m.line_id and l.archived_at is null
                  left join lin_check_article a on a.entry_id = x.id left join lin_check c on c.id = a.check_id
                 where m.org_id = ? and x.project_id = ? and (?::uuid is null or x.contract_id = ? or c.contract_id = ?) and x.done_quantity is not null
                   and (x.captured_at at time zone 'Africa/Tunis')::date <= ? and (?::date is null or (x.captured_at at time zone 'Africa/Tunis')::date > ?::date)
                """, (rs, i) -> Grounds.asked(rs.getString(8), Nature.WORK) ? new Dug(rs.getObject(1, UUID.class), new Span(rs.getDouble(2), rs.getDouble(3)), rs.getString(4), rs.getBigDecimal(5), rs.getString(6),
                rs.getString(7) == null ? usual : json.readValue(rs.getString(7), Sizes.class)) : null, org, site, contract, contract, contract, Date.valueOf(end), from, from).stream().filter(java.util.Objects::nonNull).toList();
    }

    // ---- RP5: an issued paper keeps the answer ----

    /** In the transaction that freezes the paper. rockMoves, digMoves: the paper has a quantity of these articles. */
    public void fix(UUID org, Side side, UUID paper, Due due, boolean rockMoves, boolean digMoves) {
        jdbc.batchUpdate("insert into lin_rock_paper (org_id, seen_id, " + side.paper + ") values (?, ?, ?)", due.behind(rockMoves, digMoves).stream().map(id -> new Object[] {org, id, paper}).toList());
    }

    /** The bill came back into draft. */
    public void release(UUID org, UUID decompte) { jdbc.update("update lin_rock_paper set released_at = now() where org_id = ? and decompte_id = ? and released_at is null", org, decompte); }

    /** Refuses when this rock is behind an issued paper. */
    static void free(JdbcTemplate jdbc, UUID org, UUID seen) {
        jdbc.queryForList("select coalesce('le décompte n°' || d.number, 'l''attachement n°' || a.number) from lin_rock_paper p left join mkt_decompte d on d.id = p.decompte_id left join sub_attachment a on a.id = p.attachment_id where p.org_id = ? and p.seen_id = ? and p.released_at is null limit 1",
                String.class, org, seen).stream().findFirst().ifPresent(paper -> { throw new BusinessRuleException("ROCK_ON_PAPER", "Ce rocher est dans " + paper + " : sa réponse ne change plus. Une différence s'écrit dans le papier suivant."); });
    }

    private static Span common(Span a, Span b) { return new Span(Math.max(a.from(), b.from()), Math.min(a.to(), b.to())); }

    private static BigDecimal plus(BigDecimal a, BigDecimal b) { return a == null || b == null ? null : a.add(b); }

    private static BigDecimal round(BigDecimal v) { return v == null ? null : v.setScale(2, RoundingMode.HALF_UP); }

    private static String m(double metres) { return LineMath.round(metres).stripTrailingZeros().toPlainString().replace('.', ',') + " m"; }
}
