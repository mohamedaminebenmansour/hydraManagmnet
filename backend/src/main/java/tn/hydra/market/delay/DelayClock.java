package tn.hydra.market.delay;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.TreeSet;

/**
 * T94 (docs/modules/market/delai-et-arrets.md, DA1 to DA6): the end of a contract, the days left and the penalty. Pure: the same papers always give the same dates.
 * Only a service order or an avenant moves the clock; a stop that the client has not accepted never does.
 */
public final class DelayClock {

    public enum Kind { START, STOP, RESTART, EXTENSION, OTHER }

    public enum State { NO_DELAY, NOT_STARTED, RUNNING, SOON, URGENT, STOPPED, LATE, CAPPED, FINISHED }

    /** monthly: the delay is in months. rate: per thousand and per day; cap: percent. amount null: not known, so no penalty is calculated. */
    public record Terms(Integer delay, boolean monthly, boolean dayAfter, BigDecimal rate, BigDecimal cap, BigDecimal amount, LocalDate finishedOn, int warnDays, int urgentDays) {}

    /** effective: the first day the paper counts. */
    public record Order(Kind kind, LocalDate effective, Integer days) {}

    /** A stop asked, or still to ask, and not yet answered. last null: still stopped. */
    public record Asked(LocalDate first, LocalDate last) {}

    /**
     * firstEnd: the end before any stop or extension. daysLeft: 0 on the last day, negative after it. capOn: the first day the penalty is at its maximum.
     * hoped: the end if the client accepts every stop asked; null when nothing is asked.
     */
    public record Clock(State state, LocalDate start, LocalDate firstEnd, LocalDate end, long stoppedDays, long addedDays, LocalDate stoppedSince, Long daysLeft, long lateDays,
                        BigDecimal penalty, BigDecimal penaltyPerDay, BigDecimal penaltyMax, LocalDate capOn, LocalDate hoped) {}

    private static final BigDecimal THOUSAND = new BigDecimal("1000");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private DelayClock() {}

    /** orders: those not cancelled, in the order they count (see {@link #problem}). */
    public static Clock read(Terms t, List<Order> orders, List<Asked> asked, LocalDate today) {
        if (t.delay() == null) return empty(State.NO_DELAY);
        LocalDate os = orders.stream().filter(o -> o.kind() == Kind.START).map(Order::effective).findFirst().orElse(null);
        if (os == null) return empty(State.NOT_STARTED);
        LocalDate until = t.finishedOn() != null && t.finishedOn().isBefore(today) ? t.finishedOn() : today;
        LocalDate start = t.dayAfter() ? os.plusDays(1) : os;
        LocalDate firstEnd = (t.monthly() ? start.plusMonths(t.delay()) : start.plusDays(t.delay())).minusDays(1);

        long stopped = 0, added = 0;
        LocalDate since = null;
        TreeSet<LocalDate> known = new TreeSet<>();
        for (Order o : orders) {
            if (o.kind() == Kind.EXTENSION) added += o.days();
            if (o.kind() == Kind.STOP) since = o.effective();
            if (o.kind() == Kind.RESTART && since != null) {
                stopped += ChronoUnit.DAYS.between(since, o.effective());
                fill(known, since, o.effective().minusDays(1));
                since = null;
            }
        }
        if (since != null && !since.isAfter(until)) {                              // still stopped: today is a day without work
            stopped += ChronoUnit.DAYS.between(since, until) + 1;
            fill(known, since, until);
        } else if (since != null) {
            since = null;                                                          // an order for a day to come
        }
        LocalDate end = firstEnd.plusDays(stopped + added);
        long left = ChronoUnit.DAYS.between(until, end), late = Math.max(0, -left);

        BigDecimal perDay = null, max = null, penalty = null;
        LocalDate capOn = null;
        if (t.amount() != null) {
            perDay = money(t.amount().multiply(t.rate()).divide(THOUSAND));
            max = money(t.amount().multiply(t.cap()).divide(HUNDRED));
            penalty = money(t.amount().multiply(t.rate()).multiply(BigDecimal.valueOf(late)).divide(THOUSAND)).min(max);
        }
        if (t.rate().signum() > 0 && t.cap().signum() > 0) {
            capOn = end.plusDays(t.cap().multiply(BigDecimal.TEN).divide(t.rate(), 0, RoundingMode.CEILING).longValueExact());
        }
        TreeSet<LocalDate> hoped = new TreeSet<>();
        for (Asked a : asked) if (!a.first().isAfter(until)) fill(hoped, a.first(), a.last() == null || a.last().isAfter(until) ? until : a.last());
        hoped.removeAll(known);
        hoped.removeIf(d -> d.isBefore(start));

        State state = t.finishedOn() != null && !t.finishedOn().isAfter(today) ? State.FINISHED
                : late > 0 ? (capOn != null && !today.isBefore(capOn) ? State.CAPPED : State.LATE)
                : since != null ? State.STOPPED
                : left <= t.urgentDays() ? State.URGENT : left <= t.warnDays() ? State.SOON : State.RUNNING;
        return new Clock(state, start, firstEnd, end, stopped, added, since, left, late, penalty, perDay, max, capOn, hoped.isEmpty() ? null : end.plusDays(hoped.size()));
    }

    /** DA2: what is wrong in this series of papers, in French, or null. The order: by day, a restart before a stop of the same day. */
    public static String problem(List<Order> orders) {
        LocalDate start = null, since = null;
        for (Order o : orders) {
            switch (o.kind()) {
                case START -> {
                    if (start != null) return "Ce marché a déjà un ordre de service de commencement. Annulez-le d'abord s'il est faux.";
                    start = o.effective();
                }
                case STOP -> {
                    if (start == null) return "Enregistrez d'abord l'ordre de service de commencement : on n'arrête pas des travaux qui n'ont pas commencé.";
                    if (since != null) return "Les travaux sont déjà arrêtés depuis le " + Words.day(since) + ". Enregistrez d'abord l'ordre de reprise.";
                    since = o.effective();
                }
                case RESTART -> {
                    if (since == null) return "Aucun ordre d'arrêt n'est en cours au " + Words.day(o.effective()) + " : la reprise n'a rien à reprendre.";
                    since = null;
                }
                case EXTENSION, OTHER -> { }
            }
        }
        return null;
    }

    private static void fill(TreeSet<LocalDate> days, LocalDate first, LocalDate last) {
        for (LocalDate d = first; !d.isAfter(last); d = d.plusDays(1)) days.add(d);
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(3, RoundingMode.HALF_UP);
    }

    private static Clock empty(State state) {
        return new Clock(state, null, null, null, 0, 0, null, null, 0, null, null, null, null, null);
    }
}
