package tn.hydra.draft;

import org.junit.jupiter.api.Test;
import tn.hydra.common.Weighed;
import tn.hydra.draft.Scales.Row;
import tn.hydra.draft.Scales.State;
import tn.hydra.draft.Scales.Verdict;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T412 (docs/modules/market/egal.md EG1 to EG7). */
class ScalesTest {

    private static BigDecimal n(String v) { return v == null ? null : new BigDecimal(v); }

    private static Weighed.Line line(String label, String site, String papers, String unnamed) { return new Weighed.Line(label, "ML", n(site), n(papers), n(unnamed), n("118.500")); }

    private static Weighed.Money money(String due, String moved, String circuit, String ahead, String left, String kept, String ask, int asks) { return new Weighed.Money(n(due), n(moved), n(circuit), n(ahead), n(left), n(kept), n(ask), asks, null); }

    private static final Weighed.Money PAID = money("100.000", "100.000", "0", "0", "0.000", "10.000", "0", 0);

    private static List<Row> weigh(Weighed.Money m, Weighed.Line... lines) { return Scales.sorted(Scales.of(new Weighed(UUID.randomUUID(), false, "ST-A", "CT-1", null, List.of(lines), List.of(), m))); }

    @Test
    void allIsPaid_andTheRetentionWaits_itIsEqual() {
        List<Row> rows = weigh(PAID, line("Conduite", "126.00", "126.0000", null));
        assertThat(Scales.verdict(rows, true)).isEqualTo(Verdict.EQUAL);
        assertThat(rows).extracting(Row::state).containsExactly(State.WAITS, State.EQUAL, State.EQUAL);
        assertThat(rows.getFirst().why()).contains("10,000 TND à rendre à la réception");
    }

    @Test
    void oneWrongLine_isNamedFirst_withItsAmount() {
        List<Row> rows = weigh(PAID, line("Regard", "2", "1", null), line("Conduite", "126", "136", null));
        assertThat(Scales.verdict(rows, true)).isEqualTo(Verdict.DIFFERENT);
        assertThat(rows.getFirst().label()).as("1 185,000 before 118,500").isEqualTo("Conduite");
        assertThat(rows.getFirst().gap()).isEqualByComparingTo("-10");
        assertThat(rows.getFirst().amount()).isEqualByComparingTo("-1185.000");
        assertThat(rows.getFirst().why()).contains("10 ML de plus sur les papiers que sur le chantier");
        assertThat(rows.get(1).why()).contains("1 ML acceptés ne sont sur aucun attachement validé");
    }

    @Test
    void whatTheChantierCannotSay_isNeverEqual_andNeverZero() {
        List<Row> rows = weigh(PAID, line("Forfait", null, "1", null));
        assertThat(Scales.verdict(rows, true)).isEqualTo(Verdict.PARTLY);
        assertThat(rows.getFirst().left()).isNull();
        assertThat(weigh(PAID, line("Pas commencé", null, "0", null))).as("nothing on both sides is not a line").noneMatch(r -> "Pas commencé".equals(r.label()));
    }

    @Test
    void moneyThatWaits_isNotADifference_butPaidTooMuchIs() {
        Row left = weigh(money("100.000", "60.000", "15.000", "0", "25.000", "0", "0", 0)).getFirst();
        assertThat(left.state()).isEqualTo(State.WAITS);
        assertThat(left.why()).isEqualTo("25,000 TND restent à payer, 15,000 TND attendent un accord.");
        assertThat(weigh(money("100.000", "130.000", "0", "30.000", "0.000", "0", "0", 0)).getFirst().why()).contains("30,000 TND d'avance pas encore reprise");
        Row more = weigh(money("100.000", "130.000", "0", "0", "-30.000", "0", "0", 0)).getFirst();
        assertThat(more.state()).isEqualTo(State.DIFFERENT);
        assertThat(more.why()).contains("30,000 TND payés de plus");
        assertThat(weigh(money("100.000", "100.000", "0", "0", "0.000", "0", "12.500", 2)).getFirst().why()).contains("2 lignes attendent");
    }

    @Test
    void workOfNobody_andNoContract() {
        assertThat(weigh(PAID, line("Conduite", "126", "126", "7")).getFirst().why()).contains("sans dire qui");
        assertThat(Scales.verdict(List.of(), false)).isEqualTo(Verdict.NOTHING);
        assertThat(Scales.verdict(List.of(), true)).as("a contract where nothing began").isEqualTo(Verdict.EQUAL);
    }
}
