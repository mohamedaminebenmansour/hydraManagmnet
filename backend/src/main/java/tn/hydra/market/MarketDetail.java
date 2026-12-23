package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketQuery.DecompteRow;
import tn.hydra.market.MarketQuery.Line;
import tn.hydra.market.MarketQuery.Receipt;
import tn.hydra.tax.TaxRates;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T27 (spec §7, §8): everything the market page shows, in one answer, and the Excel of one décompte. Every figure is calculated here. */
@Service
public class MarketDetail {

    public record Rights(boolean write, boolean issue) {}

    /** draft: the quantities of the open draft (to edit it), null when there is none. site: the quantities accepted on site, by article (T40).
     * missing: what an invoice to this client would still need (T35 S1).
     * opening: the starting position (T55), null when none, with its cumul in openingLines; openingNotices: what to check about it; canOpen: this person may type it now (SD1).
     * life: where each bill is, what is left on it, the delay of the client (T88).
     * rates: the legal rates that changed since the start of the market, with their first day (T85). */
    public record Detail(Header market, Decompte.Account account, List<Line> lines, List<DecompteRow> decomptes, List<Receipt> receipts, Rights rights,
                         UUID draftId, List<DecompteService.Qty> draft, List<MarketChecks.Check> checks, Map<String, BigDecimal> site,
                         List<InvoiceMentions.Missing> missing, MarketOpeningQuery.Opening opening, List<DecompteService.Qty> openingLines,
                         List<String> openingNotices, boolean canOpen, MarketBills.Life life,
                         List<TaxRates.Change> rates) {}

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketQuery query;
    private final InvoiceMentions mentions;
    private final MarketOpeningQuery openings;
    private final MarketBills bills;
    private final TaxRates rates;

    public MarketDetail(JdbcTemplate jdbc, MarketAccess access, MarketQuery query, InvoiceMentions mentions, MarketOpeningQuery openings, MarketBills bills, TaxRates rates) {
        this.rates = rates;
        this.bills = bills;
        this.openings = openings;
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.mentions = mentions;
    }

    @Transactional(readOnly = true)
    public Detail read(AppUser me, UUID id) {
        Header h = access.header(me, id, MarketAccess.READ);
        List<DecompteRow> decomptes = query.decomptes(me, id);
        DecompteRow draft = decomptes.stream().filter(d -> "DRAFT".equals(d.status())).findFirst().orElse(null);
        List<DecompteService.Qty> draftLines = draft == null ? null : quantities(draft.id());
        boolean sees = access.sees(me, h.projectId(), MarketAccess.WRITE);
        List<Line> lines = query.lines(me, h);
        Decompte.Account account = query.account(me, h, lines);
        List<Receipt> receipts = query.receipts(me, h);
        MarketOpeningQuery.Opening opening = openings.of(me, id);
        boolean issues = access.sees(me, h.projectId(), MarketAccess.ISSUE) && access.has(me, MarketAccess.ISSUE);
        return new Detail(h, account, lines, decomptes, receipts, new Rights(sees && access.has(me, MarketAccess.WRITE), issues),
                draft == null ? null : draft.id(), draftLines, query.checks(me, h, lines, account), query.site(me, h),
                mentions.read(me.getOrgId(), h.partyId()), opening, opening == null ? List.of() : quantities(opening.id()),
                opening == null ? List.of() : openings.notices(me, h, opening, receipts),
                issues && decomptes.isEmpty(), bills.life(me, h), rates.of(me.getOrgId(), h.id()));
    }

    private List<DecompteService.Qty> quantities(UUID decompteId) {
        return query.quantities(decompteId).entrySet().stream().map(e -> new DecompteService.Qty(e.getKey(), e.getValue())).toList();
    }

