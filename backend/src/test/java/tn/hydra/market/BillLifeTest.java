package tn.hydra.market;

import org.junit.jupiter.api.Test;
import tn.hydra.market.BillLife.Choice;
import tn.hydra.market.BillLife.Debt;
import tn.hydra.market.BillLife.Kind;
import tn.hydra.market.BillLife.Paid;
import tn.hydra.market.BillLife.Placed;
import tn.hydra.market.BillLife.Receipt;
import tn.hydra.market.BillLife.Step;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T88 (docs/modules/market/vie-du-decompte.md): the rules CB2 and CB4 to CB9, without a database. */
class BillLifeTest {

    private static final UUID N1 = UUID.randomUUID(), N2 = UUID.randomUUID(), N3 = UUID.randomUUID();
    private static final UUID R1 = UUID.randomUUID(), R2 = UUID.randomUUID(), R3 = UUID.randomUUID();
    private static final LocalDate DAY = LocalDate.of(2026, 1, 1);

    /** §4 of the spec, to the millime. */
    @Test
    void theExampleOfTheSpec() {
        Placed p = BillLife.place(List.of(debt(null, 0, "2500"), debt(N1, 58, "8150.850"), debt(N2, 89, "14490.400")),
                List.of(receipt(R1, "2026-01-10", "2500"), receipt(R2, "2026-04-20", "8000"), receipt(R3, "2026-05-15", "5000")), List.of());
        assertThat(p.debts()).extracting(BillLife.Settled::left).containsExactly(n("0.000"), n("0.000"), n("9641.250"));
        assertThat(p.debts().get(1).paidOn()).isEqualTo("2026-05-15");
        assertThat(p.places()).filteredOn(x -> R3.equals(x.receipt())).extracting(BillLife.Place::amount).containsExactly(n("150.850"), n("4849.150"));
        assertThat(p.unplaced()).isEqualByComparingTo("0");
    }

    /** CB5: the client pays n°2 first, by name; what is left of his transfer goes to the oldest. */
    @Test
    void aPersonsChoiceComesFirst() {
        Placed p = BillLife.place(List.of(debt(N1, 0, "1000"), debt(N2, 30, "2000")),
                List.of(receipt(R1, "2026-03-01", "2500")), List.of(new Choice(R1, N2, n("2000"))));
        assertThat(p.debts()).extracting(BillLife.Settled::left).containsExactly(n("500.000"), n("0.000"));
        assertThat(p.places()).extracting(BillLife.Place::chosen).containsExactly(true, false);
        // the receipt is cancelled in the money module: its choice places nothing
        Placed gone = BillLife.place(List.of(debt(N1, 0, "1000")), List.of(), List.of(new Choice(R1, N1, n("1000"))));
        assertThat(gone.debts().getFirst().left()).isEqualByComparingTo("1000");
    }

    /** CB6. */
    @Test
    void aNegativeBillPaysTheOldest() {
        Placed p = BillLife.place(List.of(debt(N1, 0, "1000"), debt(N2, 30, "-400"), debt(N3, 60, "500")), List.of(receipt(R1, "2026-04-01", "700")), List.of());
        assertThat(p.debts()).extracting(BillLife.Settled::left).containsExactly(n("0.000"), n("0.000"), n("400.000"));
    }

    /** CB4: the bank kept 0,850. The bill is paid, what is missing stays shown. */
    @Test
    void aRoundingOfTheBankIsNotADebt() {
        Placed p = BillLife.place(List.of(debt(N1, 0, "8150.850")), List.of(receipt(R1, "2026-03-01", "8150")), List.of());
        assertThat(p.debts().getFirst().paidOn()).isEqualTo("2026-03-01");
        assertThat(p.debts().getFirst().left()).isEqualByComparingTo("0.850");
        Placed more = BillLife.place(List.of(debt(N1, 0, "8150.850")), List.of(receipt(R1, "2026-03-01", "8149")), List.of());
        assertThat(more.debts().getFirst().paidOn()).isNull();
    }

