package tn.hydra.market;

import org.springframework.stereotype.Component;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketQuery.Line;
import tn.hydra.quality.QualityTests;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T96 (PF4, PF5): what a décompte still lacks before it goes: tests, signed attachement. Facts only; the company's settings decide what happens (tn.hydra.guard). */
@Component
class BillingProofs {

    /** At most this many articles are named in one sentence. */
    private static final int NAMED = 3;

    private final QualityTests tests;
    private final SignedAttachment signed;
    private final MarketOpeningQuery openings;
    private final MarketQuery query;
    private final ControlRules rules;
    private final MarketClosing closing;

    BillingProofs(QualityTests tests, SignedAttachment signed, MarketOpeningQuery openings, MarketQuery query, ControlRules rules, MarketClosing closing) {
        this.closing = closing;
        this.rules = rules;
        this.tests = tests;
        this.signed = signed;
        this.openings = openings;
        this.query = query;
    }

    /** after: the cumul of each article once this décompte is issued. site: accepted on site until the end of the period, which is its last day. net: what the décompte asks. */
    List<Found> of(AppUser me, Header h, List<Line> lines, Map<String, BigDecimal> period, Map<String, BigDecimal> site, BigDecimal net, LocalDate end) {
        Map<String, BigDecimal> after = new HashMap<>();
        for (Line l : lines) after.put(l.key(), l.done().add(period.getOrDefault(l.key(), BigDecimal.ZERO)));
        List<Found> out = new ArrayList<>(tests(me, h, lines, period, after));
        out.addAll(over(me, lines, period, after));
        out.addAll(aboveSite(me, lines, period, after, site));
        out.addAll(afterAcceptance(me, h, lines, period, end));
        SignedAttachment.Paper paper = signed.ofDraft(me, h, after, lines);
        if (paper == null) {
            out.add(new Found(Control.ATTACHMENT_UNSIGNED, net, "L'attachement signé par le client n'est pas enregistré pour ce décompte."));
            return out;
        }
        if (!paper.differences().isEmpty()) {
            List<String> words = paper.differences().stream().limit(NAMED)
                    .map(d -> "« " + d.designation() + " » " + MarketWords.qty(d.billed()) + " au lieu de " + MarketWords.qty(d.signed()) + " " + d.unit()).toList();
            int more = paper.differences().size() - words.size();
            out.add(new Found(Control.SIGNED_DIFFERENT, null, "Le cumul n'est pas celui du papier signé : " + String.join(", ", words)
                    + (more > 0 ? " et " + more + (more > 1 ? " autres articles" : " autre article") : "") + "."));
        }
        if (!paper.ourName()) {
            out.add(new Found(Control.SIGNED_OTHER_NAME, net, "L'attachement est signé au nom de « " + paper.inNameOf() + " » : ce n'est ni votre raison sociale ni un de vos groupements."));
        }
        return out;
    }

    /** D249: far above the market is often one zero too many. A small excess is only said by the preview (W-05). */
    private List<Found> over(AppUser me, List<Line> lines, Map<String, BigDecimal> period, Map<String, BigDecimal> after) {
        BigDecimal most = BigDecimal.ONE.add(rules.limit(me.getOrgId(), Control.BILL_OVER).movePointLeft(2));
        return lines.stream().filter(l -> !l.gone() && period.getOrDefault(l.key(), BigDecimal.ZERO).signum() > 0 && after.get(l.key()).compareTo(l.quantity().multiply(most)) > 0)
                .map(l -> new Found(Control.BILL_OVER, Decompte.money(after.get(l.key()).subtract(l.quantity()).multiply(l.unitPrice())),
                        "« " + l.designation() + " » : cumul de " + MarketWords.qty(after.get(l.key())) + " " + l.unit() + " pour " + MarketWords.qty(l.quantity()) + " au marché."))
                .limit(NAMED).toList();
    }

