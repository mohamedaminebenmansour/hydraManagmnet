package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.BillLife.Kind;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** T88 (docs/modules/market/vie-du-decompte.md): what a person says about a client bill: its dates, which bill a receipt pays, how long the client may take. */
@Service
public class MarketLifeService {

    public record StepRequest(Kind kind, LocalDate day, String note) {}

    /** billId null: the start advance. */
    public record PlaceRequest(UUID billId, BigDecimal amount) {}

    public record DelaysRequest(Integer acceptDays, Integer payDays) {}

    private record Last(UUID id, UUID decompteId, Kind kind) {}

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketBills bills;
    private final EventLogService audit;

    public MarketLifeService(JdbcTemplate jdbc, MarketAccess access, MarketBills bills, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.bills = bills;
        this.audit = audit;
    }

    /** CB1, CB2. */
    @Transactional
    public void say(AppUser me, UUID decompteId, StepRequest r) {
        Header h = allowed(me, access.headerOfDecompte(me, decompteId, MarketAccess.READ), MarketAccess.WRITE);
        if (r == null || r.kind() == null || r.day() == null) throw new BadRequestException("MKT_STEP_EMPTY", "Indiquez l'étape et sa date.");
        lock(h);
        MarketBills.Bill b = bills.life(me, h).bills().stream().filter(x -> decompteId.equals(x.id())).findFirst()
                .orElseThrow(() -> new BusinessRuleException("MKT_STEP_DRAFT", "Ce décompte est un brouillon : émettez-le d'abord."));
        if (!b.next().contains(r.kind())) {
            throw new BusinessRuleException("MKT_STEP_ORDER", "Cette étape ne suit pas la dernière saisie sur le décompte n°" + b.number()
                    + ". Quelqu'un l'a peut-être déjà saisie : rechargez la page.");
        }
        LocalDate after = MarketBills.steps(b.steps()).isEmpty() ? b.day() : MarketBills.steps(b.steps()).getLast().day();
        if (r.day().isAfter(LocalDate.now(MarketAccess.TUNIS))) throw new BadRequestException("MKT_STEP_FUTURE", "Cette date est dans le futur : saisissez l'étape le jour où elle arrive.");
        if (r.day().isBefore(after)) {
            throw new BadRequestException("MKT_STEP_BEFORE", (b.steps().isEmpty() ? "La période de ce décompte finit le " : "L'étape précédente est du ")
                    + MarketWords.day(after) + " : la date ne peut pas être avant.");
        }
        String note = r.note() == null || r.note().isBlank() ? null : r.note().trim();
        if (r.kind() == Kind.RETURNED && (note == null || note.length() < 3)) throw new BadRequestException("MKT_STEP_REASON", "Indiquez ce que le client demande de corriger.");
        if (r.kind() == Kind.SHORT && (note == null || note.length() < 3)) throw new BadRequestException("MKT_STEP_REASON", "Écrivez pourquoi le client a payé moins : pénalité, retenue ou erreur.");
        if (note != null && note.length() > 500) throw new BadRequestException("MKT_STEP_NOTE_TOO_LONG", "La note a 500 caractères au plus.");
        jdbc.update("insert into mkt_bill_step (org_id, decompte_id, kind, on_date, note, created_by, created_at) values (?, ?, ?, ?, ?, ?, clock_timestamp())",
                me.getOrgId(), decompteId, r.kind().name(), Date.valueOf(r.day()), note, me.getId());
        audit.log("MARKET_BILL_" + r.kind(), "mkt_decompte", decompteId, "{\"number\":" + b.number() + ",\"date\":\"" + r.day() + "\"}");
    }

