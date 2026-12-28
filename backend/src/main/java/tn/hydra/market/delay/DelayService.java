package tn.hydra.market.delay;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.MarketAccess;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketClosing;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T94 (DA1 to DA6): the contract card, and the service orders and avenants that alone move the end of the contract. */
@Service
public class DelayService {

    /** effectiveOn: the first day it counts (for a restart, the first day of work). days: only for an extension. stopId: the stop this paper accepts. */
    public record OrderRequest(String kind, String paper, String number, LocalDate datedOn, LocalDate receivedOn, LocalDate effectiveOn, Integer days, UUID stopId, String subject) {}

    /** none: read, and there are no reserves. Without a date and without none, nothing is said again. */
    public record ReservesRequest(LocalDate on, Boolean none) {}

    private static final BigDecimal BIG = new BigDecimal("1000000000000");

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final DelayQuery query;
    private final StopQuery stops;
    private final PaperFiles papers;
    private final EventLogService audit;
    private final MarketClosing closing;

    public DelayService(JdbcTemplate jdbc, MarketAccess access, DelayQuery query, StopQuery stops, PaperFiles papers, EventLogService audit, MarketClosing closing) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.stops = stops;
        this.papers = papers;
        this.audit = audit;
        this.closing = closing;
    }

    @Transactional
    public void saveCard(AppUser me, UUID marketId, DelayQuery.Card c) {
        Header h = locked(me, marketId);
        if (c.delayValue() != null && (c.delayValue() < 1 || c.delayValue() > 5000)) throw new BadRequestException("CARD_DELAY", "Le délai est un nombre entre 1 et 5 000.");
        if (!List.of("DAY", "MONTH").contains(String.valueOf(c.delayUnit()))) throw new BadRequestException("CARD_UNIT", "Choisissez : jours ou mois.");
        if ("MONTH".equals(c.delayUnit()) && c.delayValue() != null && c.delayValue() > 120) throw new BadRequestException("CARD_DELAY", "Le délai en mois est au plus 120.");
        DelaySettings.rates(c.penaltyRate(), c.penaltyCap(), c.startRule());
        for (int d : new int[] {c.requestDays(), c.answerDays(), c.reserveDays(), c.guaranteeDays() == null ? 0 : c.guaranteeDays()}) {
            if (d < 0 || d > 365) throw new BadRequestException("DELAY_DAYS", "Un délai est un nombre de jours entre 0 et 365.");
        }
        amount(c.penaltyAmount(), 3, BIG, "Le montant de base des pénalités");
        amount(c.rainMm(), 1, new BigDecimal("1000"), "Le seuil de pluie");
        amount(c.windKmh(), 1, new BigDecimal("1000"), "Le seuil de vent");
        amount(c.guaranteePercent(), 2, new BigDecimal("100"), "Le cautionnement");
        amount(c.advancePercent(), 2, new BigDecimal("100"), "L'avance");
        if (c.offerOn() != null) StopService.day(c.offerOn(), "l'offre");
        if (c.notifiedOn() != null) StopService.day(c.notifiedOn(), "la notification du marché");
        String papersText = StopService.text(c.billPapers(), 1000, "Les pièces du décompte"), note = StopService.text(c.note(), 1000, "La note");
        jdbc.update("""
                insert into mkt_contract_card (org_id, market_id, start_rule, penalty_rate, penalty_cap, request_days, answer_days, reserve_days, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (market_id) do nothing
                """, me.getOrgId(), h.id(), c.startRule(), c.penaltyRate(), c.penaltyCap(), c.requestDays(), c.answerDays(), c.reserveDays(), me.getId());
        int done = jdbc.update("""
                update mkt_contract_card set delay_value = ?, delay_unit = ?, start_rule = ?, penalty_rate = ?, penalty_cap = ?, penalty_amount = ?, request_days = ?, answer_days = ?, reserve_days = ?,
                       rain_mm = ?, wind_kmh = ?, journal_required = ?, sub_approval = ?, guarantee_percent = ?, guarantee_days = ?, notified_on = ?, bill_papers = ?, note = ?, offer_on = ?, advance_percent = ?,
                       version = version + 1, updated_by = ?, updated_at = now() where org_id = ? and market_id = ? and version = ?
                """, c.delayValue(), c.delayUnit(), c.startRule(), c.penaltyRate(), c.penaltyCap(), c.penaltyAmount(), c.requestDays(), c.answerDays(), c.reserveDays(), c.rainMm(), c.windKmh(),
                c.journalRequired(), c.subApproval(), c.guaranteePercent(), c.guaranteeDays(), c.notifiedOn(), papersText, note, c.offerOn(), c.advancePercent(), me.getId(), me.getOrgId(), h.id(), c.version());
        if (done == 0) throw new BusinessRuleException("CARD_CHANGED", "Une autre personne vient de changer cette fiche. Rechargez la page, puis recommencez.");
        closing.provisional(me, h, c.finishedOn());
        audit.log("CONTRACT_CARD_SAVED", "mkt_market", h.id(), "{}");
    }

    @Transactional
    public UUID addOrder(Authentication auth, AppUser me, UUID marketId, OrderRequest r, MultipartFile file) {
        Header h = locked(me, marketId);
        DelayClock.Kind kind = kind(r.kind());
        if (!List.of("OS", "AVENANT").contains(String.valueOf(r.paper()))) throw new BadRequestException("ORDER_PAPER", "Choisissez : ordre de service ou avenant.");
        LocalDate dated = StopService.day(r.datedOn(), "l'ordre"), received = StopService.day(r.receivedOn(), "la réception");
        if (received.isBefore(dated)) throw new BadRequestException("ORDER_RECEIVED", "L'ordre est daté du " + Words.day(dated) + " : il n'a pas pu être reçu avant.");
        boolean moves = kind == DelayClock.Kind.START || kind == DelayClock.Kind.STOP || kind == DelayClock.Kind.RESTART;
        LocalDate effective = moves ? r.effectiveOn() : received;
        if (effective == null) throw new BadRequestException("ORDER_EFFECTIVE", "Indiquez le jour à partir duquel l'ordre compte.");
        if (effective.isAfter(Words.today().plusYears(1)) || effective.isBefore(dated.minusYears(2))) throw new BadRequestException("DATE_FAR", "Vérifiez l'année du jour où l'ordre compte.");
        if (kind == DelayClock.Kind.EXTENSION ? r.days() == null || r.days() < 1 || r.days() > 5000 : r.days() != null) throw new BadRequestException("ORDER_DAYS", "Une prolongation donne un nombre de jours, entre 1 et 5 000.");
        if (r.stopId() != null) accepted(me, h, r.stopId(), kind);

        List<DelayClock.Order> series = new ArrayList<>(query.series(me.getOrgId(), h.id(), null));
        series.add(new DelayClock.Order(kind, effective, r.days()));
        String problem = DelayClock.problem(series.stream().sorted(DelayClocks.ORDER).toList());
        if (problem != null) throw new BusinessRuleException("ORDER_SERIES", problem);
        UUID doc = file == null || file.isEmpty() ? null : papers.keep(auth, h.projectId(), "01_ADMIN.OS", title(r), DocType.AUTRE, file);
        UUID id = jdbc.queryForObject("""
                insert into mkt_service_order (org_id, market_id, kind, paper, number, dated_on, received_on, effective_on, days, stop_id, subject, document_id, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), h.id(), kind.name(), r.paper(), StopService.text(r.number(), 60, "Le numéro"), dated, received, effective, r.days(), r.stopId(),
                StopService.text(r.subject(), 300, "L'objet"), doc, me.getId());
        audit.log("SERVICE_ORDER_ADDED", "mkt_market", h.id(), "{\"kind\":\"" + kind + "\",\"effective\":\"" + effective + "\"}");
        return id;
    }

    /** DA2: an order is never changed. It is cancelled with a reason, when the papers that stay still make sense. */
    @Transactional
    public void cancelOrder(AppUser me, UUID marketId, UUID orderId, String reason) {
        Header h = locked(me, marketId);
        String why = StopService.reason(reason);
        String problem = DelayClock.problem(query.series(me.getOrgId(), h.id(), orderId));
        if (problem != null) throw new BusinessRuleException("ORDER_SERIES", "Sans cet ordre, la suite n'est plus possible. " + problem + " Annulez d'abord les ordres suivants.");
        if (jdbc.update("update mkt_service_order set cancelled_at = now(), cancelled_by = ?, cancel_reason = ?, updated_by = ?, updated_at = now() where id = ? and market_id = ? and org_id = ? and cancelled_at is null",
                me.getId(), why, me.getId(), orderId, h.id(), me.getOrgId()) == 0) throw new ResourceNotFoundException("ORDER_NOT_FOUND", "Ordre introuvable, ou déjà annulé.");
        audit.log("SERVICE_ORDER_CANCELLED", "mkt_market", h.id(), "{}");
    }

    /** on null: said by mistake, or none = the order was read and accepted as it is. */
    @Transactional
    public void reserves(AppUser me, UUID marketId, UUID orderId, LocalDate on, boolean none) {
        Header h = locked(me, marketId);
        if (on != null) StopService.day(on, "la lettre de réserves");
        List<LocalDate> received = jdbc.queryForList("select received_on from mkt_service_order where id = ? and market_id = ? and org_id = ? and cancelled_at is null", LocalDate.class, orderId, h.id(), me.getOrgId());
        if (received.isEmpty()) throw new ResourceNotFoundException("ORDER_NOT_FOUND", "Ordre introuvable, ou déjà annulé.");
        if (on != null && on.isBefore(received.getFirst())) throw new BadRequestException("ORDER_RESERVES", "L'ordre est reçu le " + Words.day(received.getFirst()) + " : les réserves viennent après.");
        boolean without = on == null && none;
        jdbc.update("update mkt_service_order set reserved_on = ?, no_reserve_at = case when ? then now() end, no_reserve_by = ?, updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                on, without, without ? me.getId() : null, me.getId(), orderId, me.getOrgId());
        audit.log("SERVICE_ORDER_RESERVES", "mkt_market", h.id(), "{}");
    }

    /** T95 (LR8): the stamped letter of reserves. The right on the order was checked when the letter was linked. */
    @Transactional
    public void reservedByLetter(AppUser me, UUID orderId, LocalDate on) {
        jdbc.update("update mkt_service_order set reserved_on = ?, no_reserve_at = null, no_reserve_by = null, updated_by = ?, updated_at = now() where id = ? and org_id = ? and cancelled_at is null and reserved_on is null", on, me.getId(), orderId, me.getOrgId());
    }

    /** T95 (LR8): that letter of reserves is cancelled: the reserves are to send again. */
    @Transactional
    public void reservesCancelled(AppUser me, UUID orderId, LocalDate on) {
        jdbc.update("update mkt_service_order set reserved_on = null, updated_by = ?, updated_at = now() where id = ? and org_id = ? and cancelled_at is null and reserved_on = ?", me.getId(), orderId, me.getOrgId(), on);
    }

    /** One change at a time on the papers of a market. */
    private Header locked(AppUser me, UUID marketId) {
        Header h = access.header(me, marketId, MarketAccess.WRITE);
        jdbc.queryForList("select id from mkt_market where id = ? and org_id = ? for no key update", UUID.class, marketId, me.getOrgId());
        return h;
    }

    private void accepted(AppUser me, Header h, UUID stopId, DelayClock.Kind kind) {
        if (kind != DelayClock.Kind.STOP && kind != DelayClock.Kind.EXTENSION) throw new BadRequestException("ORDER_STOP_KIND", "Seul un ordre d'arrêt ou une prolongation accepte un arrêt.");
        StopQuery.Row s = stops.ofProject(me, h.projectId()).stream().filter(x -> x.id().equals(stopId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("STOP_NOT_FOUND", "Arrêt introuvable."));
        if (s.state() == StopRules.State.ACCEPTED) throw new BusinessRuleException("STOP_ANSWERED", "Cet arrêt est déjà accepté par " + s.answer() + ".");
        if (s.state() == StopRules.State.OURS) throw new BusinessRuleException("STOP_NOT_CLAIMABLE", "Cette cause est à la charge de l'entreprise : elle ne donne pas de jours.");
    }

    private static DelayClock.Kind kind(String s) {
        try {
            return DelayClock.Kind.valueOf(String.valueOf(s));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("ORDER_KIND", "Choisissez ce que dit l'ordre.");
        }
    }

    private static String title(OrderRequest r) {
        return ("AVENANT".equals(r.paper()) ? "Avenant" : "Ordre de service") + (r.number() == null || r.number().isBlank() ? " du " + Words.day(r.datedOn()) : " n° " + r.number().trim());
    }

    private static void amount(BigDecimal v, int decimals, BigDecimal max, String name) {
        if (v != null && (v.signum() <= 0 || v.compareTo(max) > 0 || v.stripTrailingZeros().scale() > decimals)) {
            throw new BadRequestException("CARD_AMOUNT", name + " : un nombre positif, " + decimals + " décimale" + (decimals > 1 ? "s" : "") + " au plus.");
        }
    }
}
