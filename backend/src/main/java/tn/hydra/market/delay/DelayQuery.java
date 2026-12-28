package tn.hydra.market.delay;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.MarketAccess;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketQuery;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** T94 (docs/modules/market/delai-et-arrets.md): the tab « Délai » of a market: the card, the clock read again each time, the orders and the stops. */
@Service
public class DelayQuery {

    /** saved false: nobody has filled the card yet, and these are the usual values of the company. penaltyAmount null: the amount HT of the market. */
    public record Card(boolean saved, Integer delayValue, String delayUnit, String startRule, BigDecimal penaltyRate, BigDecimal penaltyCap, BigDecimal penaltyAmount, int requestDays, int answerDays,
                       int reserveDays, BigDecimal rainMm, BigDecimal windKmh, boolean journalRequired, boolean subApproval, BigDecimal guaranteePercent, Integer guaranteeDays, LocalDate notifiedOn,
                       LocalDate finishedOn, String billPapers, String note, int version, LocalDate offerOn, BigDecimal advancePercent) {}

    /** reserveDue: the last day to write reserves; null once they are written, or somebody said there are none (noReserve), or for a cancelled order. */
    public record OrderRow(UUID id, String kind, String paper, String number, LocalDate datedOn, LocalDate receivedOn, LocalDate effectiveOn, Integer days, UUID stopId, String stop, String subject,
                           boolean file, LocalDate reservedOn, LocalDate reserveDue, String by, String cancelReason, boolean noReserve) {}

    /** amount: what the penalty is counted on. */
    public record Delay(Card card, DelayClock.Clock clock, BigDecimal amount, BigDecimal marketHt, List<OrderRow> orders, List<StopQuery.Row> stops, boolean canWrite) {}

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketQuery markets;
    private final DelaySettings settings;
    private final StopQuery stops;
    private final PaperFiles papers;

    public DelayQuery(JdbcTemplate jdbc, MarketAccess access, MarketQuery markets, DelaySettings settings, StopQuery stops, PaperFiles papers) {
        this.jdbc = jdbc;
        this.access = access;
        this.markets = markets;
        this.settings = settings;
        this.stops = stops;
        this.papers = papers;
    }

    @Transactional(readOnly = true)
    public Delay read(AppUser me, UUID marketId) {
        Header h = access.header(me, marketId, MarketAccess.READ);
        DelaySettings.Settings s = settings.of(me.getOrgId());
        Card card = card(me.getOrgId(), marketId, s);
        BigDecimal ht = markets.amountHt(me, h), amount = card.penaltyAmount() != null ? card.penaltyAmount() : ht.signum() > 0 ? ht : null;
        List<StopQuery.Row> mine = stops.ofProject(me, h.projectId());
        List<DelayClock.Asked> asked = mine.stream().filter(r -> r.state() == StopRules.State.TO_REQUEST || r.state() == StopRules.State.WAITING).map(r -> new DelayClock.Asked(r.startedOn(), r.endedOn())).toList();
        DelayClock.Terms terms = new DelayClock.Terms(card.delayValue(), "MONTH".equals(card.delayUnit()), "DAY_AFTER".equals(card.startRule()), card.penaltyRate(), card.penaltyCap(), amount,
                card.finishedOn(), s.warnDays(), s.urgentDays());
        return new Delay(card, DelayClock.read(terms, series(me.getOrgId(), marketId, null), asked, Words.today()), amount, ht, orders(me.getOrgId(), marketId, card.reserveDays()), mine,
                access.has(me, MarketAccess.WRITE) && access.sees(me, h.projectId(), MarketAccess.WRITE));
    }

    /** T95: one service order, for the letter that speaks of it. Only for who follows the market. */
    public record OrderFacts(UUID projectId, String number, LocalDate datedOn, LocalDate receivedOn) {}