    /** « Exporter le décompte »: the articles (previous, period, cumul) and the lines A–J, the same figures as the page. A draft is not exported. */
    @Transactional(readOnly = true)
    public byte[] excel(AppUser me, UUID decompteId) {
        Header h = access.headerOfDecompte(me, decompteId, MarketAccess.READ);
        List<DecompteRow> all = query.decomptes(me, h.id());
        DecompteRow d = all.stream().filter(x -> x.id().equals(decompteId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("MKT_DECOMPTE_NOT_FOUND", "Décompte introuvable."));
        if (d.figures() == null) throw new ResourceNotFoundException("MKT_DECOMPTE_NOT_ISSUED", "Un brouillon ne s'exporte pas : émettez-le d'abord.");
        if (d.opening()) {
            throw new ResourceNotFoundException("MKT_OPENING_NO_EXCEL", "La situation de départ ne s'exporte pas : le client a déjà le décompte n°" + d.number() + " sur papier.");
        }
        // MK11: the paper as it was that day: the bordereau version it was made with, and only the décomptes up to it. One row per price.
        List<MarketQuery.Billed> upTo = query.billed(me, h.id()).stream().filter(b -> b.issued() && b.number() <= d.number()).toList();
        Integer version = upTo.stream().filter(b -> b.number() == d.number()).map(MarketQuery.Billed::version).max(Integer::compare).orElse(null);
        Map<String, List<WorkDone.Part>> before = new HashMap<>();
        for (Line l : query.lines(me, h, version, upTo.stream().filter(b -> b.number() < d.number()).toList())) before.put(l.key(), l.parts());
        List<Object[]> rows = new ArrayList<>();
        for (Line l : query.lines(me, h, version, upTo)) {
            List<WorkDone.Part> was = before.getOrDefault(l.key(), List.of());
            List<BigDecimal> prices = new ArrayList<>(was.stream().map(WorkDone.Part::price).toList());
            l.parts().stream().map(WorkDone.Part::price).filter(p -> WorkDone.indexOf(was, p) < 0).forEach(prices::add);
            if (prices.isEmpty()) prices.add(l.unitPrice());
            for (BigDecimal price : prices) {
                BigDecimal b = WorkDone.at(was, price), after = WorkDone.at(l.parts(), price);
                rows.add(new Object[] {l.articleNo(), l.designation(), l.unit(), l.gone() ? null : l.quantity(), price, b, after.subtract(b), after,
                        Decompte.money(after.multiply(price))});
            }
        }
        Decompte.Figures f = d.figures();
        List<Object[]> sums = new ArrayList<>();
        String[][] names = {{"A", "Travaux cumulés HT"}, {"B", "Déjà décompté HT"}, {"C", "Travaux de la période HT"}, {"D", "TVA"},
                {"E", "TTC de la période"}, {"F", "Retenue de garantie"}, {"G", "Remboursement de l'avance"}, {"H", "Retenue à la source"},
                {"I", "Retenue de TVA"}, {"J", "Net à payer"}};
        BigDecimal[] values = {f.worksHt(), f.previousHt(), f.periodHt(), f.vat(), f.periodTtc(), f.retention(), f.advanceRepaid(), f.rs(), f.vatWithheld(), f.net()};
        for (int i = 0; i < names.length; i++) sums.add(new Object[] {names[i][0], names[i][1], values[i]});
        Map<String, ExcelTable.Table> sheets = new LinkedHashMap<>();
        sheets.put("Décompte n°" + d.number(), new ExcelTable.Table(new String[] {"N°", "Désignation", "Unité", "Quantité du marché", "Prix unitaire HT",
                "Cumul précédent", "Période", "Cumul", "Montant cumulé HT"}, rows));
        sheets.put("Calcul", new ExcelTable.Table(new String[] {"Ligne", "Libellé", "Montant"}, sums));
        return ExcelTable.write(sheets);
    }

    /** The file name of a décompte: market reference and number, no accents or spaces. */
    String fileName(AppUser me, UUID decompteId) {
        Header h = access.headerOfDecompte(me, decompteId, MarketAccess.READ);
        Integer n = jdbc.queryForObject("select number from mkt_decompte where id = ?", Integer.class, decompteId);
        String ref = MarketQuery.plain(h.reference()).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        return "decompte-" + (ref.isEmpty() ? "marche" : ref) + "-n" + n + ".xlsx";
    }
}
