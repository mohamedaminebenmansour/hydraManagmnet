package tn.hydra.process.chain;

import org.junit.jupiter.api.Test;
import tn.hydra.process.chain.ApprovalChain.Facts;
import tn.hydra.process.chain.ApprovalChain.Given;
import tn.hydra.process.chain.ApprovalChain.Holders;
import tn.hydra.process.chain.ApprovalChain.Next;
import tn.hydra.process.chain.ApprovalChain.Step;
import tn.hydra.process.chain.ApprovalChain.Way;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** T163 (docs/modules/process/circuit-par-taille.md CT-1 to CT-6): where a request goes next, without a database. */
class ApprovalChainTest {

    private static final Step CHEF = step(1, "CHEF_PROJET", "Chef de projet", "10000");
    private static final Step DIRECTION = step(2, "DIRECTION", "Direction", "50000");
    private static final Step GERANT = step(3, "OWNER", "Gérant", null);
    private static final List<Step> ALL = List.of(CHEF, DIRECTION, GERANT);
    private static final Holders SOMEBODY = new Holders(true, true), NOBODY = new Holders(false, false), ONLY_ASKER = new Holders(true, false);

    private static Step step(int order, String role, String label, String upTo) {
        return new Step(order, "VISA_" + role, "Visa " + label, role, label, upTo == null ? null : new BigDecimal(upTo));
    }

    private static Next start(Way way, String amount, Map<String, Holders> who, String... doubts) { return ask(way, ALL, null, true, amount, who, doubts); }

    private static Next after(Step given, Way way, String amount, String... doubts) {
        return ask(way, ALL.subList(given.order(), 3), new Given(given, false), false, amount, Map.of(), doubts);
    }

    private static Next ask(Way way, List<Step> rest, Given given, boolean first, String amount, Map<String, Holders> who, String... doubts) {
        return ApprovalChain.next(way, rest, given, first, new Facts(amount == null ? null : new BigDecimal(amount), List.of(doubts)), s -> who.getOrDefault(s.role(), SOMEBODY));
    }

    @Test
    void theLimitItselfIsInside_andOneMillimeMoreClimbs() {
        assertThat(after(CHEF, Way.HYBRID, "10000").opens()).isNull();
        assertThat(after(CHEF, Way.HYBRID, "10000").note()).isEqualTo("« Chef de projet » décide jusqu'à 10 000 TND.");
        Next more = after(CHEF, Way.HYBRID, "10000.001");
        assertThat(more.opens()).isEqualTo(DIRECTION);
        assertThat(more.note()).isEqualTo("Au-dessus de 10 000 TND, la limite de « Chef de projet ».");
        assertThat(after(DIRECTION, Way.HYBRID, "50000.001").opens()).isEqualTo(GERANT);
    }

    @Test
    void aDoubtClimbs_andSaysWhich() {
        Next n = after(CHEF, Way.HYBRID, "4000", "Déjà commandé.");
        assertThat(n.opens()).isEqualTo(DIRECTION);
        assertThat(n.note()).isEqualTo("À regarder : Déjà commandé.");
    }

    @Test
    void manual_everyLevelSigns_andWithoutAnAmountNobodyDecidesByALimit() {
        assertThat(after(CHEF, Way.MANUAL, "1").opens()).isEqualTo(DIRECTION);
        assertThat(after(CHEF, Way.HYBRID, null).opens()).isEqualTo(DIRECTION);
        assertThat(ask(Way.MANUAL, List.of(DIRECTION, GERANT), new Given(CHEF, true), false, "1", Map.of()).opens()).isEqualTo(DIRECTION);
    }

    @Test
    void theGerantEndsAnHybridOne() {
        Next n = ask(Way.HYBRID, List.of(DIRECTION, GERANT), new Given(CHEF, true), false, "900000", Map.of(), "Un doute.");
        assertThat(n.opens()).isNull();
        assertThat(n.note()).isEqualTo("Le gérant a décidé.");
    }

    @Test
    void aLevelNobodyHolds_orOnlyTheAsker_isPassedOver_andWritten() {
        Next n = start(Way.HYBRID, "36000", Map.of("CHEF_PROJET", ONLY_ASKER, "DIRECTION", NOBODY));
        assertThat(n.passed()).extracting(p -> p.step().role() + ": " + p.why()).containsExactly("CHEF_PROJET: Passé : c'est la personne qui demande.",
                "DIRECTION: Passé : personne n'a le rôle « Direction » sur ce chantier.");
        assertThat(n.opens()).isEqualTo(GERANT);
    }

    @Test
    void theLastVisaIsNeverPassedOver() {
        List<Step> two = List.of(CHEF, step(2, "DIRECTION", "Direction", null));
        Next n = ask(Way.HYBRID, two, null, true, "36000", Map.of("CHEF_PROJET", NOBODY, "DIRECTION", NOBODY));
        assertThat(n.opens()).isEqualTo(two.get(1));
        assertThat(n.toOwner()).isTrue();
        assertThat(n.note()).isEqualTo("Personne n'a le rôle « Direction » sur ce chantier : le gérant décide.");
        assertThat(ask(Way.HYBRID, two, null, true, "1", Map.of("CHEF_PROJET", ONLY_ASKER, "DIRECTION", ONLY_ASKER)).note())
                .isEqualTo("La personne qui demande est la seule à avoir le rôle « Direction » sur ce chantier : le gérant décide.");
        assertThat(ask(Way.HYBRID, List.of(GERANT), null, true, "1", Map.of("OWNER", ONLY_ASKER)).toOwner()).isFalse();
    }

    /** Prepared and executed by hand in every way: a step that is not a visa is never jumped. */
    @Test
    void stepsThatPrepareOrPay_areNeverPassed() {
        Step pay = new Step(3, "POST", "Payer", "FINANCE", "Finance", null);
        assertThat(ask(Way.HYBRID, List.of(DIRECTION, pay), new Given(CHEF, true), false, "1", Map.of("FINANCE", NOBODY)).opens()).isEqualTo(pay);
        assertThat(ask(Way.AUTOMATIC, List.of(CHEF, pay), null, true, "1", Map.of("FINANCE", NOBODY)).opens()).isEqualTo(pay);
    }

    @Test
    void automatic_asksNobodyUnderTheLimit_andSomebodyAsSoonAsThereIsADoubt() {
        assertThat(start(Way.AUTOMATIC, "9000", Map.of()).opens()).isNull();
        assertThat(start(Way.AUTOMATIC, "9000", Map.of(), "Plus que le besoin.").opens()).isEqualTo(CHEF);
        assertThat(start(Way.AUTOMATIC, "10000.001", Map.of()).opens()).isEqualTo(CHEF);
        assertThat(start(Way.HYBRID, "1", Map.of()).opens()).isEqualTo(CHEF);
    }

    @Test
    void withoutAWay_nothingChanges() {
        Next n = start(null, "1", Map.of("CHEF_PROJET", NOBODY));
        assertThat(n.opens()).isEqualTo(CHEF);
        assertThat(n.passed()).isEmpty();
        assertThat(n.note()).isNull();
    }
}