    @Transactional(readOnly = true)
    public OrderFacts order(AppUser me, UUID orderId) {
        UUID market = jdbc.queryForList("select market_id from mkt_service_order where id = ? and org_id = ? and cancelled_at is null", UUID.class, orderId, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Ordre introuvable, ou déjà annulé."));
        UUID project = access.header(me, market, MarketAccess.WRITE).projectId();
        return jdbc.queryForObject("select number, dated_on, received_on from mkt_service_order where id = ? and org_id = ?",
                (rs, n) -> new OrderFacts(project, rs.getString(1), rs.getObject(2, LocalDate.class), rs.getObject(3, LocalDate.class)), orderId, me.getOrgId());
    }

    Card card(UUID org, UUID marketId, DelaySettings.Settings s) {
        return jdbc.query("""
                select c.delay_value, c.delay_unit, c.start_rule, c.penalty_rate, c.penalty_cap, c.penalty_amount, c.request_days, c.answer_days, c.reserve_days, c.rain_mm, c.wind_kmh, c.journal_required,
                       c.sub_approval, c.guarantee_percent, c.guarantee_days, c.notified_on, m.provisional_acceptance_on, c.bill_papers, c.note, c.version, c.offer_on, c.advance_percent
                  from mkt_contract_card c join mkt_market m on m.id = c.market_id where c.org_id = ? and c.market_id = ?
                """, (rs, n) -> new Card(true, rs.getObject(1, Integer.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getInt(7), rs.getInt(8),
                rs.getInt(9), rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBoolean(12), rs.getBoolean(13), rs.getBigDecimal(14), rs.getObject(15, Integer.class), rs.getObject(16, LocalDate.class),
                rs.getObject(17, LocalDate.class), rs.getString(18), rs.getString(19), rs.getInt(20), rs.getObject(21, LocalDate.class), rs.getBigDecimal(22)), org, marketId).stream().findFirst()
                .orElseGet(() -> new Card(false, null, "DAY", s.startRule(), s.penaltyRate(), s.penaltyCap(), null, s.requestDays(), s.answerDays(), s.reserveDays(), null, null, false, true, null, null, null,
                        accepted(org, marketId), null, null, 0, null, null));
    }

    /** Said at the end of the chantier, while nobody has filled the card. */
    private LocalDate accepted(UUID org, UUID marketId) {
        return jdbc.queryForObject("select provisional_acceptance_on from mkt_market where id = ? and org_id = ?", LocalDate.class, marketId, org);
    }

    /** RO1: an order nobody has answered. due: the last day to write reserves. */
    public record ToRead(UUID marketId, LocalDate due) {}

    /** The orders whose reserves can still be written; once the last day has passed, a reminder helps nobody. */
    @Transactional(readOnly = true)
    public List<ToRead> toRead(UUID org) {
        LocalDate today = Words.today();
        return jdbc.query("""
                select o.market_id, o.received_on + coalesce(c.reserve_days, ?) from mkt_service_order o left join mkt_contract_card c on c.market_id = o.market_id
                 where o.org_id = ? and o.paper = 'OS' and o.cancelled_at is null and o.reserved_on is null and o.no_reserve_at is null
                """, (rs, n) -> new ToRead(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class)), settings.of(org).reserveDays(), org).stream().filter(r -> !r.due().isBefore(today)).toList();
    }

    /** The papers that count, in their order; without: one left out, to ask what remains when it is cancelled. */
    List<DelayClock.Order> series(UUID org, UUID marketId, UUID without) {
        return jdbc.query("select kind, effective_on, days from mkt_service_order where org_id = ? and market_id = ? and cancelled_at is null and id is distinct from ?",
                (rs, n) -> new DelayClock.Order(DelayClock.Kind.valueOf(rs.getString(1)), rs.getObject(2, LocalDate.class), rs.getObject(3, Integer.class)), org, marketId, without)
                .stream().sorted(DelayClocks.ORDER).toList();
    }

    private List<OrderRow> orders(UUID org, UUID marketId, int reserveDays) {
        return jdbc.query("""
                select o.id, o.kind, o.paper, o.number, o.dated_on, o.received_on, o.effective_on, o.days, o.stop_id, c.label || ' du ' || to_char(s.started_on, 'DD/MM/YYYY'), o.subject,
                       o.document_id is not null, o.reserved_on, coalesce(u.full_name, u.email), o.cancel_reason, o.no_reserve_at is not null
                  from mkt_service_order o left join mkt_stop s on s.id = o.stop_id left join mkt_stop_cause c on c.id = s.cause_id left join app_user u on u.id = o.created_by
                 where o.org_id = ? and o.market_id = ? order by o.effective_on, o.created_at
                """, (rs, n) -> {
            LocalDate received = rs.getObject(6, LocalDate.class), reserved = rs.getObject(13, LocalDate.class);
            String cancelled = rs.getString(15);
            return new OrderRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), received, rs.getObject(7, LocalDate.class),
                    rs.getObject(8, Integer.class), rs.getObject(9, UUID.class), rs.getString(10), rs.getString(11), rs.getBoolean(12), reserved,
                    "OS".equals(rs.getString(3)) && reserved == null && cancelled == null && !rs.getBoolean(16) ? received.plusDays(reserveDays) : null, rs.getString(14), cancelled, rs.getBoolean(16));
        }, org, marketId).stream().sorted(Comparator.comparing(OrderRow::effectiveOn)).toList();
    }

    @Transactional(readOnly = true)
    public DownloadFile file(AppUser me, UUID marketId, UUID orderId) {
        access.header(me, marketId, MarketAccess.READ);
        List<UUID> doc = jdbc.queryForList("select document_id from mkt_service_order where id = ? and market_id = ? and org_id = ? and document_id is not null", UUID.class, orderId, marketId, me.getOrgId());
        return papers.open(me.getOrgId(), doc.stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("FILE_NOT_FOUND", "Fichier introuvable.")));
    }
}
