package tn.hydra.controle;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ControleArticleRulesTest — CA-01, CA-02, CA-07.
 * Expected values are what tools/controle/analyse.py article() / piece() return.
 */
class ControleArticleRulesTest {

    private static String article(String cat, String party) {
        return ControleArticleRules.article(cat, party, List.of("soc-b"));
    }

    // ── CA-01 ──────────────────────────────────────────────────────────────

    @Test
    void article_rules_matchAnalysePy() {
        assertThat(article("RSE 150 D", "")).isEqualTo("RSE 150");
        assertThat(article("RSE150", "")).isEqualTo("RSE 150");
        assertThat(article("st ali Exemple", "Ali Exemple")).isEqualTo("ST Ali Exemple");
        assertThat(article("caisse chantier", "")).isEqualTo("Alimentation caisse chantier");
        assertThat(article("BC", "")).isEqualTo("BC (à préciser)");
        assertThat(article("Charges sur marché", "")).isEqualTo("Charge sur marché");
        assertThat(article("MO RSP", "")).isEqualTo("MO RSP");
        assertThat(article("", "")).isEqualTo("Non classé");
        // a company name of the private file says nothing about the article
        assertThat(article("SOC-B", "")).isEqualTo("Non classé");
        assertThat(article("Charge sur SOC-B", "")).isEqualTo("Charge sur marché");
    }

    // ── CA-02 ──────────────────────────────────────────────────────────────

    @Test
    void piece_rules_matchAnalysePy() {
        assertThat(ControleArticleRules.piece("N°10001", "")).isEqualTo("Facture");
        assertThat(ControleArticleRules.piece("", "335")).isEqualTo("Bon");
        assertThat(ControleArticleRules.piece("N°10001", "335")).isEqualTo("Facture + bon");
        assertThat(ControleArticleRules.piece("O,B", "")).isEqualTo("Mention sans numéro");
        assertThat(ControleArticleRules.piece("", "S")).isEqualTo("Aucune pièce");
    }

    // ── CA-07 ──────────────────────────────────────────────────────────────

    @Test
    void article_moreRules_matchAnalysePy() {
        assertThat(article("Piéces spéciales", "")).isEqualTo("Pièces spéciales");
        assertThat(article("piéces des niches", "")).isEqualTo("Pièces des niches");
        assertThat(article("Station de Surpresseur", "")).isEqualTo("Station de surpresseur");
        assertThat(article("RSE100 Existant", "")).isEqualTo("Réservoir existant");
        assertThat(article("MO RSE 500", "")).isEqualTo("MO RSE 500");
        assertThat(article("Sami Jean Exemple", ""))
                .isEqualTo("Alimentation (personne) — Sami Jean Exemple");
    }
}
