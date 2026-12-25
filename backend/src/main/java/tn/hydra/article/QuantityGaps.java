package tn.hydra.article;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

/** T158 (docs/modules/project/quantites.md TQ3 to TQ8): the gaps of one article, in words. It reads nothing: figures in, sentences out. */
final class QuantityGaps {

    /** open: what the button opens, DECOMPTE, ATTACHEMENT or CONTRAT, on target; null = nothing to press for this person. */
    record Gap(String kind, String tone, BigDecimal quantity, String text, String open, UUID target) {}

    /** One contract on this article. quantity null = it cannot be compared (TQ5). seen: accepted on site as his work, null = nobody said so. draft: in his open attachement. */
    record Part(UUID contract, String party, BigDecimal quantity, BigDecimal seen, BigDecimal draft, boolean write) {}

    /** due, billed, site: null = not to be seen, or not comparable. site: accepted, starting position included. market: null = no décompte to open. draft: in the open décompte. */
    record Facts(String unit, BigDecimal planned, BigDecimal site, List<Part> parts, BigDecimal billed, BigDecimal draft, UUID market, boolean bills) {}

    private QuantityGaps() {}

    static List<Gap> of(Facts f) {
        List<Gap> out = new ArrayList<>();
        String unit = f.unit() == null || f.unit().isBlank() ? "" : " " + f.unit().toLowerCase(Locale.ROOT);
        List<Part> known = f.parts().stream().filter(p -> p.quantity() != null).toList();
        boolean allKnown = known.size() == f.parts().size();
        BigDecimal due = known.stream().map(Part::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        String decompte = f.bills() && f.market() != null ? "DECOMPTE" : null;
        String waiting = f.draft() == null || f.draft().signum() == 0 ? "" : " (" + n(f.draft()) + unit + " dans le brouillon du décompte)";

        if (f.billed() != null && due.compareTo(f.billed()) > 0) {
            BigDecimal gap = due.subtract(f.billed());
            boolean alone = known.stream().anyMatch(p -> p.quantity().compareTo(f.billed()) > 0);
            String who = known.stream().filter(p -> p.quantity().signum() > 0).map(Part::party).distinct().collect(Collectors.joining(" et "));
            out.add(alone || known.size() == 1
                    ? new Gap("DUE_NOT_BILLED", "bad", gap, "Dû à " + who + ", pas facturé au client : " + n(gap) + unit + waiting + ".", decompte, f.market())
                    : new Gap("DUE_SHARED", "wait", gap, who + " : " + n(due) + unit + " dus en tout, " + n(f.billed()) + unit + " facturés. Se partagent-ils le travail, ou font-ils deux travaux différents ?", decompte, f.market()));
        }
        if (f.billed() != null && f.site() != null && f.site().compareTo(f.billed()) > 0) {
            BigDecimal gap = f.site().subtract(f.billed());
            out.add(new Gap("DONE_NOT_BILLED", "wait", gap, "Fait et accepté, pas facturé au client : " + n(gap) + unit + waiting + ".", decompte, f.market()));
        }
        for (Part p : known) {
            if (p.seen() == null || p.seen().compareTo(p.quantity()) <= 0) continue;
            BigDecimal gap = p.seen().subtract(p.quantity());
            String draft = p.draft() == null || p.draft().signum() == 0 ? "" : " (" + n(p.draft()) + unit + " dans son brouillon)";
            out.add(new Gap("HIS_NOT_DUE", "wait", gap, "Fait par " + p.party() + ", pas dans son attachement : " + n(gap) + unit + draft + ".", p.write() ? "ATTACHEMENT" : null, p.contract()));
        }
        if (f.site() != null) {
            for (Part p : known) {
                if (p.quantity().compareTo(f.site()) <= 0) continue;
                BigDecimal gap = p.quantity().subtract(f.site());
                out.add(new Gap("DUE_NOT_SEEN", "bad", gap, "Dans l'attachement de " + p.party() + ", pas accepté sur le chantier : " + n(gap) + unit + ".", "CONTRAT", p.contract()));
            }
            if (f.billed() != null && f.billed().compareTo(f.site()) > 0 && !lumpSum(f.unit())) {
                BigDecimal gap = f.billed().subtract(f.site());
                out.add(new Gap("BILLED_NOT_SEEN", "wait", gap, "Facturé au client, pas accepté sur le chantier : " + n(gap) + unit + ".", null, null));
            }
        }
        BigDecimal most = max(f.site(), f.billed());
        if (f.planned() != null && most != null && most.compareTo(f.planned()) > 0) {
            BigDecimal gap = most.subtract(f.planned());
            out.add(new Gap("OVER", "wait", gap, "Au-dessus du bordereau : " + n(gap) + unit + ".", null, null));
        }
        if (!allKnown) {
            String who = f.parts().stream().filter(p -> p.quantity() == null).map(Part::party).distinct().collect(Collectors.joining(" et "));
            out.add(new Gap("NOT_COMPARED", "info", null, "Contrat de " + who + " : plusieurs lignes sur cet article, ou une autre unité. HYDRA ne compare pas sa quantité.", "CONTRAT",
                    f.parts().stream().filter(p -> p.quantity() == null).findFirst().orElseThrow().contract()));
        }
        return out;
    }

    /** TQ8: a lump sum is not counted on site. */
    private static boolean lumpSum(String unit) {
        String u = unit == null ? "" : unit.trim().toLowerCase(Locale.ROOT);
        return u.startsWith("forf") || java.util.Set.of("ff", "fft", "ens", "ensemble").contains(u);
    }

    private static BigDecimal max(BigDecimal a, BigDecimal b) { return a == null ? b : b == null ? a : a.max(b); }

    static String n(BigDecimal v) {
        NumberFormat f = NumberFormat.getInstance(Locale.FRANCE);
        f.setMaximumFractionDigits(3);
        return f.format(v);
    }
}
