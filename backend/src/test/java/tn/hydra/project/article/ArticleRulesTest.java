package tn.hydra.project.article;

import org.junit.jupiter.api.Test;
import tn.hydra.project.article.ArticleRules.Item;
import tn.hydra.project.article.ArticleRules.Proposal;
import tn.hydra.project.article.ArticleRules.Rule;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T87 (docs/modules/project/identite-article.md, AR3): what HYDRA proposes, and what it never proposes. */
class ArticleRulesTest {

    @Test
    void oneSpaceMore_isTheSameWords() {
        assertThat(rule(item("Lot 1", "1", "Pose PEHD DN 110", "ML"), item("Lot 1", "1", "pose PEHD, DN110", "ML"))).isEqualTo(Rule.SAME_WORDS);
        assertThat(rule(item("Lot 2", "1", "Pose PEHD DN110", "ML"), item("Lot 1", "1", "Pose PEHD DN110", "ML"))).isEqualTo(Rule.SAME_WORDS);
        assertThat(rule(item("Lot 1", null, "Béton armé", "M3"), item("Lot 1", " ", "beton arme", "M3"))).isEqualTo(Rule.SAME_WORDS);
    }

    @Test
    void anotherNumberOrAnotherName_isAskedOneByOne() {
        assertThat(rule(item("Lot 1", "4", "Regard", "U"), item("Lot 1", "2", "Regard", "U"))).isEqualTo(Rule.SAME_NAME);
        assertThat(rule(item("Lot 1", "2", "Regard de visite", "U"), item("Lot 1", "2", "Chambre de vannes", "U"))).isEqualTo(Rule.SAME_NUMBER);
        assertThat(rule(item("Lot 1", "9", "Fourniture et pose tube PEHD DN110", "ML"), item("Lot 1", "3", "Fourniture et pose PEHD DN110", "ML"))).isEqualTo(Rule.CLOSE_NAME);
        assertThat(List.of(Rule.SAME_NAME, Rule.SAME_NUMBER, Rule.CLOSE_NAME)).noneMatch(r -> r.sure);
    }

    @Test
    void anotherDiameterOrAnotherUnit_isNeverProposed() {
        assertThat(rule(item("Lot 1", "9", "Fourniture et pose PEHD DN160", "ML"), item("Lot 1", "3", "Fourniture et pose PEHD DN110", "ML"))).isNull();
        assertThat(rule(item("Lot 1", "1", "Terrassement", "M3"), item("Lot 1", "1", "Terrassement", "ML"))).isNull();
        assertThat(rule(item("Lot 1", "1", "Terrassement", null), item("Lot 1", "1", "Terrassement", "ML"))).isEqualTo(Rule.SAME_WORDS);
    }

    /** An article found by its exact words is not proposed again to a line that only has its number. Two equal candidates: the person chooses. */
    @Test
    void theSurestRuleFirst_andNoChoiceInSilence() {
        Item pose = item("Lot 1", "1", "Pose DN 110", "ML"), chamber = item("Lot 1", "1", "Regard", "ML");
        Item old = item("Lot 1", "1", "Pose DN110", "ML");
        assertThat(ArticleRules.propose(List.of(chamber, pose), List.of(old))).containsOnlyKeys(pose.id());

        Item a = item("Lot 1", "1", "Terrassement", "M3"), b = item("Lot 2", "1", "Terrassement", "M3"), moved = item("Lot 3", "1", "Terrassement", "M3");
        assertThat(ArticleRules.propose(List.of(moved), List.of(a, b)).get(moved.id()).articles()).containsExactly(a.id(), b.id());
    }

    private static Rule rule(Item line, Item article) {
        Proposal p = ArticleRules.propose(List.of(line), List.of(article)).get(line.id());
        return p == null ? null : p.rule();
    }

    private static Item item(String section, String no, String name, String unit) {
        return new Item(UUID.randomUUID(), section, no, name, unit, BigDecimal.TEN, BigDecimal.ONE);
    }
}
