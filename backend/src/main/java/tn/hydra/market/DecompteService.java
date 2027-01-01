package tn.hydra.market;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketQuery.DecompteRow;
import tn.hydra.market.MarketQuery.Line;
import tn.hydra.tax.TaxRates;
import tn.hydra.place.RockDue;
import tn.hydra.proof.PaperProofs;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T27 (spec MK1, MK4, MK5): the décompte of a period. The quantity of the period is typed per article; the cumul and the figures A–J are calculated
 * here and shown before saving (DS-06). Issuing freezes the figures; the database refuses any later change (V91).
 */
@Service
public class DecompteService {

    public record Qty(String key, BigDecimal quantity) {}

    public record DecompteRequest(LocalDate periodEnd, String clientRef, String note, List<Qty> lines, Integer version) {}

    /** One line of the preview; over = cumul above the market quantity (W-05). */
    /** onSite: the cumul accepted on site until the end of the period, null when the site said nothing (T114). proofs, proved: the entries of the site that this bill would hold, and their quantity (T286). toTake: what this bill takes of the site (T380), null = nothing. */
    public record PreviewLine(String key, String articleNo, String designation, String unit, BigDecimal unitPrice, BigDecimal marketQuantity,
                              BigDecimal before, BigDecimal period, BigDecimal after, BigDecimal periodAmount, BigDecimal afterAmount, boolean over,
                              boolean gone, BigDecimal onSite, int proofs, BigDecimal proved, BigDecimal toTake) {}

    /** points: what is not proved yet, with what the company does about it (T96). changes: what was corrected under the bills already issued (T287). */
    public record Preview(List<PreviewLine> lines, Decompte.Figures figures, List<String> warnings, List<String> errors, List<ControlGate.Point> points, List<String> changes, List<String> rock) {}

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketQuery query;
    private final EventLogService audit;
    private final TaxRates rates;
    private final BillingProofs proofs;
    private final ControlGate gate;
    private final PaperProofs papers;

    private final RockDue rocks;

