package tn.hydra.market.delay;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.market.delay.DelayClock.Clock;
import tn.hydra.market.delay.DelayClock.Kind;
import tn.hydra.market.delay.DelayClock.Order;
import tn.hydra.market.delay.DelayClock.State;
import tn.hydra.market.delay.DelayClock.Terms;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T94: the clock of every market of a company, read in two queries. For the list of the markets, « À faire » and the morning e-mail. The caller filters by what the person sees. */
@Component
public class DelayClocks {

    /** One market with a contract card. daysLeft null: the clock has not started. */
    public record Line(State state, LocalDate end, Long daysLeft) {

        /** « Reste 12 jours », the same words as the screen. */
        public String text() {
            return switch (state) {
                case NO_DELAY -> "Délai à saisir";
                case NOT_STARTED -> "Pas commencé";
                case FINISHED -> "Terminé";
                case LATE, CAPPED -> "En retard de " + days(-daysLeft);
                case STOPPED -> "Arrêté, reste " + days(daysLeft);
                default -> daysLeft == 0 ? "Dernier jour" : "Reste " + days(daysLeft);
            };
        }
    }

    /** By day; the same day: the start, then a restart, then a stop. */
    static final Comparator<Order> ORDER = Comparator.comparing(Order::effective).thenComparing(o -> List.of(Kind.START, Kind.RESTART, Kind.STOP, Kind.EXTENSION, Kind.OTHER).indexOf(o.kind()));

    private final JdbcTemplate jdbc;
    private final DelaySettings settings;

    public DelayClocks(JdbcTemplate jdbc, DelaySettings settings) {
        this.jdbc = jdbc;
        this.settings = settings;
    }

    public Map<UUID, Line> of(UUID org, LocalDate today) {
        DelaySettings.Settings s = settings.of(org);
        Map<UUID, List<Order>> orders = new HashMap<>();
        jdbc.query("select market_id, kind, effective_on, days from mkt_service_order where org_id = ? and cancelled_at is null",
                rs -> { orders.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Order(Kind.valueOf(rs.getString(2)), rs.getObject(3, LocalDate.class), rs.getObject(4, Integer.class))); },
                org);
        Map<UUID, Line> out = new LinkedHashMap<>();
        jdbc.query("""
                select c.market_id, c.delay_value, c.delay_unit, c.start_rule, c.penalty_rate, c.penalty_cap, m.provisional_acceptance_on from mkt_contract_card c
                  join mkt_market m on m.id = c.market_id and m.archived_at is null where c.org_id = ?
                """, rs -> {
            UUID id = rs.getObject(1, UUID.class);
            Terms t = new Terms(rs.getObject(2, Integer.class), "MONTH".equals(rs.getString(3)), "DAY_AFTER".equals(rs.getString(4)), rs.getBigDecimal(5), rs.getBigDecimal(6), (BigDecimal) null,
                    rs.getObject(7, LocalDate.class), s.warnDays(), s.urgentDays());
            Clock c = DelayClock.read(t, orders.getOrDefault(id, List.of()).stream().sorted(ORDER).toList(), List.of(), today);
            out.put(id, new Line(c.state(), c.end(), c.daysLeft()));
        }, org);
        return out;
    }

    static String days(long n) {
        return n + (n > 1 ? " jours" : " jour");
    }
}