    /** CB7, on 2 000 random markets: nothing is lost, nothing is paid twice, whatever people chose. */
    @Test
    void nothingIsLost() {
        Random random = new Random(88);
        for (int i = 0; i < 2000; i++) {
            List<Debt> debts = new ArrayList<>();
            for (int d = 0; d < random.nextInt(6); d++) debts.add(new Debt(d == 0 ? null : UUID.randomUUID(), DAY.plusDays(d * 30L), millimes(random.nextInt(9_000_000) - 1_500_000)));
            List<Receipt> receipts = new ArrayList<>();
            for (int r = 0; r < random.nextInt(6); r++) receipts.add(new Receipt(r == 0 ? null : UUID.randomUUID(), DAY.plusDays(random.nextInt(200)), millimes(1 + random.nextInt(8_000_000))));
            List<Choice> choices = new ArrayList<>();
            for (Receipt r : receipts) {
                if (r.id() != null && !debts.isEmpty() && random.nextBoolean()) choices.add(new Choice(r.id(), debts.get(random.nextInt(debts.size())).id(), millimes(1 + random.nextInt(8_000_000))));
            }
            Placed p = BillLife.place(debts, receipts, choices);
            BigDecimal due = sum(debts.stream().map(Debt::amount).toList()), in = sum(receipts.stream().map(Receipt::amount).toList());
            assertThat(sum(p.debts().stream().map(BillLife.Settled::left).toList()).subtract(p.unplaced())).isEqualByComparingTo(due.subtract(in));
            for (Receipt r : receipts) {
                if (r.id() != null) assertThat(sum(p.places().stream().filter(x -> r.id().equals(x.receipt())).map(BillLife.Place::amount).toList())).isLessThanOrEqualTo(r.amount());
            }
            assertThat(p.debts()).allMatch(d -> d.left().signum() >= 0).allMatch(d -> (d.paidOn() != null) == (d.left().compareTo(BigDecimal.ONE) <= 0 && (d.paid().signum() > 0 || d.amount().signum() <= 0)));
        }
    }

    /** CB2, CB9. */
    @Test
    void theStateAndTheLateness() {
        LocalDate today = LocalDate.of(2026, 6, 30);
        assertThat(state(List.of(), today).code()).isEqualTo("TO_FILE");
        BillLife.State filed = state(List.of(step(Kind.FILED, "2026-06-10")), today);
        assertThat(filed.code()).isEqualTo("FILED");
        assertThat(filed.due()).isEqualTo("2026-06-18");
        assertThat(filed.lateDays()).isEqualTo(12);
        assertThat(state(List.of(step(Kind.FILED, "2026-06-10"), step(Kind.RETURNED, "2026-06-12")), today).lateDays()).isZero();
        BillLife.State sent = state(List.of(step(Kind.FILED, "2026-04-01"), step(Kind.ACCEPTED, "2026-05-01"), step(Kind.SENT, "2026-05-20")), today);
        assertThat(sent.due()).isEqualTo("2026-06-15");       // from the acceptance, not from the sending
        assertThat(sent.lateDays()).isEqualTo(15);
        assertThat(BillLife.next(List.of())).containsExactly(Kind.FILED);
        assertThat(BillLife.next(List.of(step(Kind.FILED, "2026-04-01")))).containsExactly(Kind.ACCEPTED, Kind.RETURNED);
        assertThat(BillLife.next(List.of(step(Kind.RETURNED, "2026-04-01")))).containsExactly(Kind.FILED);
    }

    /** CB8: a median of the last five; unknown stays unknown. */
    @Test
    void theDelayOfAClient() {
        assertThat(BillLife.delay(List.of()).days()).isNull();
        assertThat(BillLife.delay(List.of(new Paid(null, null, DAY))).days()).isNull();
        assertThat(BillLife.delay(List.of(paid("2026-01-01", null, "2026-03-02"))).days()).isEqualTo(60);
        BillLife.Delay d = BillLife.delay(List.of(paid("2024-01-01", null, "2025-12-01"), paid("2026-01-01", "2026-01-11", "2026-02-20"), paid("2026-02-01", "2026-02-21", "2026-04-02"),
                paid("2026-03-01", null, "2026-05-10"), paid("2026-04-01", null, "2026-06-20"), paid("2026-05-01", null, "2026-07-30")));
        assertThat(d.bills()).isEqualTo(5);                    // the one of 2024, 700 days, is too old
        assertThat(d.days()).isEqualTo(70);
        assertThat(d.toAccept()).isEqualTo(15);
        assertThat(d.toPay()).isEqualTo(40);
        assertThat(BillLife.delay(List.of(paid("2026-05-01", null, "2026-04-01"))).days()).as("paid before it was filed").isNull();
    }

    private static BillLife.State state(List<Step> steps, LocalDate today) {
        return BillLife.state(steps, new BillLife.Settled(N1, n("100"), n("0"), n("100"), null), 8, 45, today);
    }

    private static Step step(Kind kind, String day) { return new Step(kind, LocalDate.parse(day)); }
    private static Paid paid(String filed, String accepted, String paid) {
        return new Paid(LocalDate.parse(filed), accepted == null ? null : LocalDate.parse(accepted), LocalDate.parse(paid));
    }
    private static Debt debt(UUID id, int day, String amount) { return new Debt(id, DAY.plusDays(day), n(amount)); }
    private static Receipt receipt(UUID id, String day, String amount) { return new Receipt(id, LocalDate.parse(day), n(amount)); }
    private static BigDecimal n(String v) { return new BigDecimal(v); }
    private static BigDecimal millimes(int v) { return BigDecimal.valueOf(v, 3); }
    private static BigDecimal sum(List<BigDecimal> v) { return v.stream().reduce(BigDecimal.ZERO, BigDecimal::add); }
}
