package tn.hydra.place;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/** T402 (docs/modules/line/cout-du-rocher.md): from the stretches said to the days of rock, of earth and of both. No database, no amount. Null = not said, and never 0. */
final class RockCostMath {

    /** ROCK: every metre of the day is rock. EARTH: every metre is earth. MIXED: both. UNSAID: a part of the ground is not said, and no rock with earth. NO_METRES: the machines dug, no metre was said. */
    static final String ROCK = "ROCK", EARTH = "EARTH", MIXED = "MIXED", UNSAID = "UNSAID", NO_METRES = "NO_METRES";
    static final Map<String, String> WORDS = Map.of(ROCK, "Rocher", EARTH, "Terre", MIXED, "Rocher et terre", UNSAID, "Terrain pas dit", NO_METRES, "Aucun mètre dit");

    /** A trench said open. day null: nobody said on which day. */
    record Claim(double from, double to, LocalDate day) {}

    /** kind: ROCK, EARTH, or null = not said. */
    record Bit(LocalDate day, String kind, double from, double to) {}

    public record Dug(String line, String where, String kind, BigDecimal metres) {}

    /** hours: of all the machines of this line. fuel null = not said. counted: for the trench as far as HYDRA knows. trench: the sheet names the article of the trench. */
    public record Machine(String name, BigDecimal count, BigDecimal hours, BigDecimal fuel, String idle, String article, boolean counted, boolean trench) {}

    /** hours and fuel null = not said. noFuel: machines that worked and whose fuel was not said. sheet: the sheet of the day exists. */
    public record Day(LocalDate day, String kind, BigDecimal rock, BigDecimal earth, BigDecimal unsaid, BigDecimal hours, BigDecimal fuel, int noFuel, boolean sheet, List<Dug> dug, List<Machine> machines) {}

    /**
     * The days of one kind. hoursDays, fuelDays: on how many of them it was said (the fuel: of every machine). perDay: metres for one day. hoursPerMetre, litresPerMetre: only the days where both were said. Null = not said.
     */
    public record Side(String kind, int days, BigDecimal metres, BigDecimal perDay, BigDecimal hours, int hoursDays, BigDecimal hoursPerMetre, BigDecimal fuel, int fuelDays, BigDecimal litresPerMetre) {}

    private RockCostMath() {}

    /** Each metre once, on the first day that said it open, with the last word on its ground. Side by side metres of the same day and ground are one piece. */
    static List<Bit> bits(List<Claim> claims, List<Grounds.Ground> grounds) {
        TreeSet<Double> cuts = new TreeSet<>();
        claims.forEach(c -> { cuts.add(c.from()); cuts.add(c.to()); });
        grounds.forEach(g -> { cuts.add(g.from().doubleValue()); cuts.add(g.to().doubleValue()); });
        List<Bit> out = new ArrayList<>();
        Double before = null;
        for (Double at : cuts) {
            if (before != null) {
                double a = before, b = at, mid = (a + b) / 2;
                List<Claim> here = claims.stream().filter(c -> c.from() <= mid && c.to() >= mid).toList();
                if (!here.isEmpty()) {
                    LocalDate day = here.stream().map(Claim::day).filter(Objects::nonNull).min(LocalDate::compareTo).orElse(null);
                    String kind = has(grounds, Grounds.ROCK, mid) ? Grounds.ROCK : has(grounds, Grounds.EARTH, mid) ? Grounds.EARTH : null;
                    Bit last = out.isEmpty() ? null : out.getLast();
                    if (last != null && last.to() == a && Objects.equals(last.day(), day) && Objects.equals(last.kind(), kind)) out.set(out.size() - 1, new Bit(day, kind, last.from(), b));
                    else out.add(new Bit(day, kind, a, b));
                }
            }
            before = at;
        }
        return out;
    }

    private static boolean has(List<Grounds.Ground> all, String kind, double at) { return all.stream().anyMatch(g -> g.kind().equals(kind) && g.from().doubleValue() <= at && g.to().doubleValue() >= at); }

    /** machines null: no sheet that day. */
    static Day day(LocalDate day, List<Dug> dug, List<Machine> machines) {
        BigDecimal rock = metres(dug, Grounds.ROCK), earth = metres(dug, Grounds.EARTH), unsaid = metres(dug, null);
        String kind = dug.isEmpty() ? NO_METRES : rock.signum() > 0 && earth.signum() > 0 ? MIXED : unsaid.signum() > 0 ? UNSAID : rock.signum() > 0 ? ROCK : EARTH;
        List<Machine> its = machines == null ? List.of() : machines, counted = its.stream().filter(Machine::counted).toList();
        List<BigDecimal> fuel = counted.stream().map(Machine::fuel).filter(Objects::nonNull).toList();
        return new Day(day, kind, rock, earth, unsaid, counted.isEmpty() ? null : sum(counted.stream().map(Machine::hours).toList()), fuel.isEmpty() ? null : sum(fuel),
                (int) counted.stream().filter(m -> m.fuel() == null && m.hours().signum() > 0).count(), machines != null, dug, its);
    }

    private static BigDecimal metres(List<Dug> dug, String kind) { return sum(dug.stream().filter(d -> Objects.equals(d.kind(), kind)).map(Dug::metres).toList()); }

    static List<Side> sides(List<Day> days) { return List.of(side(ROCK, days), side(EARTH, days), side(MIXED, days), side(UNSAID, days), side(NO_METRES, days)); }

    private static Side side(String kind, List<Day> all) {
        List<Day> days = all.stream().filter(d -> d.kind().equals(kind)).toList(), hours = days.stream().filter(d -> d.hours() != null).toList(), fuel = days.stream().filter(d -> d.fuel() != null && d.noFuel() == 0).toList();
        List<BigDecimal> litres = days.stream().map(Day::fuel).filter(Objects::nonNull).toList();
        BigDecimal metres = metres(days);
        return new Side(kind, days.size(), metres, per(metres, BigDecimal.valueOf(days.size())), hours.isEmpty() ? null : sum(hours.stream().map(Day::hours).toList()), hours.size(), per(sum(hours.stream().map(Day::hours).toList()), metres(hours)),
                litres.isEmpty() ? null : sum(litres), fuel.size(), per(sum(fuel.stream().map(Day::fuel).toList()), metres(fuel)));
    }

    private static BigDecimal metres(List<Day> days) { return sum(days.stream().map(d -> d.rock().add(d.earth()).add(d.unsaid())).toList()); }

    private static BigDecimal per(BigDecimal part, BigDecimal of) { return of.signum() == 0 ? null : part.divide(of, 2, RoundingMode.HALF_UP); }

    private static BigDecimal sum(List<BigDecimal> all) { return all.stream().reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add); }
}
