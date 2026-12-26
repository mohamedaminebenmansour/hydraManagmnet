package tn.hydra.subcontract;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * T24, rule ST1 (docs/modules/subcontract/spec.md §6): the account of a subcontractor. Pure: the same inputs always give the same lines.
 * Nothing here is stored (CS-1, DB-06); {@link AccountQuery} reads the inputs again each time.
 */
public final class Account {

    /** A contract line with its validated cumul. */
    public record Work(BigDecimal quantity, BigDecimal unitPrice, BigDecimal doneQuantity) {}

    /** A linked document: its amount and the decision taken (DEDUCT, OFFERED, ASK). */
    public record Charge(String source, String decision, BigDecimal amount) {}

    /** AS5 (T167): what he received as an advance, and the part that his contract repays later. Read from hydra_sub_advance, the one calculation. */
    public record Advance(BigDecimal given, BigDecimal open) {
        static final Advance AT_ONCE = new Advance(BigDecimal.ZERO, BigDecimal.ZERO);
    }

    /** vatLater: what a rate changed since the start adds to the TVA of the works validated after its day (T85, TX6). */
    public record Terms(boolean pricesHt, BigDecimal vatRate, BigDecimal retentionRate, BigDecimal advanceCapRate, boolean received, BigDecimal vatLater) {

        public Terms(boolean pricesHt, BigDecimal vatRate, BigDecimal retentionRate, BigDecimal advanceCapRate, boolean received) {
            this(pricesHt, vatRate, retentionRate, advanceCapRate, received, BigDecimal.ZERO);
        }
    }

    /**
     * The lines of the account, in the order of ST1. Amounts are positive; the sign is in the name (« moins »).
     * advanceGiven, advanceOpen: 0 when the advance is repaid at once; else left = due − paid − in circuit + advanceOpen (AV1).
     * advancePaid: money paid ahead of the work (ST10); aboveCap: advancePaid over the cap; toDecide: amount linked but not decided (ST7).
     * late: the amount for late days that a person decided to deduct (T177, CF10).
     */
    public record Lines(BigDecimal contractAmount, BigDecimal works, BigDecimal vat, BigDecimal worksTtc, BigDecimal retention,
                        BigDecimal supplied, BigDecimal paidForHim, BigDecimal due, BigDecimal paid, BigDecimal inCircuit, BigDecimal left,
                        BigDecimal advancePaid, BigDecimal advanceCap, boolean aboveCap, BigDecimal toDecide, int toDecideCount,
                        BigDecimal offered, int handed, String state, BigDecimal advanceGiven, BigDecimal advanceOpen, BigDecimal late) {}

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Account() {}

    public static Lines of(Terms t, List<Work> work, List<Charge> charges, BigDecimal paid, BigDecimal inCircuit) {
        return of(t, work, charges, paid, inCircuit, 0);
    }

    public static Lines of(Terms t, List<Work> work, List<Charge> charges, BigDecimal paid, BigDecimal inCircuit, int handed) {
        return of(t, work, charges, paid, inCircuit, handed, Advance.AT_ONCE);
    }

    /** handed: stock exits given to him and not linked yet (ST14); they wait for a person like a deduction to decide. */
    public static Lines of(Terms t, List<Work> work, List<Charge> charges, BigDecimal paid, BigDecimal inCircuit, int handed, Advance adv) {
        BigDecimal planned = sum(work.stream().map(w -> money(w.quantity().multiply(w.unitPrice()))).toList());
        BigDecimal works = sum(work.stream().map(w -> money(w.doneQuantity().multiply(w.unitPrice()))).toList());
        BigDecimal vat = t.pricesHt() ? percent(works, t.vatRate()).add(money(t.vatLater())) : BigDecimal.ZERO.setScale(3);
        BigDecimal worksTtc = works.add(vat);
        BigDecimal contractTtc = planned.add(t.pricesHt() ? percent(planned, t.vatRate()).add(money(t.vatLater())) : BigDecimal.ZERO);
        BigDecimal retention = t.received() ? BigDecimal.ZERO.setScale(3) : percent(worksTtc, t.retentionRate());
        BigDecimal supplied = total(charges, "STOCK", "DEDUCT").add(total(charges, "LENT", "DEDUCT"));   // material, and our machines and people lent (QA-8)
        BigDecimal paidForHim = total(charges, "PAYMENT", "DEDUCT");
        BigDecimal late = total(charges, "LATE", "DEDUCT");
        BigDecimal due = worksTtc.subtract(retention).subtract(supplied).subtract(paidForHim).subtract(late);
        BigDecimal out = money(paid).add(money(inCircuit));
        BigDecimal ahead = due.subtract(out);                      // money against work, whatever the contract repays later
        BigDecimal left = ahead.add(money(adv.open()));
        BigDecimal advance = ahead.signum() < 0 ? ahead.negate() : BigDecimal.ZERO.setScale(3);
        BigDecimal cap = percent(contractTtc, t.advanceCapRate());
        boolean aboveCap = advance.compareTo(cap) > 0;
        List<Charge> open = charges.stream().filter(c -> "ASK".equals(c.decision())).toList();
        BigDecimal toDecide = sum(open.stream().map(Charge::amount).map(Account::money).toList());
        BigDecimal offered = sum(charges.stream().filter(c -> "OFFERED".equals(c.decision())).map(Charge::amount).map(Account::money).toList());
        return new Lines(contractTtc, works, vat, worksTtc, retention, supplied, paidForHim, due, money(paid), money(inCircuit), left,
                advance, cap, aboveCap, toDecide, open.size(), offered, handed, state(left, advance, aboveCap, open.size() + handed), money(adv.given()), money(adv.open()), late);
    }

    /** One word for the list (spec §8): the worst first. */
    static String state(BigDecimal left, BigDecimal ahead, boolean aboveCap, int toDecide) {
        if (left.signum() < 0 || left.signum() == 0 && ahead.signum() > 0) return aboveCap ? "TOO_MUCH_CAP" : "ADVANCE";
        if (toDecide > 0) return "TO_DECIDE";
        if (left.signum() > 0) return "TO_PAY";
        return "UP_TO_DATE";
    }

    static BigDecimal money(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(3, RoundingMode.HALF_UP);
    }

    private static BigDecimal percent(BigDecimal base, BigDecimal rate) {
        return money(base.multiply(rate).divide(HUNDRED, 6, RoundingMode.HALF_UP));
    }

    private static BigDecimal total(List<Charge> charges, String source, String decision) {
        return sum(charges.stream().filter(c -> source.equals(c.source()) && decision.equals(c.decision())).map(Charge::amount).map(Account::money).toList());
    }

    private static BigDecimal sum(List<BigDecimal> values) {
        return values.stream().reduce(BigDecimal.ZERO.setScale(3), BigDecimal::add);
    }
}
