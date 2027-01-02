package tn.hydra.market;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * T88 (docs/modules/market/vie-du-decompte.md): which money pays which bill, where a bill is, and how long the client takes. Pure: the same inputs always give
 * the same answer, and nothing is stored (CB4).
 */
public final class BillLife {

    /** What the client owes, the oldest first. id null: the start advance. A negative amount is money for the others (CB6). */
    public record Debt(UUID id, LocalDate day, BigDecimal amount) {}

    /** Money received. id null: the total received before HYDRA. */
    public record Receipt(UUID id, LocalDate day, BigDecimal amount) {}

    /** What a person said: this much of this receipt on this debt. */
    public record Choice(UUID receipt, UUID debt, BigDecimal amount) {}

    /** Money on a debt. credit: the negative bill it comes from, null for a receipt. chosen: a person said it. */
    public record Place(UUID receipt, UUID credit, UUID debt, LocalDate day, BigDecimal amount, boolean chosen) {}

    /** paidOn: the day the debt was closed, null while something is left. */
    public record Settled(UUID id, BigDecimal amount, BigDecimal paid, BigDecimal left, LocalDate paidOn) {}

    /** unplaced: received above everything that is owed. */
    public record Placed(List<Settled> debts, List<Place> places, BigDecimal unplaced) {}

    /** SHORT (T451): why the client paid less. It says nothing about where the paper is, so the life of the bill never reads it. */
    public enum Kind { FILED, RETURNED, ACCEPTED, SENT, SHORT }

    public record Step(Kind kind, LocalDate day) {}

    /** The state in one word, and since when. lateDays: 0 when on time or when nothing is awaited; due: the day the answer or the money was awaited. */
    public record State(String code, LocalDate since, LocalDate due, long lateDays) {}

    /** A bill paid, with its dates; accepted null = not said. */
    public record Paid(LocalDate filed, LocalDate accepted, LocalDate paid) {}

    /** The median days of the last bills; null = unknown (CB8). bills: how many were counted. */
    public record Delay(Integer days, int bills, Integer toAccept, Integer toPay) {}

    /** CB4: what the bank rounds is not a debt. */
    static final BigDecimal ROUNDING = BigDecimal.ONE;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(3);
    private static final int LAST_BILLS = 5;

    private BillLife() {}

    /** CB4 to CB6. debts: the advance, then the bills by number. */
    public static Placed place(List<Debt> debts, List<Receipt> receipts, List<Choice> choices) {
        List<Debt> owed = debts.stream().filter(d -> d.amount().signum() > 0).toList();
        BigDecimal[] left = owed.stream().map(d -> Decompte.money(d.amount())).toArray(BigDecimal[]::new);
        List<Money> in = new ArrayList<>(receipts.stream().map(r -> new Money(r.id(), null, r.day(), Decompte.money(r.amount()))).toList());
        debts.stream().filter(d -> d.amount().signum() < 0).forEach(d -> in.add(new Money(null, d.id(), d.day(), Decompte.money(d.amount().negate()))));
        in.sort(Comparator.comparing(m -> m.day));
        List<Place> places = new ArrayList<>();
        for (Money m : in) {                                                        // what a person said comes first, for every receipt
            for (Choice c : choices) {
                if (m.receipt == null || !m.receipt.equals(c.receipt())) continue;
                int i = indexOf(owed, c.debt());
                if (i >= 0) m.put(owed.get(i), left, i, Decompte.money(c.amount()), true, places);
            }
        }
        for (Money m : in) {
            for (int i = 0; i < left.length && m.rest.signum() > 0; i++) m.put(owed.get(i), left, i, m.rest, false, places);
        }
        List<Settled> settled = new ArrayList<>();
        for (Debt d : debts) {
            int i = indexOf(owed, d.id());
            if (d.amount().signum() <= 0 || i < 0) {
                settled.add(new Settled(d.id(), Decompte.money(d.amount()), ZERO, ZERO, d.day()));
                continue;
            }
            settled.add(new Settled(d.id(), Decompte.money(d.amount()), Decompte.money(d.amount()).subtract(left[i]), left[i], closed(d, places)));
        }
        return new Placed(settled, places, in.stream().map(m -> m.rest).reduce(ZERO, BigDecimal::add));
    }

