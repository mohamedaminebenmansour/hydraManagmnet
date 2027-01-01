package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.DraftPaper;
import tn.hydra.common.DraftPaper.Missing;
import tn.hydra.common.DraftPaper.Paper;
import tn.hydra.guard.Control;
import tn.hydra.market.DecompteService.DecompteRequest;
import tn.hydra.market.DecompteService.Preview;
import tn.hydra.market.DecompteService.PreviewLine;
import tn.hydra.market.DecompteService.Qty;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketQuery.DecompteRow;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** T380 (docs/modules/market/papiers-du-mois.md PM2 to PM8): the décompte of the month from what the chantier accepted. It writes a draft, never more. */
@Component
public class MarketDraft {

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketQuery query;
    private final DecompteService bills;

    public MarketDraft(JdbcTemplate jdbc, MarketAccess access, MarketQuery query, DecompteService bills) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.bills = bills;
    }

    /** The markets of this chantier that this person may write. */
    public List<UUID> mine(AppUser me, UUID site) {
        if (!access.has(me, MarketAccess.WRITE)) return List.of();
        return access.headers(me, MarketAccess.WRITE).stream().filter(h -> h.projectId().equals(site)).map(Header::id).toList();
    }

    @Transactional(readOnly = true)
    public DraftPaper of(AppUser me, UUID market, LocalDate end) {
        Header h = access.header(me, market, MarketAccess.WRITE);
        List<DecompteRow> all = query.decomptes(me, h.id());
        Paper last = all.stream().filter(d -> "ISSUED".equals(d.status())).reduce((a, b) -> b).map(MarketDraft::paper).orElse(null), draft = all.stream().filter(d -> "DRAFT".equals(d.status())).findFirst().map(MarketDraft::paper).orElse(null);
        List<PreviewLine> site = bills.preview(me, h, List.of(), end).lines();
        Map<String, BigDecimal> written = draft == null ? Map.of() : query.quantities(draft.id());
        List<Qty> typed = draft == null ? take(site) : written.entrySet().stream().map(e -> new Qty(e.getKey(), e.getValue())).toList();
        Preview p = bills.preview(me, h, typed, draft == null ? end : draft.end());
        List<Missing> missing = new ArrayList<>();
        if (!typed.isEmpty()) p.points().forEach(x -> missing.add(new Missing(x.text(), x.mode() == Control.Mode.BLOCK)));
        if (!typed.isEmpty()) p.warnings().forEach(w -> missing.add(new Missing(w, false)));
        p.rock().forEach(w -> missing.add(new Missing(w, false)));
        for (PreviewLine l : site) {
            if (draft != null) gap(l, written.getOrDefault(l.key(), BigDecimal.ZERO), missing);
            if (l.toTake() == null && l.onSite() != null && l.onSite().compareTo(l.before()) < 0) {
                missing.add(new Missing("« " + l.designation() + " » : " + MarketWords.qty(l.before()) + " " + l.unit() + " déjà au client, " + MarketWords.qty(l.onSite()) + " " + l.unit() + " acceptés sur le chantier. Vérifiez : rien n'est repris tout seul.", false));
            }
        }
        outside(me, h, site, end, missing);
        List<DraftPaper.Line> lines = p.lines().stream().filter(l -> l.period().signum() != 0).map(l -> new DraftPaper.Line(label(l), l.unit(), l.before(), l.period(), l.after(), l.unitPrice(), l.periodAmount())).toList();
        return new DraftPaper(h.id(), true, h.partyName(), h.reference(), "HT", DraftPaper.state(last, draft, end, !lines.isEmpty()), last, draft, lines, p.figures().periodHt(), missing, null);
    }

    private static List<Qty> take(List<PreviewLine> site) { return site.stream().filter(l -> l.toTake() != null).map(l -> new Qty(l.key(), l.toTake())).toList(); }

    private static void gap(PreviewLine l, BigDecimal written, List<Missing> missing) {
        BigDecimal more = (l.toTake() == null ? BigDecimal.ZERO : l.toTake()).subtract(written);
        if (l.onSite() != null && more.signum() != 0) missing.add(new Missing("« " + l.designation() + " » : le chantier a " + MarketWords.qty(more.abs()) + " " + l.unit() + (more.signum() > 0 ? " de plus" : " de moins") + " que ce brouillon.", false));
    }

    /** Accepted on the chantier, in no line of the market: nobody will be paid for it as long as nobody writes it in the market. */
    private void outside(AppUser me, Header h, List<PreviewLine> site, LocalDate end, List<Missing> missing) {
        java.util.Set<String> known = site.stream().map(PreviewLine::key).collect(Collectors.toSet());
        List<String> names = query.site(me, h, end).keySet().stream().filter(k -> !known.contains(k)).sorted().flatMap(k -> jdbc.queryForList(
                "select max(article_label) from site_work_done where org_id = ? and project_id = ? and article_key = ?", String.class, me.getOrgId(), h.projectId(), k).stream()).filter(java.util.Objects::nonNull).toList();
        if (!names.isEmpty()) missing.add(new Missing("Accepté sur le chantier, dans aucune ligne du marché : " + String.join(", ", names) + ".", false));
    }

    private static String label(PreviewLine l) { return l.articleNo() == null || l.articleNo().isBlank() ? l.designation() : l.articleNo() + " — " + l.designation(); }

    private static Paper paper(DecompteRow d) { return new Paper(d.id(), d.number(), d.periodEnd()); }

    /** PM5: a draft, checked as if a person had typed it. */
    @Transactional
    public UUID prepare(AppUser me, UUID market, LocalDate end) {
        List<Qty> lines = take(bills.preview(me, access.header(me, market, MarketAccess.WRITE), List.of(), end).lines());
        if (lines.isEmpty()) throw new BusinessRuleException("NOTHING_NEW", "Rien de nouveau sur le chantier depuis le dernier décompte.");
        return bills.open(me, market, new DecompteRequest(end, null, null, lines, null));
    }
}
