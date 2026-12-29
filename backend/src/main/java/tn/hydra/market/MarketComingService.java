package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** T65 (docs/modules/market/argent-attendu.md): what a person says about the client money still to come. It changes no amount of the market. */
@Service
public class MarketComingService {

    /** billId null: the start advance. day null: back to the calculation. */
    public record ExpectedRequest(UUID billId, LocalDate day, String note) {}

    public record RetentionRequest(LocalDate finalAcceptance, LocalDate expectedOn) {}

    public record MarkRequest(boolean yes) {}

    public record CautionRequest(String kind, String bank, String reference, BigDecimal amount, BigDecimal blocked, LocalDate issuedOn, LocalDate expectedOn, LocalDate releasedOn, String note,
                                 Integer version) {}

    private static final Set<String> KINDS = Set.of("BID", "FINAL", "ADVANCE", "RETENTION", "OTHER");
    private static final BigDecimal MAX = new BigDecimal("1000000000000");

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketBills bills;
    private final MarketComing coming;
    private final MarketQuery query;
    private final EventLogService audit;

    public MarketComingService(JdbcTemplate jdbc, MarketAccess access, MarketBills bills, MarketComing coming, MarketQuery query, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.bills = bills;
        this.coming = coming;
        this.query = query;
        this.audit = audit;
    }

    /** AA2. */
    @Transactional
    public void expect(AppUser me, UUID marketId, ExpectedRequest r) {
        Header h = allowed(me, marketId, MarketAccess.WRITE);
        MarketBills.Bill b = bills.billsOf(me, h).stream().filter(x -> java.util.Objects.equals(x.id(), r.billId())).findFirst()
                .orElseThrow(() -> new BadRequestException("MKT_EXPECTED_UNKNOWN", "Décompte inconnu sur ce marché, ou encore en brouillon."));
        String note = text(r.note(), 300, "La note");
        if (r.day() != null) {
            if (b.left().compareTo(BillLife.ROUNDING) <= 0) throw new BusinessRuleException("MKT_EXPECTED_PAID", "Cet argent est déjà reçu : rechargez la page.");
            if (r.day().isBefore(today())) throw new BadRequestException("MKT_EXPECTED_PAST", "Cette date est passée : indiquez quand l'argent est attendu.");
            near(r.day());
        }
        int gone = jdbc.update("update mkt_expected_date set cancelled_by = ?, cancelled_at = now() where org_id = ? and market_id = ? and decompte_id is not distinct from ? and cancelled_at is null",
                me.getId(), me.getOrgId(), marketId, r.billId());
        if (r.day() != null) {
            jdbc.update("insert into mkt_expected_date (org_id, market_id, decompte_id, expected_on, note, created_by) values (?, ?, ?, ?, ?, ?)",
                    me.getOrgId(), marketId, r.billId(), Date.valueOf(r.day()), note, me.getId());
        } else if (gone == 0) return;
        audit.log(r.day() == null ? "MARKET_EXPECTED_CLEARED" : "MARKET_EXPECTED_SET", "mkt_market", marketId,
                "{\"number\":" + b.number() + (r.day() == null ? "" : ",\"date\":\"" + r.day() + "\"") + "}");
    }