    /** CB2: only the last step is taken back; the row stays, with who and when. */
    @Transactional
    public void cancel(AppUser me, UUID stepId) {
        UUID decompteId = jdbc.queryForList("select decompte_id from mkt_bill_step where id = ? and org_id = ? and cancelled_at is null", UUID.class, stepId, me.getOrgId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("MKT_STEP_NOT_FOUND", "Étape introuvable : elle a peut-être déjà été annulée."));
        Header h = allowed(me, access.headerOfDecompte(me, decompteId, MarketAccess.READ), MarketAccess.WRITE);
        lock(h);
        Last last = jdbc.query("select id, decompte_id, kind from mkt_bill_step where decompte_id = ? and cancelled_at is null order by created_at desc, id desc limit 1",
                (rs, n) -> new Last(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), Kind.valueOf(rs.getString(3))), decompteId).stream().findFirst().orElse(null);
        if (last == null || !last.id().equals(stepId)) throw new BusinessRuleException("MKT_STEP_NOT_LAST", "Seule la dernière étape s'annule. Annulez d'abord celles qui suivent.");
        jdbc.update("update mkt_bill_step set cancelled_by = ?, cancelled_at = now() where id = ?", me.getId(), stepId);
        audit.log("MARKET_BILL_STEP_CANCELLED", "mkt_decompte", decompteId, "{\"step\":\"" + last.kind() + "\"}");
    }

    /** CB5: replaces what was said about this receipt; an empty list gives it back to the calculation. */
    @Transactional
    public void place(AppUser me, UUID marketId, UUID movementId, List<PlaceRequest> asked) {
        Header h = allowed(me, access.header(me, marketId, MarketAccess.READ), MarketAccess.ISSUE);
        lock(h);
        MarketQuery.Receipt receipt = bills.receipts(me, h).stream().filter(r -> movementId.equals(r.id())).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("MKT_RECEIPT_NOT_FOUND", "Cet encaissement ne compte pas (ou plus) sur ce marché."));
        List<PlaceRequest> places = asked == null ? List.of() : asked;
        List<MarketBills.Bill> all = bills.life(me, h).bills();
        Set<UUID> seen = new HashSet<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (PlaceRequest p : places) {
            MarketBills.Bill b = all.stream().filter(x -> java.util.Objects.equals(x.id(), p.billId())).findFirst()
                    .orElseThrow(() -> new BadRequestException("MKT_PLACE_BILL_UNKNOWN", "Décompte inconnu sur ce marché."));
            if (p.amount() == null || p.amount().signum() <= 0 || p.amount().scale() > 3) throw new BadRequestException("MKT_PLACE_AMOUNT", "Chaque montant est positif, avec 3 décimales au plus.");
            if (!seen.add(p.billId())) throw new BadRequestException("MKT_PLACE_TWICE", "Le même décompte est cité deux fois.");
            // CB5: what other people's choices already hold on this bill is not free any more
            BigDecimal held = jdbc.queryForObject("select coalesce(sum(amount), 0) from mkt_receipt_place where market_id = ? and movement_id <> ? and decompte_id is not distinct from ?",
                    BigDecimal.class, marketId, movementId, p.billId());
            BigDecimal free = b.amount().subtract(held).max(BigDecimal.ZERO);
            if (p.amount().compareTo(free) > 0) {
                throw new BusinessRuleException("MKT_PLACE_TOO_MUCH", name(b) + " ne peut recevoir que " + MarketWords.tnd(free) + ".");
            }
            sum = sum.add(p.amount());
        }
        if (sum.compareTo(receipt.amount()) > 0) {
            throw new BusinessRuleException("MKT_PLACE_OVER", "Le total placé dépasse l'encaissement de " + MarketWords.tnd(receipt.amount()) + ".");
        }
        jdbc.update("delete from mkt_receipt_place where movement_id = ? and org_id = ?", movementId, me.getOrgId());
        for (PlaceRequest p : places) {
            jdbc.update("insert into mkt_receipt_place (org_id, market_id, movement_id, decompte_id, amount, created_by) values (?, ?, ?, ?, ?, ?)",
                    me.getOrgId(), marketId, movementId, p.billId(), p.amount(), me.getId());
        }
        audit.log(places.isEmpty() ? "MARKET_RECEIPT_AUTO" : "MARKET_RECEIPT_PLACED", "mkt_market", marketId, "{\"bills\":" + places.size() + "}");
    }

    /** CB9. */
    @Transactional
    public void delays(AppUser me, UUID marketId, DelaysRequest r) {
        Header h = allowed(me, access.header(me, marketId, MarketAccess.READ), MarketAccess.WRITE);
        if (r == null || r.acceptDays() == null || r.acceptDays() < 0 || r.acceptDays() > 365) throw new BadRequestException("MKT_DELAY_ACCEPT", "Le délai de réponse est entre 0 et 365 jours.");
        if (r.payDays() == null || r.payDays() < 0 || r.payDays() > 730) throw new BadRequestException("MKT_DELAY_PAY", "Le délai de paiement est entre 0 et 730 jours.");
        jdbc.update("update mkt_market set accept_days = ?, pay_days = ?, updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                r.acceptDays(), r.payDays(), me.getId(), h.id(), me.getOrgId());
        audit.log("MARKET_DELAYS_CHANGED", "mkt_market", h.id(), "{\"accept\":" + r.acceptDays() + ",\"pay\":" + r.payDays() + "}");
    }

    private Header allowed(AppUser me, Header h, String perm) {
        if (!bills.may(me, h, perm)) throw new AccessDeniedException("Market life: " + perm);
        return h;
    }

    /** One change at a time on a market: two people who say the same step at the same second get one step, and one message. */
    private void lock(Header h) {
        jdbc.queryForList("select id from mkt_market where id = ? for no key update", UUID.class, h.id());
    }

    private static String name(MarketBills.Bill b) {
        return b.id() == null ? "L'avance de démarrage" : "Le décompte n°" + b.number();
    }
}
