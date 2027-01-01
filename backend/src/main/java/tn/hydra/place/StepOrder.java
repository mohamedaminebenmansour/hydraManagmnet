package tn.hydra.place;

import tn.hydra.guard.CompanyLists.Nature;
import tn.hydra.place.LineMath.Span;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** T265, T266, T272 (docs/modules/place/suite.md SQ1 to SQ7): what follows from « this step is done on these metres ». Pure: it reads the line, it writes nothing. */
final class StepOrder {

    private StepOrder() {}

    /** where: « de P6 à P9 », three at most, then how many more. */
    public record Missing(String step, BigDecimal metres, String where) {}

    /**
     * before: work that must have been done here and that nobody said: HYDRA proposes to write it too. tests, photos: what will not be seen any more once it is covered. hole: what this leaves behind.
     * rock (T400): what the site said is rock, that nobody measured, and that this step hides: it always asks a reason, and it never stops the work.
     * rule: OFF, WARN or REASON, only when tests or photos are missing.
     */
    public record Look(BigDecimal from, BigDecimal to, BigDecimal added, List<Missing> before, List<Missing> tests, List<Missing> photos, Lines.Hole hole, String rule, List<Missing> rock) {
        boolean covers() { return !tests.isEmpty() || !photos.isEmpty(); }
    }

    static Look look(Lines.Line line, Lines.Step step, Span span, String rule, List<Span> toMeasure) {
        List<Missing> before = new ArrayList<>(), tests = new ArrayList<>(), photos = new ArrayList<>();
        for (Lines.Step s : earlier(line, step)) {
            if (s.nature() == Nature.WORK) add(before, line, s.label(), LineMath.minus(span, all(s)));
            if (step.nature() != Nature.COVER || rule.equals("OFF")) continue;
            if (s.nature() == Nature.PROOF) add(tests, line, s.label(), LineMath.minus(span, all(s)));
        }
        if (step.nature() == Nature.COVER && !rule.equals("OFF")) {
            earlier(line, step).stream().filter(s -> s.nature() == Nature.WORK).reduce((a, b) -> b).ifPresent(s -> add(photos, line, s.label(), LineMath.minus(span, Lines.spans(s.parts(), Lines.Part::pictured))));
        }
        List<Missing> rock = new ArrayList<>();
        if (RockPieces.hides(line, step)) add(rock, line, "Rocher", toMeasure.stream().map(r -> new Span(Math.max(r.from(), span.from()), Math.min(r.to(), span.to()))).filter(r -> r.to() - r.from() >= 0.01).toList());
        boolean covers = !tests.isEmpty() || !photos.isEmpty();
        return new Look(LineMath.round(span.from()), LineMath.round(span.to()), LineMath.round(LineMath.added(all(step), List.of(span))), before, tests, photos, left(step, span), covers ? rule : null, rock);
    }

    /** The work before that is missing, step by step, as parts to write. A proof is never in it (SQ4). */
    static List<Lines.Step> deduced(Lines.Line line, Lines.Step step) { return earlier(line, step).stream().filter(s -> s.nature() == Nature.WORK).toList(); }

    static List<Span> all(Lines.Step s) { return Lines.spans(s.parts(), p -> true); }

    private static List<Lines.Step> earlier(Lines.Line line, Lines.Step step) { return line.steps().subList(0, line.steps().indexOf(step)); }

    /** The hole that this part opens: beside it, and not there before. */
    private static Lines.Hole left(Lines.Step step, Span span) {
        List<Span> with = new ArrayList<>(all(step));
        with.add(span);
        List<Span> was = LineMath.holes(all(step));
        return LineMath.holes(with).stream().filter(h -> Math.abs(h.to() - span.from()) < 0.01 || Math.abs(h.from() - span.to()) < 0.01).filter(h -> was.stream().noneMatch(o -> o.from() <= h.from() + 0.01 && o.to() >= h.to() - 0.01))
                .findFirst().map(h -> new Lines.Hole(LineMath.round(h.from()), LineMath.round(h.to()), LineMath.round(h.to() - h.from()), PlaceAccess.today(), null)).orElse(null);
    }

    private static void add(List<Missing> out, Lines.Line line, String step, List<Span> spans) {
        if (spans.isEmpty()) return;
        List<String> where = spans.stream().limit(3).map(s -> Lines.stretch(line.points(), s.from(), s.to())).toList();
        out.add(new Missing(step, LineMath.round(LineMath.length(spans)), String.join(", ", where) + (spans.size() > 3 ? " et " + (spans.size() - 3) + " autres" : "")));
    }
}