    public DecompteService(JdbcTemplate jdbc, MarketAccess access, MarketQuery query, EventLogService audit, TaxRates rates, BillingProofs proofs, ControlGate gate, PaperProofs papers, RockDue rocks) {
        this.rocks = rocks;
        this.papers = papers;
        this.proofs = proofs;
        this.gate = gate;
        this.rates = rates;
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Preview preview(AppUser me, UUID marketId, List<Qty> typed, LocalDate end) {
        return preview(me, access.header(me, marketId, MarketAccess.WRITE), typed, end == null ? LocalDate.now(MarketAccess.TUNIS) : end);
    }

    /** « Before » is the cumul of the issued décomptes: the quantities of a draft are replaced, never added. end: the last day of the period, whose rates count (TX5). */
    Preview preview(AppUser me, Header h, List<Qty> typed, LocalDate end) {
        Map<String, BigDecimal> period = new HashMap<>();
        for (Qty q : typed == null ? List.<Qty>of() : typed) {
            if (q.key() == null || q.quantity() == null) continue;
            if (q.quantity().abs().compareTo(MAX) >= 0 || q.quantity().stripTrailingZeros().scale() > 4) {
                throw new BadRequestException("MKT_QTY_INVALID", "Une quantité a plus de quatre décimales ou est trop grande.");
            }
            period.merge(q.key(), q.quantity(), BigDecimal::add);
        }
        List<Line> lines = query.lines(me, h);
        for (String key : period.keySet()) {
            if (lines.stream().noneMatch(l -> l.key().equals(key))) throw new BadRequestException("MKT_LINE_UNKNOWN", "Article inconnu : rechargez la page.");
        }
        List<PreviewLine> out = new ArrayList<>();
        List<Decompte.Work> works = new ArrayList<>();
        List<MarketChecks.Cumul> moved = new ArrayList<>();     // T40: only the articles of this period are said again here
        List<Line> touched = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Map<String, BigDecimal> onSite = query.site(me, h, end);
        RockDue.Due rock = query.rock(me, h, end);
        List<PaperProofs.Item> behind = papers.next(me, owner(h), wanted(lines), end);
        for (Line l : lines) {
            List<PaperProofs.Item> his = behind.stream().filter(i -> l.key().equals(i.line().key())).toList();
            BigDecimal p = period.getOrDefault(l.key(), BigDecimal.ZERO), after = l.done().add(p);
            List<WorkDone.Part> parts = WorkDone.add(l.parts(), l.bordereauLineId(), l.unitPrice(), p);   // MK11: old work keeps its price
            BigDecimal afterAmount = WorkDone.amount(parts);
            boolean over = after.compareTo(l.quantity()) > 0;
            if (after.signum() < 0) errors.add("Le cumul de « " + l.designation() + " » deviendrait négatif (" + MarketWords.qty(after) + "). Corrigez la quantité de la période.");
            if (p.signum() != 0 || l.gone()) touched.add(l);
            if (p.signum() > 0 && !l.gone()) moved.add(new MarketChecks.Cumul(l.key(), l.designation(), l.unit(), l.quantity(), after));
            out.add(new PreviewLine(l.key(), l.articleNo(), l.designation(), l.unit(), l.unitPrice(), l.quantity(), l.done(), p, after,
                    afterAmount.subtract(l.doneAmount()), afterAmount, over, l.gone(), onSite.get(l.key()),
                    his.size(), his.stream().map(PaperProofs.Item::quantity).reduce(BigDecimal.ZERO, BigDecimal::add), l.gone() ? null : RockDue.take(rock, l.key(), onSite.get(l.key()), l.done())));
            parts.forEach(x -> works.add(new Decompte.Work(x.quantity(), x.price())));
        }
        if (period.values().stream().allMatch(v -> v.signum() == 0)) errors.add("Saisissez au moins une quantité.");
        List<DecompteRow> issued = query.decomptes(me, h.id()).stream().filter(d -> d.figures() != null).toList();
        BigDecimal previous = issued.isEmpty() ? BigDecimal.ZERO : issued.get(issued.size() - 1).figures().worksHt();
        BigDecimal repaid = issued.stream().map(d -> d.figures().advanceRepaid()).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<TaxRates.Change> changes = rates.of(me.getOrgId(), h.id());
        Decompte.Figures figures = Decompte.of(h.terms(changes, end), works, previous, repaid);
        BigDecimal market = lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<ControlGate.Point> points = gate.points(me.getOrgId(), proofs.of(me, h, lines, period, onSite, figures.net(), end));
        List<String> warnings = new ArrayList<>();
        for (MarketChecks.Check c : MarketChecks.with(moved.isEmpty() ? List.of() : MarketChecks.of(moved, query.site(me, h), market, figures.worksHt()), MarketChecks.versions(touched))) {
            warnings.addAll("SITE".equals(c.code()) ? ControlGate.withoutSaid(List.of(c.text()), points, Control.BILL_ABOVE_SITE) : List.of(c.text()));
        }
        warnings.addAll(rateWarnings(h, changes, issued, end, period.values().stream().anyMatch(v -> v.signum() < 0)));
        return new Preview(out, figures, warnings, errors, points, PaperProofs.changes(PaperProofs.Side.CLIENT, behind), rock.notes());
    }

    private static PaperProofs.Owner owner(Header h) { return new PaperProofs.Owner(PaperProofs.Side.CLIENT, h.id(), h.projectId()); }

    /** The site and the market name the work by the article (MK9), whatever the unit written. */
    private static List<PaperProofs.Wanted> wanted(List<Line> lines) {
        return lines.stream().map(l -> new PaperProofs.Wanted(null, l.key(), l.designation(), l.unit(), u -> true)).toList();
    }

    /** TX5: a rate that starts inside the period, and works taken back that were billed at another rate. */
    private static List<String> rateWarnings(Header h, List<TaxRates.Change> changes, List<DecompteRow> issued, LocalDate end, boolean takesBack) {
        LocalDate before = issued.isEmpty() ? h.signedOn() : issued.getLast().periodEnd();
        List<String> out = new ArrayList<>();
        for (LocalDate from : changes.stream().map(TaxRates.Change::from).distinct().toList()) {
            if (from.isAfter(end) || h.terms(changes, from.minusDays(1)).equals(h.terms(changes, from))) continue;
            if (before == null || from.isAfter(before.plusDays(1))) {
                out.add("Un taux change le " + MarketWords.day(from) + ", pendant cette période : faites un décompte jusqu'au " + MarketWords.day(from.minusDays(1))
                        + ", puis un autre pour la suite. Sinon tout est calculé au nouveau taux.");
            } else if (takesBack) {
                out.add("Ce décompte reprend des travaux, et un taux a changé le " + MarketWords.day(from) + " : la reprise est calculée au nouveau taux. Vérifiez avec votre comptable.");
            }
        }
        return out;
    }

    @Transactional
    public UUID open(AppUser me, UUID marketId, DecompteRequest r) {
        Header h = access.header(me, marketId, MarketAccess.WRITE);
        jdbc.queryForObject("select id from mkt_market where id = ? for update", UUID.class, marketId);
        check(me, h, r);
        Integer next = jdbc.queryForObject("select coalesce(max(number), 0) + 1 from mkt_decompte where market_id = ? and archived_at is null",
                Integer.class, marketId);
        UUID id;
        try {
            id = jdbc.queryForObject("""
                    insert into mkt_decompte (org_id, market_id, number, client_ref, period_end, note, created_by) values (?, ?, ?, ?, ?, ?, ?) returning id
                    """, UUID.class, me.getOrgId(), marketId, next, ref(r.clientRef()), Date.valueOf(r.periodEnd()), MarketService.note(r.note()), me.getId());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("MKT_DRAFT_EXISTS", "Un décompte est déjà en brouillon pour ce marché : terminez-le ou abandonnez-le.");
        }
        writeLines(me, h, id, r.lines());
        audit.log("MARKET_DECOMPTE_OPENED", "mkt_decompte", id, "{\"number\":" + next + "}");
        return id;
    }

    @Transactional
    public void change(AppUser me, UUID id, DecompteRequest r) {
        Header h = access.headerOfDecompte(me, id, MarketAccess.WRITE);
        draft(me, id, r == null ? null : r.version());
        check(me, h, r);
        jdbc.update("update mkt_decompte set period_end = ?, client_ref = ?, note = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ?",
                Date.valueOf(r.periodEnd()), ref(r.clientRef()), MarketService.note(r.note()), me.getId(), id);
        writeLines(me, h, id, r.lines());
        audit.log("MARKET_DECOMPTE_CHANGED", "mkt_decompte", id, "{}");
    }

    /** MK5: issued = frozen. Calculated again here on the stored quantities, then the figures A–J are written once. reason: asked by a control of the company (CT3). Returns the warnings, said once. */
    @Transactional
    public List<String> issue(AppUser me, UUID id, Integer version, String reason) {
        Header h = access.headerOfDecompte(me, id, MarketAccess.ISSUE);
        jdbc.queryForObject("select id from mkt_market where id = ? for update", UUID.class, h.id());
        draft(me, id, version);
        List<Qty> stored = query.quantities(id).entrySet().stream().map(e -> new Qty(e.getKey(), e.getValue())).toList();
        LocalDate end = jdbc.queryForObject("select period_end from mkt_decompte where id = ?", LocalDate.class, id);
        Preview p = preview(me, h, stored, end);
        if (!p.errors().isEmpty()) throw new BusinessRuleException("MKT_DECOMPTE_INVALID", String.join(" ", p.errors()));
        dateAfterLast(h.id(), end);
        Decompte.Figures f = p.figures();
        gate.pass(me, "mkt_decompte", id, h.projectId(), proofs.of(me, h, query.lines(me, h), query.quantities(id), query.site(me, h, end), f.net(), end), reason);
        // MK11: the bordereau may have changed since the draft; the lines point to the prices just used, before they are frozen.
        writeLines(me, h, id, stored);
        fixRock(me, h, id, stored, end);
        papers.fix(me, owner(h), id, papers.next(me, owner(h), wanted(query.lines(me, h)), end));
        jdbc.update("""
                update mkt_decompte set status = 'ISSUED', works_ht = ?, previous_ht = ?, period_ht = ?, vat = ?, retention = ?, advance_repaid = ?, rs = ?,
                       vat_withheld = ?, net = ?, issued_by = ?, issued_at = now(), proofs_at = now(), version = version + 1, updated_by = ?, updated_at = now()
                 where id = ?
                """, f.worksHt(), f.previousHt(), f.periodHt(), f.vat(), f.retention(), f.advanceRepaid(), f.rs(), f.vatWithheld(), f.net(), me.getId(),
                me.getId(), id);
        audit.log("MARKET_DECOMPTE_ISSUED", "mkt_decompte", id, "{\"net\":\"" + f.net().toPlainString() + "\"}");
        return p.warnings();
    }

    /** RP5: the answers of the client behind this bill no longer change. */
    private void fixRock(AppUser me, Header h, UUID id, List<Qty> billed, LocalDate end) {
        RockDue.Due due = query.rock(me, h, end);
        if (due.price() != null) rocks.fix(me.getOrgId(), RockDue.Side.CLIENT, id, due, moves(billed, due.price().article()), moves(billed, due.price().dig()));
    }

    private static boolean moves(List<Qty> billed, UUID article) { return article != null && billed.stream().anyMatch(q -> q.key().equals(article.toString()) && q.quantity().signum() != 0); }

    /** D249: issued by mistake and still in the office. The bill is archived with its figures and its reason, and a draft with the same quantities takes its number. The guard
     *  hydra_mkt_guard refuses once the client has it, once money or a certificate points to it, or when another bill follows. */
    @Transactional
    public UUID takeBack(AppUser me, UUID id, Integer version, String reason) {
        Header h = access.headerOfDecompte(me, id, MarketAccess.ISSUE);
        jdbc.queryForObject("select id from mkt_market where id = ? for update", UUID.class, h.id());
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 300) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi ce décompte est annulé (3 à 300 caractères).");
        Map<String, Object> row = jdbc.queryForMap("select status, version, opening, archived_at from mkt_decompte where id = ? and org_id = ?", id, me.getOrgId());
        if (!"ISSUED".equals(row.get("status")) || Boolean.TRUE.equals(row.get("opening"))) throw new BusinessRuleException("MKT_BILL_NOT_ISSUED", "Seul un décompte émis s'annule.");
        if (version == null || version != ((Number) row.get("version")).intValue()) {
            throw new BusinessRuleException("MKT_DECOMPTE_CHANGED", "Une autre personne vient de changer ce décompte. Rechargez la page, puis recommencez.");
        }
        List<Qty> same = query.quantities(id).entrySet().stream().map(e -> new Qty(e.getKey(), e.getValue())).toList();
        jdbc.update("""
                update mkt_decompte set status = 'DRAFT', issued_by = null, issued_at = null, archived_at = now(), cancel_reason = ?, version = version + 1, updated_by = ?, updated_at = now()
                 where id = ?
                """, why, me.getId(), id);
        papers.release(me, id);
        rocks.release(me.getOrgId(), id);
        UUID draft = jdbc.queryForObject("""
                insert into mkt_decompte (org_id, market_id, number, client_ref, period_end, note, created_by)
                select org_id, market_id, number, client_ref, period_end, note, ? from mkt_decompte where id = ? returning id
                """, UUID.class, me.getId(), id);
        writeLines(me, h, draft, same);
        audit.log("MARKET_DECOMPTE_CANCELLED", "mkt_decompte", id, "{\"again\":\"" + draft + "\"}");
        return draft;
    }