    /** T200 (F5): 1 000 billed and 100 laid. An article the site never enters cannot be compared, and is not said here. */
    private List<Found> aboveSite(AppUser me, List<Line> lines, Map<String, BigDecimal> period, Map<String, BigDecimal> after, Map<String, BigDecimal> site) {
        BigDecimal most = BigDecimal.ONE.add(rules.limit(me.getOrgId(), Control.BILL_ABOVE_SITE).movePointLeft(2));
        return lines.stream().filter(l -> !l.gone() && period.getOrDefault(l.key(), BigDecimal.ZERO).signum() > 0 && site.get(l.key()) != null && after.get(l.key()).compareTo(site.get(l.key()).multiply(most)) > 0)
                .map(l -> new Found(Control.BILL_ABOVE_SITE, Decompte.money(after.get(l.key()).subtract(site.get(l.key())).multiply(l.unitPrice())),
                        "« " + l.designation() + " » : " + MarketWords.qty(after.get(l.key())) + " " + l.unit() + " au client, " + MarketWords.qty(site.get(l.key())) + " acceptés sur le chantier."))
                .limit(NAMED).toList();
    }

    /** T349: once accepted, the works are over. The last bill can still be right (late quantities, repairs asked by the client): the person says why. */
    private List<Found> afterAcceptance(AppUser me, Header h, List<Line> lines, Map<String, BigDecimal> period, LocalDate end) {
        LocalDate accepted = closing.provisionalOn(me.getOrgId(), h.id());
        if (accepted == null || !end.isAfter(accepted)) return List.of();
        List<Line> more = lines.stream().filter(l -> period.getOrDefault(l.key(), BigDecimal.ZERO).signum() > 0).toList();
        if (more.isEmpty()) return List.of();
        BigDecimal amount = more.stream().map(l -> period.get(l.key()).multiply(l.unitPrice())).reduce(BigDecimal.ZERO, BigDecimal::add);
        return List.of(new Found(Control.BILL_AFTER_ACCEPTANCE, Decompte.money(amount), "La réception provisoire est du " + MarketWords.day(accepted) + " et la période finit le " + MarketWords.day(end) + " : "
                + (more.size() == 1 ? "« " + more.getFirst().designation() + " » a encore des travaux." : more.size() + " articles ont encore des travaux.")));
    }

    /** Only the articles of this period: old work is not said again. What was billed before HYDRA (starting position) needs no report here. */
    private List<Found> tests(AppUser me, Header h, List<Line> lines, Map<String, BigDecimal> period, Map<String, BigDecimal> after) {
        MarketOpeningQuery.Opening start = openings.of(me, h.id());
        Map<String, BigDecimal> before = start == null ? Map.of() : query.quantities(start.id());
        Map<UUID, BigDecimal> toCover = new HashMap<>();
        Map<UUID, Line> named = new HashMap<>();
        for (Line l : lines) {
            BigDecimal ask = after.get(l.key()).subtract(before.getOrDefault(l.key(), BigDecimal.ZERO));
            if (period.getOrDefault(l.key(), BigDecimal.ZERO).signum() <= 0 || ask.signum() <= 0) continue;
            UUID article = UUID.fromString(l.key());
            toCover.put(article, ask);
            named.put(article, l);
        }
        return tests.missing(me.getOrgId(), h.projectId(), toCover).stream().map(m -> {
            Line l = named.get(m.articleId());
            BigDecimal ask = toCover.get(m.articleId());
            String has = m.covered().signum() == 0 ? "aucun PV conforme" : "PV conforme pour " + MarketWords.qty(m.covered()) + " sur " + MarketWords.qty(ask) + " " + l.unit();
            return new Found(Control.TEST_MISSING, Decompte.money(ask.subtract(m.covered()).multiply(l.unitPrice())),
                    "« " + l.designation() + " », essai « " + m.test() + " » : " + has + (m.refused() ? " (un essai n'est pas conforme)" : "") + ".");
        }).toList();
    }
}