    /** AA8. */
    @Transactional
    public void retention(AppUser me, UUID marketId, RetentionRequest r) {
        Header h = allowed(me, marketId, MarketAccess.WRITE);
        if (r.finalAcceptance() != null) {
            near(r.finalAcceptance());
            if (h.signedOn() != null && r.finalAcceptance().isBefore(h.signedOn())) {
                throw new BadRequestException("MKT_ACCEPTANCE_BEFORE", "Le marché est signé le " + MarketWords.day(h.signedOn()) + " : la réception définitive ne peut pas être avant.");
            }
        }
        if (r.expectedOn() != null) near(r.expectedOn());
        jdbc.update("update mkt_market set final_acceptance_on = ?, retention_on = ?, updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                r.finalAcceptance(), r.expectedOn(), me.getId(), marketId, me.getOrgId());
        audit.log("MARKET_RETENTION_DATES", "mkt_market", marketId, "{\"acceptance\":\"" + r.finalAcceptance() + "\",\"expected\":\"" + r.expectedOn() + "\"}");
    }

    /** AA9. */
    @Transactional
    public void mark(AppUser me, UUID marketId, UUID movementId, boolean yes) {
        Header h = allowed(me, marketId, MarketAccess.ISSUE);
        MarketQuery.Receipt receipt = query.known(me, h).stream().filter(x -> movementId.equals(x.id())).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("MKT_RECEIPT_NOT_FOUND", "Cet encaissement ne compte pas (ou plus) sur ce marché."));
        if (yes == "RETENTION".equals(receipt.state())) return;
        if (!yes) {
            jdbc.update("delete from mkt_retention_back where movement_id = ? and org_id = ?", movementId, me.getOrgId());
            audit.log("MARKET_RETENTION_UNMARKED", "mkt_market", marketId, "{}");
            return;
        }
        if (receipt.amount().signum() < 0) throw new BusinessRuleException("MKT_RETENTION_GIVEN_BACK", "Cet argent est sorti : vous l'avez rendu au client. Ce n'est pas sa retenue de garantie.");
        if (!MarketQuery.counts(receipt)) throw new BusinessRuleException("MKT_RETENTION_COVERED", "Cet encaissement est déjà compris dans la situation de départ.");
        BigDecimal left = coming.read(me, marketId).retention().left();
        if (receipt.amount().compareTo(left) > 0) {
            throw new BusinessRuleException("MKT_RETENTION_TOO_MUCH", "Le client garde encore " + MarketWords.tnd(left) + " de retenue : cet encaissement de " + MarketWords.tnd(receipt.amount())
                    + " est plus grand. S'il paie aussi un décompte, saisissez deux encaissements.");
        }
        jdbc.update("delete from mkt_receipt_place where movement_id = ? and org_id = ?", movementId, me.getOrgId());
        jdbc.update("insert into mkt_retention_back (org_id, market_id, movement_id, created_by) values (?, ?, ?, ?)", me.getOrgId(), marketId, movementId, me.getId());
        audit.log("MARKET_RETENTION_BACK", "mkt_market", marketId, "{\"amount\":\"" + receipt.amount().toPlainString() + "\"}");
    }