    /** The day the money placed reached the amount, whatever the order in which it was placed. */
    private static LocalDate closed(Debt d, List<Place> places) {
        BigDecimal rest = Decompte.money(d.amount());
        for (Place p : places.stream().filter(p -> same(p.debt(), d.id())).sorted(Comparator.comparing(Place::day)).toList()) {
            rest = rest.subtract(p.amount());
            if (rest.compareTo(ROUNDING) <= 0) return p.day();
        }
        return null;
    }

    /** CB2, CB9. steps: in the order they were said, without the cancelled ones. */
    public static State state(List<Step> steps, Settled money, int acceptDays, int payDays, LocalDate today) {
        if (money.paidOn() != null) return new State("PAID", money.paidOn(), null, 0);
        Step last = steps.isEmpty() ? null : steps.getLast();
        LocalDate due = switch (last == null ? null : last.kind()) {
            case FILED -> last.day().plusDays(acceptDays);
            case ACCEPTED -> last.day().plusDays(payDays);
            case SENT, SHORT -> dayOf(steps, Kind.ACCEPTED).plusDays(payDays);
            case RETURNED -> null;
            case null -> null;
        };
        String code = money.paid().signum() > 0 ? "PART_PAID" : last == null ? "TO_FILE" : last.kind().name();
        return new State(code, last == null ? null : last.day(), due, due == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(due, today)));
    }

    /** CB2: what may be said now, the usual one first. */
    public static List<Kind> next(List<Step> steps) {
        return switch (steps.isEmpty() ? null : steps.getLast().kind()) {
            case null -> List.of(Kind.FILED);
            case FILED -> List.of(Kind.ACCEPTED, Kind.RETURNED);
            case RETURNED -> List.of(Kind.FILED);
            case ACCEPTED -> List.of(Kind.SENT, Kind.RETURNED);
            case SENT, SHORT -> List.of(Kind.RETURNED);
        };
    }

    /** The last day of this step; a bill filed twice counts from the second filing. */
    public static LocalDate dayOf(List<Step> steps, Kind kind) {
        return steps.stream().filter(s -> s.kind() == kind).map(Step::day).reduce((a, b) -> b).orElse(null);
    }

    /** CB8. The bills of one client; those without a filing date, or paid before it, are not a measure. */
    public static Delay delay(List<Paid> bills) {
        List<Paid> last = bills.stream().filter(b -> b.filed() != null && !b.paid().isBefore(b.filed()))
                .sorted(Comparator.comparing(Paid::paid).reversed()).limit(LAST_BILLS).toList();
        List<Paid> accepted = last.stream().filter(b -> b.accepted() != null && !b.paid().isBefore(b.accepted())).toList();
        return new Delay(median(last.stream().map(b -> ChronoUnit.DAYS.between(b.filed(), b.paid())).toList()), last.size(),
                median(accepted.stream().map(b -> ChronoUnit.DAYS.between(b.filed(), b.accepted())).toList()),
                median(accepted.stream().map(b -> ChronoUnit.DAYS.between(b.accepted(), b.paid())).toList()));
    }

    /** With an even number of bills: the middle of the two, rounded up. A client is never announced faster than he is. */
    private static Integer median(List<Long> days) {
        if (days.isEmpty()) return null;
        List<Long> s = days.stream().sorted().toList();
        int n = s.size();
        return (int) (n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2) + 1) / 2);
    }

    private static int indexOf(List<Debt> debts, UUID id) {
        for (int i = 0; i < debts.size(); i++) if (same(debts.get(i).id(), id)) return i;
        return -1;
    }

    private static boolean same(UUID a, UUID b) { return a == null ? b == null : a.equals(b); }

    /** Money being placed: what is left of it. */
    private static final class Money {
        private final UUID receipt;
        private final UUID credit;
        private final LocalDate day;
        private BigDecimal rest;

        private Money(UUID receipt, UUID credit, LocalDate day, BigDecimal amount) {
            this.receipt = receipt;
            this.credit = credit;
            this.day = day;
            this.rest = amount;
        }

        private void put(Debt debt, BigDecimal[] left, int i, BigDecimal asked, boolean chosen, List<Place> places) {
            BigDecimal amount = asked.min(rest).min(left[i]);
            if (amount.signum() <= 0) return;
            rest = rest.subtract(amount);
            left[i] = left[i].subtract(amount);
            places.add(new Place(receipt, credit, debt.id(), day, amount, chosen));
        }
    }
}
