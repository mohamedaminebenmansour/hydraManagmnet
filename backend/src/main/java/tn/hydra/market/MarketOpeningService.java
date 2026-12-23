package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.market.DecompteService.Qty;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketOpeningQuery.Opening;
import tn.hydra.market.MarketQuery.DecompteRow;
import tn.hydra.market.MarketQuery.Line;
import tn.hydra.market.MarketQuery.Receipt;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * T55 (docs/modules/subcontract/situation-de-depart.md): a market already running before HYDRA. The starting position is the décompte n°k, already issued,
 * with what the client had paid that day. The next décompte then works by itself (MK1). It writes no money (SD12).
 */
@Service
public class MarketOpeningService {

    /**
     * lines: the cumul per article. retention, advanceRepaid, rs, vatWithheld: totals up to the day, null = the figure of the rates (SD8).
     * received: advance included. version: of the position being corrected, null for the first one.
     */
    public record OpeningRequest(LocalDate asOf, Integer number, List<Qty> lines, BigDecimal retention, BigDecimal advanceRepaid, BigDecimal rs,
                                 BigDecimal vatWithheld, BigDecimal received, String note, String reason, Integer version) {}

    /** proposed: the lines A–J by the rates; figures: with the amounts typed; account: once saved. known: the receipts HYDRA already has (SD4). */
    public record Preview(Decompte.Figures proposed, Decompte.Figures figures, Decompte.Account account, int knownCount, BigDecimal known,
                          List<String> warnings, List<String> errors) {}

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketQuery query;
    private final MarketOpeningQuery openings;
    private final EventLogService audit;