    /** AA10. */
    @Transactional
    public UUID addCaution(AppUser me, UUID marketId, CautionRequest r) {
        allowed(me, marketId, MarketAccess.WRITE);
        check(r);
        UUID id = jdbc.queryForObject("""
                insert into mkt_caution (org_id, market_id, kind, bank, reference, amount, blocked, issued_on, expected_on, released_on, note, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), marketId, r.kind(), text(r.bank(), 120, "La banque"), text(r.reference(), 60, "Le numéro"), r.amount(), blocked(r), r.issuedOn(), r.expectedOn(),
                r.releasedOn(), text(r.note(), 500, "La note"), me.getId());
        audit.log("MARKET_CAUTION_ADDED", "mkt_caution", id, "{\"kind\":\"" + r.kind() + "\",\"amount\":\"" + r.amount().toPlainString() + "\"}");
        return id;
    }

    @Transactional
    public void changeCaution(AppUser me, UUID id, CautionRequest r) {
        allowed(me, marketOf(me, id), MarketAccess.WRITE);
        check(r);
        int done = jdbc.update("""
                update mkt_caution set kind = ?, bank = ?, reference = ?, amount = ?, blocked = ?, issued_on = ?, expected_on = ?, released_on = ?, note = ?, version = version + 1,
                       updated_by = ?, updated_at = now() where id = ? and org_id = ? and archived_at is null and version = ?
                """, r.kind(), text(r.bank(), 120, "La banque"), text(r.reference(), 60, "Le numéro"), r.amount(), blocked(r), r.issuedOn(), r.expectedOn(), r.releasedOn(),
                text(r.note(), 500, "La note"), me.getId(), id, me.getOrgId(), r.version());
        if (done == 0) throw stale();
        audit.log(r.releasedOn() == null ? "MARKET_CAUTION_CHANGED" : "MARKET_CAUTION_RELEASED", "mkt_caution", id, "{}");
    }

    @Transactional
    public void removeCaution(AppUser me, UUID id, int version) {
        allowed(me, marketOf(me, id), MarketAccess.WRITE);
        if (jdbc.update("update mkt_caution set archived_at = now(), version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and archived_at is null and version = ?",
                me.getId(), id, me.getOrgId(), version) == 0) throw stale();
        audit.log("MARKET_CAUTION_REMOVED", "mkt_caution", id, "{}");
    }

    private UUID marketOf(AppUser me, UUID caution) {
        List<UUID> found = jdbc.queryForList("select market_id from mkt_caution where id = ? and org_id = ? and archived_at is null", UUID.class, caution, me.getOrgId());
        return found.stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("MKT_CAUTION_NOT_FOUND", "Caution introuvable : elle a peut-être été retirée."));
    }

    private static void check(CautionRequest r) {
        if (r.kind() == null || !KINDS.contains(r.kind())) throw new BadRequestException("MKT_CAUTION_KIND", "Choisissez le type de caution.");
        if (r.amount() == null || r.amount().signum() <= 0 || r.amount().scale() > 3 || r.amount().compareTo(MAX) >= 0) {
            throw new BadRequestException("MKT_CAUTION_AMOUNT", "Le montant de la caution est positif, avec 3 décimales au plus.");
        }
        BigDecimal b = blocked(r);
        if (b.signum() < 0 || b.scale() > 3 || b.compareTo(r.amount()) > 0) throw new BadRequestException("MKT_CAUTION_BLOCKED", "L'argent bloqué est entre 0 et le montant de la caution.");
        for (LocalDate d : new LocalDate[] {r.issuedOn(), r.expectedOn(), r.releasedOn()}) if (d != null) near(d);
        if (r.releasedOn() != null && r.releasedOn().isAfter(today())) throw new BadRequestException("MKT_CAUTION_FUTURE", "La mainlevée est dans le futur : mettez cette date dans « À récupérer le ».");
        if (r.issuedOn() != null && ((r.expectedOn() != null && r.expectedOn().isBefore(r.issuedOn())) || (r.releasedOn() != null && r.releasedOn().isBefore(r.issuedOn())))) {
            throw new BadRequestException("MKT_CAUTION_DATES", "La caution ne peut pas être récupérée avant sa date d'émission.");
        }
    }

    private static BigDecimal blocked(CautionRequest r) {
        return r.blocked() == null ? BigDecimal.ZERO : r.blocked();
    }

    private static String text(String s, int max, String name) {
        if (s == null || s.isBlank()) return null;
        if (s.trim().length() > max) throw new BadRequestException("MKT_TEXT_TOO_LONG", name + " a " + max + " caractères au plus.");
        return s.trim();
    }

    /** A year typed with a slip (2207) is refused before it hides an amount. */
    private static void near(LocalDate d) {
        if (d.isBefore(today().minusYears(20)) || d.isAfter(today().plusYears(10))) throw new BadRequestException("MKT_DATE_FAR", "Vérifiez l'année de cette date.");
    }

    private static LocalDate today() {
        return LocalDate.now(MarketAccess.TUNIS);
    }

    private static BusinessRuleException stale() {
        return new BusinessRuleException("MKT_CAUTION_CHANGED", "Quelqu'un a modifié cette caution entre-temps : rechargez la page.");
    }

    /** The right, on this chantier, then one change at a time on the market. */
    private Header allowed(AppUser me, UUID marketId, String perm) {
        Header h = access.header(me, marketId, MarketAccess.READ);
        if (!bills.may(me, h, perm)) throw new AccessDeniedException("Market money to come: " + perm);
        jdbc.queryForList("select id from mkt_market where id = ? for no key update", UUID.class, marketId);
        return h;
    }
}
