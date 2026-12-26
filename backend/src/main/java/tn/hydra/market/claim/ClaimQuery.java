package tn.hydra.market.claim;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.common.PageResponse;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.MarketAccess;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketBills;
import tn.hydra.market.MarketQuery;
import tn.hydra.market.claim.ClaimRules.Kind;
import tn.hydra.market.claim.ClaimRules.State;
import tn.hydra.market.extra.ExtraClaims;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** R-54-12 (docs/modules/market/argent-a-reclamer.md): what can be asked to the clients, found again each time, with what was already decided. */
@Service
public class ClaimQuery {

    /** One bill paid late, or still not paid. paidOn null: something is left. amount null: a rate is missing. */
    public record BillLine(int number, LocalDate due, LocalDate paidOn, long days, BigDecimal amount) {}

    /** id null: HYDRA proposes it (FOUND). amount: what is asked, or HYDRA's estimate. missing: what a person must write before the amount is known. */
    public record Row(UUID id, UUID marketId, String market, UUID projectId, String projectName, String client, Kind kind, UUID stopId, String reason, BigDecimal amount, String missing, List<BillLine> bills,
                      LocalDate askedOn, String askRef, LocalDate answeredOn, BigDecimal acceptedAmount, String detail, String note, String answerNote, String dropReason, String letter, UUID letterId, State state, LocalDate due, boolean late,
                      String by, int version, boolean canWrite) {}

    public record Filter(List<String> project, List<String> state, List<String> kind, String q) {}

    /** The rows of the page, with the total of the filter: what is asked or found, and what was accepted. */
    public record Page(PageResponse<Row> rows, BigDecimal amount, BigDecimal accepted) {}

    private record Facts(LocalDate offer, BigDecimal advancePercent, LocalDate notified, LocalDate start, boolean accepted) {}

    private record Stop(UUID id, UUID marketId, String text) {}

    private record Stored(Row row, UUID market) {}

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketQuery markets;
    private final MarketBills bills;
    private final ClaimSettings settings;
    private final ExtraClaims extras;

    public ClaimQuery(JdbcTemplate jdbc, MarketAccess access, MarketQuery markets, MarketBills bills, ClaimSettings settings, ExtraClaims extras) {
        this.jdbc = jdbc;
        this.access = access;
        this.markets = markets;
        this.bills = bills;
        this.settings = settings;
        this.extras = extras;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, Filter f, int page, int size) {
        List<Row> all = filtered(me, f);
        int s = Math.clamp(size, 1, 200), from = Math.min(Math.max(page, 0) * s, all.size());
        return new Page(new PageResponse<>(all.subList(from, Math.min(from + s, all.size())), all.size(), Math.max(page, 0), s), total(all, false), total(all, true));
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, Filter f) {
        List<Row> rows = filtered(me, f);
        List<Object[]> out = new ArrayList<>(rows.stream().map(r -> new Object[] {ClaimWords.state(r.state()), ClaimWords.kind(r.kind()), r.projectName(), r.market(), r.client(), r.reason(), r.amount(), r.missing(),
                r.askedOn(), r.askRef(), r.due(), r.answeredOn(), r.acceptedAmount(), r.answerNote() != null ? r.answerNote() : r.dropReason(), r.note()}).toList());
        out.add(new Object[] {"Total", null, null, null, null, null, total(rows, false), null, null, null, null, null, total(rows, true)});
        List<Object[]> detail = rows.stream().flatMap(r -> r.bills().stream().map(b -> new Object[] {r.projectName(), r.market(), (long) b.number(), b.due(), b.paidOn(), b.days(), b.amount()})).toList();
        Map<String, ExcelTable.Table> sheets = new java.util.LinkedHashMap<>();
        sheets.put("Argent à réclamer", new ExcelTable.Table(new String[] {"État", "Type", "Chantier", "Marché", "Client", "Raison", "Montant", "Ce qui manque", "Demandé le", "N° de la lettre", "Réponse attendue le",
                "Réponse le", "Accepté", "Raison de la réponse", "Note"}, out));
        if (!detail.isEmpty()) sheets.put("Intérêts par décompte", new ExcelTable.Table(new String[] {"Chantier", "Marché", "Décompte", "À payer avant le", "Payé le", "Jours de retard", "Intérêts"}, detail));
        return ExcelTable.write(sheets);
    }

