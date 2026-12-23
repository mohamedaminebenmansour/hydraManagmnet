package tn.hydra.cash.forecast;

import tn.hydra.cash.forecast.ForecastQuery.Line;
import tn.hydra.cash.forecast.ForecastQuery.Plan;
import tn.hydra.common.BusinessRuleException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** PV11 « essayer une autre date » (docs/modules/cash/prevision-13-semaines.md): what the 13 weeks become if some lines move. Pure: no database, nothing kept. */
public final class ForecastTrial {

    /** key: the line of the real forecast; week: 1 to 13. */
    public record Move(String key, Integer week) {}

    public record Trial(List<String> sentence, Plan plan) {}

    private static final int MAX_MOVES = 200;

    private ForecastTrial() {}

    static Plan apply(Plan real, List<Move> moves) {
        if (moves == null || moves.size() > MAX_MOVES) throw new BusinessRuleException("FORECAST_TRY_INVALID", "Cet essai contient trop de dates. Revenez à la prévision, puis recommencez.");
        Map<String, Integer> weeks = new HashMap<>();
        for (Move m : moves) {
            if (m == null || m.key() == null || m.week() == null || m.week() < 1 || m.week() > ForecastQuery.WEEKS) {
                throw new BusinessRuleException("FORECAST_TRY_INVALID", "Choisissez une des 13 semaines.");
            }
            Line line = real.lines().stream().filter(l -> l.key().equals(m.key())).findFirst().orElseThrow(() -> new BusinessRuleException("FORECAST_TRY_GONE",
                    "Une ligne de cet essai a changé entre-temps. Rechargez la page, puis recommencez."));
            if (!line.movable()) throw new BusinessRuleException("FORECAST_TRY_FIXED", "La date de « " + line.label() + " » est fixe : impossible de l'essayer ailleurs.");
            weeks.put(m.key(), m.week());
        }
        return ForecastQuery.assemble(real, real.lines().stream().map(l -> moved(l, weeks.get(l.key()), real.today())).toList());
    }

    /** The Monday of the chosen week, or today in week 1. A line put back in its own week is the real one. */
    private static Line moved(Line l, Integer week, LocalDate today) {
        if (week == null || week == l.week()) return l;
        LocalDate date = week == 1 ? today : today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(week - 1L);
        return new Line(date, week, l.source(), l.label(), l.who(), l.in(), l.out(), false, l.assumed(), l.noAmount(), l.refId(), l.key(), true, l.date(), l.rule());
    }
}