    public MarketOpeningService(JdbcTemplate jdbc, MarketAccess access, MarketQuery query, MarketOpeningQuery openings, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.openings = openings;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Preview preview(AppUser me, UUID marketId, OpeningRequest r) {
        return preview(me, access.header(me, marketId, MarketAccess.ISSUE), r, openings.of(me, marketId));
    }

    private Preview preview(AppUser me, Header h, OpeningRequest r, Opening now) {
        if (r == null) throw new BadRequestException("MARKET_EMPTY", "Remplissez la situation de départ.");
        List<String> errors = new ArrayList<>(), warnings = new ArrayList<>();
        Map<String, BigDecimal> cumul = cumul(r.lines());
        List<Line> lines = query.lines(me, h);
        for (String key : cumul.keySet()) {
            if (lines.stream().noneMatch(l -> l.key().equals(key))) throw new BadRequestException("MKT_LINE_UNKNOWN", "Article inconnu : rechargez la page.");
        }
        List<Decompte.Work> works = new ArrayList<>();
        for (Line l : lines) {
            BigDecimal q = cumul.getOrDefault(l.key(), BigDecimal.ZERO);
            if (q.signum() < 0) errors.add("Le cumul de « " + l.designation() + " » ne peut pas être négatif.");
            if (q.compareTo(l.quantity()) > 0 && !l.gone()) {
                warnings.add("« " + l.designation() + " » dépasse le marché de " + MarketWords.qty(q.subtract(l.quantity())) + " " + l.unit() + ". Vérifiez l'attachement.");
            }
            works.add(new Decompte.Work(q, l.parts().isEmpty() ? l.unitPrice() : l.parts().getFirst().price()));   // MK11: a correction keeps the price
        }
        Decompte.Figures proposed = Decompte.of(h.terms(), works, BigDecimal.ZERO, BigDecimal.ZERO);
        List<DecompteRow> issued = query.decomptes(me, h.id()).stream().filter(d -> d.figures() != null).toList();
        // Once another décompte exists, the lines A–J no longer change (SD6).
        Decompte.Figures figures = now != null && !now.editable() ? issued.stream().filter(DecompteRow::opening).findFirst().orElseThrow().figures()
                : typed(proposed, r, errors);
        if (figures.advanceRepaid().compareTo(h.advanceAmount()) > 0) {
            errors.add("L'avance remboursée dépasse l'avance du marché (" + MarketWords.tnd(h.advanceAmount()) + ").");
        }
        if (figures.net().signum() < 0) errors.add("Les retenues dépassent les travaux : vérifiez les montants.");
        BigDecimal received = amount(r.received(), Decompte.money(BigDecimal.ZERO), "Le montant déjà encaissé", errors);
        if (r.asOf() == null) errors.add("Indiquez le jour de la situation.");
        else if (r.asOf().isAfter(LocalDate.now(MarketAccess.TUNIS)) || r.asOf().getYear() < 2000) errors.add("Le jour de la situation ne peut pas être dans le futur.");
        else if (h.signedOn() != null && r.asOf().isBefore(h.signedOn())) errors.add("Le jour de la situation est avant la signature du marché (" + MarketWords.day(h.signedOn()) + ").");
        if (r.number() == null || r.number() < 1 || r.number() > 999) errors.add("Indiquez le numéro du dernier décompte (1 si vous n'en avez pas).");

        // SD3 and SD4: what HYDRA already received up to the day goes inside the position; the rest stays on top.
        List<Receipt> all = query.known(me, h);
        List<Receipt> known = r.asOf() == null ? List.of() : all.stream().filter(x -> !x.date().isAfter(r.asOf())).toList();
        BigDecimal knownSum = Decompte.sum(known.stream().map(Receipt::amount).toList());
        if (received.compareTo(knownSum) < 0) {
            errors.add("HYDRA connaît déjà " + (known.size() == 1 ? "1 encaissement" : known.size() + " encaissements") + " jusqu'au " + MarketWords.day(r.asOf()) + " : "
                    + MarketWords.tnd(knownSum) + ". Le montant déjà encaissé doit les comprendre.");
        }
        List<Decompte.Figures> list = new ArrayList<>(List.of(figures));
        issued.stream().filter(d -> !d.opening()).forEach(d -> list.add(d.figures()));
        BigDecimal market = Decompte.sum(lines.stream().map(Line::amount).toList());
        Decompte.Account account = Decompte.account(market, h.advanceAmount(), list,
                received.add(Decompte.sum(all.stream().map(Receipt::amount).toList())).subtract(knownSum));
        if (account.left().signum() < 0) warnings.add("Le client aurait versé " + MarketWords.tnd(account.left().negate()) + " de plus que son dû. Vérifiez l'avance et les montants.");
        if (cumul.values().stream().allMatch(v -> v.signum() == 0) && received.signum() == 0) errors.add("Saisissez au moins une quantité ou le montant déjà encaissé.");
        return new Preview(proposed, figures, account, known.size(), knownSum, warnings, errors);
    }

    /** SD8: the net always follows the four amounts. */
    private static Decompte.Figures typed(Decompte.Figures p, OpeningRequest r, List<String> errors) {
        BigDecimal f = amount(r.retention(), p.retention(), "La retenue de garantie", errors), g = amount(r.advanceRepaid(), p.advanceRepaid(), "L'avance remboursée", errors),
                h = amount(r.rs(), p.rs(), "La retenue à la source", errors), i = amount(r.vatWithheld(), p.vatWithheld(), "La retenue de TVA", errors);
        return new Decompte.Figures(p.worksHt(), p.previousHt(), p.periodHt(), p.vat(), p.periodTtc(), f, g, h, i,
                p.periodTtc().subtract(f).subtract(g).subtract(h).subtract(i));
    }

    /** SD1, SD6: the first one, or its correction. */
    @Transactional
    public void save(AppUser me, UUID marketId, OpeningRequest r) {
        Header h = access.header(me, marketId, MarketAccess.ISSUE);
        jdbc.queryForObject("select id from mkt_market where id = ? for update", UUID.class, marketId);
        Opening now = openings.of(me, marketId);
        if (r == null) throw new BadRequestException("MARKET_EMPTY", "Remplissez la situation de départ.");
        version(now, r.version());
        if (r.note() != null && r.note().length() > 1000) throw new BadRequestException("MKT_NOTE_TOO_LONG", "La note a 1 000 caractères au plus.");
        String reason = MarketService.note(r.reason());
        if (reason != null && (reason.length() < 3 || reason.length() > 500)) throw new BadRequestException("MKT_OPENING_REASON", "Le motif a de 3 à 500 caractères.");
        Preview p = preview(me, h, r, now);
        if (!p.errors().isEmpty()) throw new BadRequestException("MKT_OPENING_INVALID", String.join(" ", p.errors()));
        if (now == null && Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from mkt_decompte where market_id = ? and org_id = ? and archived_at is null)",
                Boolean.class, marketId, me.getOrgId()))) {
            throw new BusinessRuleException("MKT_OPENING_TOO_LATE",
                    "Ce marché a déjà un décompte dans HYDRA : la situation de départ se saisit avant. Abandonnez le brouillon s'il ne sert pas.");
        }
        if (now != null && !now.editable()) {
            receivedOnly(me, now, r, p.figures(), reason);
            return;
        }
        Map<String, UUID> lineOf = new HashMap<>();      // read before the old position goes: it holds the prices kept
        for (Line l : query.lines(me, h)) lineOf.put(l.key(), l.parts().isEmpty() ? l.bordereauLineId() : l.parts().getFirst().line());
        if (now != null) withdraw(me, now);
        UUID id = jdbc.queryForObject("""
                insert into mkt_decompte (org_id, market_id, number, period_end, note, created_by) values (?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), marketId, r.number(), Date.valueOf(r.asOf()), MarketService.note(r.note()), me.getId());
        cumul(r.lines()).forEach((key, q) -> {
            if (q.signum() != 0) {
                jdbc.update("insert into mkt_decompte_line (org_id, decompte_id, bordereau_line_id, article_key, quantity) values (?, ?, ?, ?, ?)",
                        me.getOrgId(), id, lineOf.get(key), key, q);
            }
        });
        Decompte.Figures f = p.figures();
        jdbc.update("""
                update mkt_decompte set opening = true, opening_received = ?, opening_reason = ?, status = 'ISSUED', works_ht = ?, previous_ht = ?, period_ht = ?, vat = ?,
                       retention = ?, advance_repaid = ?, rs = ?, vat_withheld = ?, net = ?, issued_by = ?, issued_at = now()
                 where id = ?
                """, Decompte.money(r.received()), reason, f.worksHt(), f.previousHt(), f.periodHt(), f.vat(), f.retention(), f.advanceRepaid(), f.rs(),
                f.vatWithheld(), f.net(), me.getId(), id);
        audit.log(now == null ? "MARKET_OPENING_RECORDED" : "MARKET_OPENING_CORRECTED", "mkt_decompte", id, "{\"number\":" + r.number() + "}");
    }

    private void receivedOnly(AppUser me, Opening now, OpeningRequest r, Decompte.Figures stored, String reason) {
        Map<String, BigDecimal> was = query.quantities(now.id()), is = cumul(r.lines());
        boolean same = now.asOf().equals(r.asOf()) && now.number() == r.number() && Stream.concat(was.keySet().stream(), is.keySet().stream())
                .allMatch(k -> was.getOrDefault(k, BigDecimal.ZERO).compareTo(is.getOrDefault(k, BigDecimal.ZERO)) == 0)
                && kept(r.retention(), stored.retention()) && kept(r.advanceRepaid(), stored.advanceRepaid()) && kept(r.rs(), stored.rs())
                && kept(r.vatWithheld(), stored.vatWithheld());
        if (!same) {
            throw new BusinessRuleException("MKT_OPENING_USED",
                    "Un décompte existe après la situation de départ : seul le montant encaissé change encore. Corrigez une quantité par le décompte suivant.");
        }
        if (reason == null) throw new BadRequestException("MKT_OPENING_REASON", "Écrivez pourquoi le montant change.");
        jdbc.update("""
                update mkt_decompte set opening_received = ?, opening_reason = ?, issued_by = ?, issued_at = now(), version = version + 1, updated_by = ?, updated_at = now()
                 where id = ?
                """, Decompte.money(r.received()), reason, me.getId(), me.getId(), now.id());
        audit.log("MARKET_OPENING_CORRECTED", "mkt_decompte", now.id(), "{}");
    }

    private static boolean kept(BigDecimal typed, BigDecimal stored) {
        return typed == null || typed.compareTo(stored) == 0;
    }

    @Transactional
    public void remove(AppUser me, UUID marketId, Integer version) {
        access.header(me, marketId, MarketAccess.ISSUE);
        jdbc.queryForObject("select id from mkt_market where id = ? for update", UUID.class, marketId);
        Opening now = openings.of(me, marketId);
        if (now == null) throw new BusinessRuleException("MKT_OPENING_CHANGED", "La situation de départ est déjà retirée. Rechargez la page.");
        version(now, version);
        if (!now.editable()) {
            throw new BusinessRuleException("MKT_OPENING_USED", "Un décompte existe après la situation de départ : elle ne se retire plus, corrigez le montant encaissé.");
        }
        withdraw(me, now);
        audit.log("MARKET_OPENING_REMOVED", "mkt_decompte", now.id(), "{}");
    }

    private void withdraw(AppUser me, Opening now) {
        jdbc.update("""
                update mkt_decompte set status = 'DRAFT', issued_by = null, issued_at = null, archived_at = now(), version = version + 1, updated_by = ?, updated_at = now()
                 where id = ?
                """, me.getId(), now.id());
    }

    private static void version(Opening now, Integer version) {
        if (now == null ? version != null : version == null || version != now.version()) {
            throw new BusinessRuleException("MKT_OPENING_CHANGED", "Une autre personne vient de changer la situation de départ. Rechargez la page, puis recommencez.");
        }
    }

    private static Map<String, BigDecimal> cumul(List<Qty> lines) {
        Map<String, BigDecimal> out = new HashMap<>();
        for (Qty q : lines == null ? List.<Qty>of() : lines) {
            if (q.key() == null || q.quantity() == null) continue;
            if (q.quantity().abs().compareTo(MAX) >= 0 || q.quantity().stripTrailingZeros().scale() > 4) {
                throw new BadRequestException("MKT_QTY_INVALID", "Une quantité a plus de quatre décimales ou est trop grande.");
            }
            out.merge(q.key(), q.quantity(), BigDecimal::add);
        }
        return out;
    }

    private static BigDecimal amount(BigDecimal v, BigDecimal fallback, String what, List<String> errors) {
        if (v == null) return fallback;
        if (v.signum() < 0 || v.compareTo(MAX) >= 0 || v.stripTrailingZeros().scale() > 3) {
            errors.add(what + " : un montant positif, avec trois décimales au plus.");
            return fallback;
        }
        return Decompte.money(v);
    }
}