    /** What the company gave up, or was refused, is not money to come. */
    private static BigDecimal total(List<Row> rows, boolean accepted) {
        return rows.stream().filter(r -> accepted || (r.state() != State.DROPPED && r.state() != State.REFUSED)).map(r -> accepted ? r.acceptedAmount() : r.amount())
                .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<Row> filtered(AppUser me, Filter f) {
        List<String> words = f.q() == null ? List.of() : List.of(plain(f.q()).split("\\s+")).stream().filter(w -> !w.isEmpty()).toList();
        return read(me, MarketAccess.READ, null).stream().filter(r -> in(f.project(), r.projectName())).filter(r -> in(f.kind(), r.kind().name()))
                .filter(r -> in(f.state(), r.state().name()) || (r.late() && f.state().contains("LATE")))
                .filter(r -> words.stream().allMatch(w -> plain(r.projectName() + " " + r.market() + " " + r.client() + " " + ClaimWords.kind(r.kind()) + " " + r.reason() + " " + r.askRef()).contains(w))).toList();
    }

    private static boolean in(List<String> asked, String value) {
        List<String> given = asked == null ? List.of() : asked.stream().filter(v -> v != null && !v.isBlank()).toList();
        return given.isEmpty() || given.contains(value);
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /** One claim this person sees, else 404. */
    @Transactional(readOnly = true)
    public Row one(AppUser me, UUID id) {
        UUID market = jdbc.queryForList("select market_id from mkt_claim where id = ? and org_id = ? and cancelled_at is null", UUID.class, id, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("CLAIM_NOT_FOUND", "Réclamation introuvable, ou annulée."));
        Header h = access.header(me, market, MarketAccess.READ);
        return stored(me, List.of(h), bills.mayEach(me, MarketAccess.WRITE)).stream().map(Stored::row).filter(r -> id.equals(r.id())).findFirst().orElseThrow(() -> new ResourceNotFoundException("CLAIM_NOT_FOUND", "Réclamation introuvable."));
    }

    /** The chantiers with a market this person sees, for the filter. */
    @Transactional(readOnly = true)
    public List<String> projects(AppUser me) {
        return access.headers(me, MarketAccess.READ).stream().map(Header::projectName).distinct().toList();
    }

    /** Interest without a rate waits for the rules of the company, so it is not counted. « À faire »: found, decided but not sent, or without an answer in time. Only for who may ask. */
    @Transactional(readOnly = true)
    public List<Row> toDo(AppUser me) {
        return read(me, MarketAccess.READ, null).stream().filter(Row::canWrite).filter(r -> r.kind() != Kind.LATE_INTEREST || r.missing() == null)
                .filter(r -> r.state() == State.FOUND || r.state() == State.TO_ASK || (r.state() == State.WAITING && r.late())).toList();
    }

    /** What HYDRA finds first, then what was decided, the newest first. */
    List<Row> read(AppUser me, String perm, UUID marketId) {
        List<Header> heads = marketId == null ? access.headers(me, perm) : List.of(access.header(me, marketId, perm));
        if (heads.isEmpty()) return List.of();
        Predicate<Header> may = bills.mayEach(me, MarketAccess.WRITE);
        List<Stored> decided = stored(me, heads, may);
        List<Row> out = new ArrayList<>(found(me, heads, decided, may));
        decided.forEach(s -> out.add(s.row()));
        return out;
    }

    private List<Row> found(AppUser me, List<Header> heads, List<Stored> decided, Predicate<Header> may) {
        ClaimSettings.Settings s = settings.of(me.getOrgId());
        List<LateInterest.Rate> rates = settings.rates(me.getOrgId()).stream().map(r -> new LateInterest.Rate(r.startsOn(), r.rate())).toList();
        Map<UUID, Facts> facts = facts(me.getOrgId());
        Map<UUID, List<Stop>> stops = new HashMap<>();
        for (Stop x : stops(me.getOrgId())) stops.computeIfAbsent(x.marketId(), k -> new ArrayList<>()).add(x);
        List<Row> out = new ArrayList<>();
        for (Header h : heads) {
            Facts f = facts.getOrDefault(h.id(), new Facts(null, null, null, null, false));
            List<Row> mine = decided.stream().filter(d -> d.market().equals(h.id())).map(Stored::row).toList();
            Set<Kind> once = new HashSet<>(mine.stream().map(Row::kind).toList());
            Set<UUID> asked = new HashSet<>();
            mine.stream().map(Row::stopId).filter(java.util.Objects::nonNull).forEach(asked::add);
            if (f.advancePercent() != null && h.advanceAmount().signum() == 0 && !once.contains(Kind.ADVANCE)) {
                BigDecimal estimate = ClaimRules.advance(markets.amountHt(me, h), f.advancePercent());
                out.add(proposal(may, h, Kind.ADVANCE, null, "Le marché prévoit une avance de " + ClaimWords.number(f.advancePercent()) + " %. Aucune avance n'est enregistrée.", estimate,
                        estimate == null ? "Montant du marché à saisir" : null, List.of()));
            }
            ExtraClaims.Found extra = extras.found(me.getOrgId(), h.projectId());
            if (extra != null && extra.priced() > 0) out.add(extraWork(may, h, extra));
            Long days = ClaimRules.updateDays(f.offer(), f.start() != null ? f.start() : f.notified(), s.updateDays());
            if (days != null && !once.contains(Kind.PRICE_UPDATE)) {
                out.add(proposal(may, h, Kind.PRICE_UPDATE, null, days + " jours entre l'offre et " + (f.start() != null ? "l'ordre de commencer" : "la notification") + " : plus que " + s.updateDays() + ".", null,
                        "Montant à calculer avec la formule du marché", List.of()));
            }
            if (f.accepted()) {
                Row late = interest(me, h, s, rates, mine, may);
                if (late != null) out.add(late);
            }
            for (Stop x : stops.getOrDefault(h.id(), List.of())) {
                if (!asked.contains(x.id())) out.add(proposal(may, h, Kind.INDEMNITY, x.id(), x.text(), null, "Montant des frais à calculer", List.of()));
            }
        }
        return out;
    }

    /** T122 (TP6): the works that have a price. The others are said, and never hold these back. */
    private Row extraWork(Predicate<Header> may, Header h, ExtraClaims.Found x) {
        String reason = x.priced() + (x.priced() > 1 ? " travaux notés du " + ClaimWords.day(x.first()) + " au " + ClaimWords.day(x.last()) : " travail noté le " + ClaimWords.day(x.first())) + "."
                + (x.waiting() > 0 ? " " + x.waiting() + (x.waiting() > 1 ? " autres attendent un prix." : " autre attend un prix.") : "");
        return new Row(null, h.id(), h.reference(), h.projectId(), h.projectName(), h.partyName(), Kind.EXTRA_WORK, null, reason, x.amount(), null, List.of(), null, null, null, null, x.detail(), null, null, null, null, null,
                State.FOUND, x.due(), LocalDate.now(MarketAccess.TUNIS).isAfter(x.due()), null, 0, may.test(h));
    }

    /** AR4, AR5: the interest of every bill, less what was already asked or given up. */
    private Row interest(AppUser me, Header h, ClaimSettings.Settings s, List<LateInterest.Rate> rates, List<Row> mine, Predicate<Header> may) {
        LocalDate today = LocalDate.now(MarketAccess.TUNIS);
        List<BillLine> lines = new ArrayList<>();
        LocalDate missing = null;
        BigDecimal sum = BigDecimal.ZERO;
        for (MarketBills.Owed o : bills.owed(me, h)) {
            LateInterest.Read r = LateInterest.of(o.due(), o.payments(), o.left(), today, rates, s.yearDays());
            if (r.days() <= 0) continue;
            lines.add(new BillLine(o.number(), o.due(), o.left().signum() > 0 ? null : o.due().plusDays(r.days()), r.days(), r.amount()));
            if (r.missing() != null && (missing == null || r.missing().isBefore(missing))) missing = r.missing();
            if (r.amount() != null) sum = sum.add(r.amount());
        }
        if (lines.isEmpty()) return null;
        BigDecimal before = mine.stream().filter(x -> x.kind() == Kind.LATE_INTEREST && x.amount() != null).map(Row::amount).reduce(BigDecimal.ZERO, BigDecimal::add), rest = sum.subtract(before);
        if (missing == null && (rest.signum() <= 0 || rest.compareTo(s.minAmount()) < 0)) return null;
        String reason = lines.size() + (lines.size() > 1 ? " décomptes payés ou à payer" : " décompte payé ou à payer") + " après le délai."
                + (before.signum() > 0 ? " Déjà demandé : " + ClaimWords.money(before) + " TND." : "");
        return proposal(may, h, Kind.LATE_INTEREST, null, reason, missing != null ? null : rest, missing != null ? "Taux d'intérêt à saisir à partir du " + ClaimWords.day(missing) : null, lines);
    }

    private Row proposal(Predicate<Header> may, Header h, Kind kind, UUID stop, String reason, BigDecimal amount, String missing, List<BillLine> lines) {
        return new Row(null, h.id(), h.reference(), h.projectId(), h.projectName(), h.partyName(), kind, stop, reason, amount, missing, lines, null, null, null, null, null, null, null, null, null, null, State.FOUND, null, false,
                null, 0, may.test(h));
    }

    /** accepted: at least one bill has the date from which the payment is counted. */
    private Map<UUID, Facts> facts(UUID org) {
        Map<UUID, Facts> out = new HashMap<>();
        jdbc.query("""
                select m.id, c.offer_on, c.advance_percent, c.notified_on, (select min(o.dated_on) from mkt_service_order o where o.market_id = m.id and o.kind = 'START' and o.cancelled_at is null),
                       exists (select 1 from mkt_bill_step s join mkt_decompte d on d.id = s.decompte_id where d.market_id = m.id and s.kind = 'ACCEPTED' and s.cancelled_at is null)
                  from mkt_market m left join mkt_contract_card c on c.market_id = m.id where m.org_id = ? and m.archived_at is null
                """, rs -> { out.put(rs.getObject(1, UUID.class), new Facts(rs.getObject(2, LocalDate.class), rs.getBigDecimal(3), rs.getObject(4, LocalDate.class), rs.getObject(5, LocalDate.class),
                rs.getBoolean(6))); }, org);
        return out;
    }

    private List<Stop> stops(UUID org) {
        LocalDate today = LocalDate.now(MarketAccess.TUNIS);
        return jdbc.query("""
                select s.id, m.id, c.label, s.started_on, s.ended_on from mkt_stop s join mkt_stop_cause c on c.id = s.cause_id join mkt_market m on m.project_id = s.project_id and m.archived_at is null
                 where s.org_id = ? and s.cancelled_at is null and c.by_client order by s.started_on
                """, (rs, n) -> new Stop(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), stopText(rs.getString(3), rs.getObject(4, LocalDate.class), rs.getObject(5, LocalDate.class), today)), org);
    }

    private static String stopText(String cause, LocalDate first, LocalDate last, LocalDate today) {
        long days = Math.max(0, ChronoUnit.DAYS.between(first, last == null ? today : last) + 1);
        return cause + " : arrêt du " + ClaimWords.day(first) + (last == null ? ", encore en cours" : " au " + ClaimWords.day(last)) + ", " + days + (days > 1 ? " jours." : " jour.");
    }

    private List<Stored> stored(AppUser me, List<Header> heads, Predicate<Header> may) {
        ClaimSettings.Settings s = settings.of(me.getOrgId());
        LocalDate today = LocalDate.now(MarketAccess.TUNIS);
        Map<UUID, Header> byId = new HashMap<>();
        heads.forEach(h -> byId.put(h.id(), h));
        return jdbc.query("""
                select c.id, c.market_id, c.kind, c.stop_id, c.amount, c.note, c.drop_reason, c.asked_on, c.ask_ref, c.answered_on, c.accepted_amount, c.answer_note, coalesce(u.full_name, u.email), c.version,
                       (select string_agg(coalesce(l.number, 'brouillon'), ', ' order by l.created_at) from let_letter l where l.claim_id = c.id and l.cancelled_at is null), k.label, x.started_on, x.ended_on, c.detail,
                       (select l.id from let_letter l where l.claim_id = c.id and l.cancelled_at is null order by l.created_at desc limit 1), c.reason
                  from mkt_claim c left join app_user u on u.id = c.created_by left join mkt_stop x on x.id = c.stop_id left join mkt_stop_cause k on k.id = x.cause_id
                 where c.org_id = ? and c.cancelled_at is null order by (c.answered_on is null and c.drop_reason is null) desc, c.created_at desc
                """, (rs, n) -> {
            Header h = byId.get(rs.getObject(2, UUID.class));
            if (h == null) return null;                                                                      // another chantier
            LocalDate asked = rs.getObject(8, LocalDate.class), answered = rs.getObject(10, LocalDate.class);
            ClaimRules.Read r = ClaimRules.read(rs.getString(7) != null, asked, answered, rs.getBigDecimal(11) != null, s.answerDays(), today);
            Kind kind = Kind.valueOf(rs.getString(3));
            String reason = rs.getString(16) != null ? stopText(rs.getString(16), rs.getObject(17, LocalDate.class), rs.getObject(18, LocalDate.class), today) : rs.getString(21);
            return new Stored(new Row(rs.getObject(1, UUID.class), h.id(), h.reference(), h.projectId(), h.projectName(), h.partyName(), kind, rs.getObject(4, UUID.class), reason, rs.getBigDecimal(5), null, List.of(),
                    asked, rs.getString(9), answered, rs.getBigDecimal(11), rs.getString(19), rs.getString(6), rs.getString(12), rs.getString(7), rs.getString(15), rs.getObject(20, UUID.class), r.state(), r.due(), r.late(), rs.getString(13), rs.getInt(14),
                    may.test(h)), h.id());
        }, me.getOrgId()).stream().filter(java.util.Objects::nonNull).toList();
    }

    /** What HYDRA proposes now for this kind, or null: a person may ask what HYDRA did not see. */
    Row proposed(AppUser me, UUID marketId, Kind kind) {
        return read(me, MarketAccess.READ, marketId).stream().filter(x -> x.state() == State.FOUND && x.kind() == kind).findFirst().orElse(null);
    }

    /** AR6: how the interest was calculated today, in lines a letter can carry. */
    String detail(AppUser me, Row r) {
        ClaimSettings.Settings s = settings.of(me.getOrgId());
        List<String> lines = new ArrayList<>(r.bills().stream().map(b -> "- Décompte n° " + b.number() + " : à payer avant le " + ClaimWords.day(b.due()) + ", " + (b.paidOn() == null ? "pas encore soldé" : "soldé le "
                + ClaimWords.day(b.paidOn())) + ", " + b.days() + (b.days() > 1 ? " jours" : " jour") + " de retard, " + ClaimWords.money(b.amount()) + " TND").toList());
        BigDecimal before = r.bills().stream().map(BillLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add).subtract(r.amount());
        if (before.signum() > 0) lines.add("- À déduire, déjà demandé : " + ClaimWords.money(before) + " TND");
        lines.add("Calcul arrêté au " + ClaimWords.day(LocalDate.now(MarketAccess.TUNIS)) + ", intérêts simples, année de " + s.yearDays() + " jours. Taux : " + String.join(" ; ", settings.rates(me.getOrgId()).stream()
                .map(x -> ClaimWords.number(x.rate()) + " % à partir du " + ClaimWords.day(x.startsOn())).toList()) + ".");
        return String.join("\n", lines);
    }
}
