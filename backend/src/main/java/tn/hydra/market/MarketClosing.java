package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.quality.QualityTests;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** T236 (docs/modules/market/fin-de-chantier.md): what is missing to be paid to the end. It reads what the other pages hold; only the two dates and the delay are said here. */
@Service
public class MarketClosing {

    /** state DONE, TODO, or WAIT = nothing to do before a day. amount: money that this step holds back, null = none. count: how many things wait. */
    public record Step(String code, String state, String text, BigDecimal amount, long count, LocalDate day) {}

    /** finalDue: provisional acceptance + the delay of the contract, null = one of them is not said. */
    public record Page(LocalDate provisionalOn, Integer warrantyMonths, LocalDate finalOn, LocalDate finalDue, List<Step> steps, BigDecimal held, boolean canSay) {}

    public record Dates(LocalDate provisionalOn, Integer warrantyMonths, LocalDate finalOn) {}

    /** FC7: from this part of the market billed, the works are nearly over and the acceptance is asked. */
    private static final int NEARLY = 90;

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketBills bills;
    private final MarketComing coming;
    private final MarketQuery query;
    private final MarketOpeningQuery openings;
    private final QualityTests tests;
    private final EventLogService audit;

    public MarketClosing(JdbcTemplate jdbc, MarketAccess access, MarketBills bills, MarketComing coming, MarketQuery query, MarketOpeningQuery openings, QualityTests tests, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.bills = bills;
        this.coming = coming;
        this.query = query;
        this.openings = openings;
        this.tests = tests;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page read(AppUser me, UUID marketId) {
        Header h = access.header(me, marketId, MarketAccess.READ);
        LocalDate today = LocalDate.now(MarketAccess.TUNIS);
        Dates d = dates(me, marketId);
        LocalDate due = d.provisionalOn() == null || d.warrantyMonths() == null ? null : d.provisionalOn().plusMonths(d.warrantyMonths());
        MarketComing.Coming money = coming.read(me, marketId);
        List<Step> steps = new ArrayList<>();
        List<MarketQuery.Line> lines = query.lines(me, h);
        int share = share(lines);
        long missing = missingTests(me, h, lines);
        steps.add(new Step("TESTS", missing == 0 ? "DONE" : "TODO", missing == 0 ? "Aucun essai demandé ne manque." : say(missing, "essai demandé n'a pas de PV conforme", "essais demandés n'ont pas de PV conforme") + ".", null, missing, null));
        boolean planned = d.provisionalOn() != null && d.provisionalOn().isAfter(today);
        steps.add(new Step("PROVISIONAL", d.provisionalOn() == null ? share < NEARLY ? "WAIT" : "TODO" : planned ? "WAIT" : "DONE", d.provisionalOn() == null ? share < NEARLY ? "Travaux décomptés à " + share + " %. Elle se demande quand ils sont finis." : "Travaux décomptés à " + share + " % : demandez-la par écrit au client."
                : (planned ? "Prévue le " : "Faite le ") + MarketWords.day(d.provisionalOn()) + ".", null, d.provisionalOn() == null && share >= NEARLY ? 1 : 0, d.provisionalOn()));
        Long papers = jdbc.queryForObject("select count(*) from document d join doc_folder f on f.id = d.folder_id where d.org_id = ? and f.project_id = ? and d.doc_type = 'PV_RECEPTION' and d.deleted_at is null and d.status <> 'REJECTED'", Long.class, me.getOrgId(), h.projectId());
        if (d.provisionalOn() != null && !planned || papers != null && papers > 0) {
            boolean has = papers != null && papers > 0;
            steps.add(new Step("PAPER", has ? "DONE" : "TODO", has ? "Le PV de réception est dans les documents du chantier." : "Le PV signé n'est pas dans les documents du chantier.", null, has ? 0 : 1, null));
        }
        if (bills.may(me, h, "TICKET_READ")) {
            Long open = jdbc.queryForObject("select count(*) from ticket where org_id = ? and project_id = ? and type = 'RESERVE' and status not in ('CLOSED', 'CANCELLED')", Long.class, me.getOrgId(), h.projectId());
            long n = open == null ? 0 : open;
            steps.add(new Step("RESERVES", n == 0 ? "DONE" : "TODO", n == 0 ? "Aucune réserve ouverte." : say(n, "réserve à lever", "réserves à lever") + ".", null, n, null));
        }
        BigDecimal unpaid = money.bills().stream().map(ExpectedMoney.Expected::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        int late = money.bills().size();
        steps.add(new Step("BILLS", late == 0 ? "DONE" : "TODO", late == 0 ? "Tout ce qui est émis est payé." : say(late, "somme émise n'est pas encore payée", "sommes émises ne sont pas encore payées") + ".", late == 0 ? null : unpaid, late, null));
        steps.add(last(d, due, today));
        MarketComing.Retention r = money.retention();
        boolean kept = r.left().compareTo(BillLife.ROUNDING) > 0;
        steps.add(new Step("RETENTION", kept ? d.finalOn() == null ? "WAIT" : "TODO" : "DONE", kept ? r.when().date() == null ? "Le client la garde encore. " + (d.finalOn() == null ? "Elle attend la réception définitive." : "Demandez-la.")
                : "Attendue le " + MarketWords.day(r.when().date()) + "." : r.kept().signum() == 0 ? "Aucune retenue gardée." : "Rendue.", kept ? r.left() : null, kept ? 1 : 0, r.when() == null ? null : r.when().date()));
        List<MarketComing.Caution> out = money.cautions().stream().filter(c -> c.releasedOn() == null).toList();
        BigDecimal blocked = out.stream().map(MarketComing.Caution::blocked).reduce(BigDecimal.ZERO, BigDecimal::add);
        steps.add(new Step("CAUTIONS", out.isEmpty() ? "DONE" : "TODO", out.isEmpty() ? money.cautions().isEmpty() ? "Aucune caution saisie sur ce marché." : "Toutes récupérées."
                : say(out.size(), "caution sans mainlevée", "cautions sans mainlevée") + " : chacune coûte sa commission.", blocked.signum() > 0 ? blocked : null, out.size(), null));
        BigDecimal held = steps.stream().map(Step::amount).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Page(d.provisionalOn(), d.warrantyMonths(), d.finalOn(), due, steps, held, bills.may(me, h, MarketAccess.WRITE));
    }

    /** The part of the market already billed, in whole percent, at the prices of the market. */
    private static int share(List<MarketQuery.Line> lines) {
        BigDecimal all = BigDecimal.ZERO, done = BigDecimal.ZERO;
        for (MarketQuery.Line l : lines) {
            all = all.add(l.amount());
            done = done.add(l.doneAmount());
        }
        return all.signum() == 0 ? 0 : done.movePointRight(2).divide(all, 0, java.math.RoundingMode.DOWN).intValue();
    }

    private static Step last(Dates d, LocalDate due, LocalDate today) {
        if (d.finalOn() != null && !d.finalOn().isAfter(today)) return new Step("FINAL", "DONE", "Faite le " + MarketWords.day(d.finalOn()) + ".", null, 0, d.finalOn());
        LocalDate day = d.finalOn() != null ? d.finalOn() : due;
        if (day == null) return new Step("FINAL", "WAIT", d.provisionalOn() == null ? "Elle vient après la réception provisoire." : "Dites le délai de garantie du marché : HYDRA rappellera la date.", null, 0, null);
        if (day.isAfter(today)) return new Step("FINAL", "WAIT", (d.finalOn() != null ? "Prévue le " : "À demander à partir du ") + MarketWords.day(day) + ".", null, 0, day);
        return new Step("FINAL", "TODO", "Le délai de garantie est fini depuis le " + MarketWords.day(day) + " : demandez-la par écrit.", null, 1, day);
    }

    /** The tests that a person said are needed, for what is already billed. What was billed before HYDRA needs none here (BillingProofs). */
    private long missingTests(AppUser me, Header h, List<MarketQuery.Line> lines) {
        MarketOpeningQuery.Opening start = openings.of(me, h.id());
        Map<String, BigDecimal> before = start == null ? Map.of() : query.quantities(start.id());
        Map<UUID, BigDecimal> done = new HashMap<>();
        for (MarketQuery.Line l : lines) {
            BigDecimal q = l.done().subtract(before.getOrDefault(l.key(), BigDecimal.ZERO));
            if (q.signum() > 0 && l.key().length() == 36) done.put(UUID.fromString(l.key()), q);     // work made before the articles had an identity has no test asked
        }
        return tests.missing(me.getOrgId(), h.projectId(), done).size();
    }

    @Transactional
    public void say(AppUser me, UUID marketId, Dates d) {
        Header h = access.header(me, marketId, MarketAccess.READ);
        if (!bills.may(me, h, MarketAccess.WRITE) || !access.has(me, MarketAccess.WRITE) && !access.has(me, "CASH_DRAFT")) throw new AccessDeniedException("The end of this market is not said by this person");
        days(h, d.provisionalOn(), d.finalOn());
        if (d.warrantyMonths() != null && (d.warrantyMonths() < 0 || d.warrantyMonths() > 120)) throw new BadRequestException("MKT_WARRANTY", "Le délai de garantie est un nombre de mois, de 0 à 120.");
        jdbc.update("update mkt_market set provisional_acceptance_on = ?, warranty_months = ?, final_acceptance_on = ?, updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                date(d.provisionalOn()), d.warrantyMonths(), date(d.finalOn()), me.getId(), marketId, me.getOrgId());
        // The contract card shows this date too: one that is open now is read again before it is saved.
        jdbc.update("update mkt_contract_card set version = version + 1 where market_id = ? and org_id = ?", marketId, me.getOrgId());
        audit.log("MARKET_ACCEPTANCE_SAID", "mkt_market", marketId, "{\"provisional\":\"" + d.provisionalOn() + "\",\"final\":\"" + d.finalOn() + "\"}");
    }

    /** FC8: the contract card writes the provisional acceptance in the same place, with the same rules. */
    @Transactional
    public void provisional(AppUser me, Header h, LocalDate day) {
        Dates d = dates(me, h.id());
        if (Objects.equals(day, d.provisionalOn())) return;
        days(h, day, d.finalOn());
        jdbc.update("update mkt_market set provisional_acceptance_on = ?, updated_by = ?, updated_at = now() where id = ? and org_id = ?", date(day), me.getId(), h.id(), me.getOrgId());
        audit.log("MARKET_ACCEPTANCE_SAID", "mkt_market", h.id(), "{\"provisional\":\"" + day + "\",\"final\":\"" + d.finalOn() + "\"}");
    }

    private static void days(Header h, LocalDate provisional, LocalDate last) {
        LocalDate far = LocalDate.now(MarketAccess.TUNIS).plusYears(10);
        for (LocalDate day : new LocalDate[] {provisional, last}) {
            if (day == null) continue;
            if (day.isAfter(far) || day.getYear() < 2000) throw new BadRequestException("MKT_ACCEPTANCE_DATE", "Vérifiez cette date.");
            if (h.signedOn() != null && day.isBefore(h.signedOn())) throw new BadRequestException("MKT_ACCEPTANCE_BEFORE", "Le marché est signé le " + MarketWords.day(h.signedOn()) + " : la réception ne peut pas être avant.");
        }
        if (provisional != null && last != null && last.isBefore(provisional)) throw new BadRequestException("MKT_ACCEPTANCE_ORDER", "La réception définitive vient après la réception provisoire.");
    }

    @Transactional(readOnly = true)
    public LocalDate provisionalOn(UUID org, UUID id) {
        return jdbc.queryForObject("select provisional_acceptance_on from mkt_market where id = ? and org_id = ?", LocalDate.class, id, org);
    }

    private Dates dates(AppUser me, UUID id) {
        return jdbc.queryForObject("select provisional_acceptance_on, warranty_months, final_acceptance_on from mkt_market where id = ? and org_id = ?",
                (rs, i) -> new Dates(MarketAccess.day(rs.getDate(1)), rs.getObject(2) == null ? null : rs.getInt(2), MarketAccess.day(rs.getDate(3))), id, me.getOrgId());
    }

    private static Date date(LocalDate d) { return d == null ? null : Date.valueOf(d); }

    private static String say(long n, String one, String many) { return n + " " + (n > 1 ? many : one); }
}