    @Transactional
    public void abandon(AppUser me, UUID id, Integer version) {
        access.headerOfDecompte(me, id, MarketAccess.WRITE);
        draft(me, id, version);
        jdbc.update("update mkt_decompte set archived_at = now(), version = version + 1, updated_by = ?, updated_at = now() where id = ?", me.getId(), id);
        audit.log("MARKET_DECOMPTE_ABANDONED", "mkt_decompte", id, "{}");
    }

    private void draft(AppUser me, UUID id, Integer version) {
        Map<String, Object> row = jdbc.queryForMap("select status, version from mkt_decompte where id = ? and org_id = ?", id, me.getOrgId());
        if (!"DRAFT".equals(row.get("status"))) {
            throw new BusinessRuleException("MKT_DECOMPTE_LOCKED", "Un décompte émis ne se modifie pas : corrigez avec le décompte suivant.");
        }
        if (version == null || version != ((Number) row.get("version")).intValue()) {
            throw new BusinessRuleException("MKT_DECOMPTE_CHANGED", "Une autre personne vient de changer ce décompte. Rechargez la page, puis recommencez.");
        }
    }

    private void check(AppUser me, Header h, DecompteRequest r) {
        if (r == null || r.periodEnd() == null) throw new BadRequestException("MKT_DATE_MISSING", "Indiquez la date de fin de la période.");
        if (r.periodEnd().isAfter(LocalDate.now(MarketAccess.TUNIS)) || r.periodEnd().getYear() < 2000) {
            throw new BadRequestException("MKT_DATE_FUTURE", "La fin de la période ne peut pas être dans le futur.");
        }
        if (r.note() != null && r.note().length() > 1000) throw new BadRequestException("MKT_NOTE_TOO_LONG", "La note a 1 000 caractères au plus.");
        if (r.clientRef() != null && r.clientRef().trim().length() > 40) throw new BadRequestException("MKT_CLIENT_REF_TOO_LONG", "Le n° du client a 40 caractères au plus.");
        dateAfterLast(h.id(), r.periodEnd());
        Preview p = preview(me, h, r.lines(), r.periodEnd());
        if (!p.errors().isEmpty()) throw new BadRequestException("MKT_DECOMPTE_INVALID", String.join(" ", p.errors()));
    }

    private void dateAfterLast(UUID marketId, LocalDate end) {
        LocalDate last = jdbc.queryForObject("select max(period_end) from mkt_decompte where market_id = ? and status = 'ISSUED' and archived_at is null",
                LocalDate.class, marketId);
        if (last != null && end.isBefore(last)) {
            throw new BadRequestException("MKT_DATE_BEFORE", "La période finit avant celle du décompte précédent ("
                    + last.getDayOfMonth() + "/" + last.getMonthValue() + "/" + last.getYear() + ").");
        }
    }

    /** Replaces the lines of a draft. The articles are read before the old lines go: one that left the bordereau may only be known by them. */
    private void writeLines(AppUser me, Header h, UUID id, List<Qty> lines) {
        Map<String, UUID> lineOf = new HashMap<>();
        for (Line l : query.lines(me, h)) lineOf.put(l.key(), l.bordereauLineId());
        jdbc.update("delete from mkt_decompte_line where decompte_id = ?", id);
        Map<String, BigDecimal> period = new HashMap<>();
        for (Qty q : lines == null ? List.<Qty>of() : lines) if (q.key() != null && q.quantity() != null) period.merge(q.key(), q.quantity(), BigDecimal::add);
        period.forEach((key, q) -> {
            if (q.signum() != 0) {
                jdbc.update("insert into mkt_decompte_line (org_id, decompte_id, bordereau_line_id, article_key, quantity) values (?, ?, ?, ?, ?)",
                        me.getOrgId(), id, lineOf.get(key), key, q);
            }
        });
    }

    private static String ref(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
