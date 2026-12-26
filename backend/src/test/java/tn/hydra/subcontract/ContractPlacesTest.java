package tn.hydra.subcontract;

import org.junit.jupiter.api.Test;
import tn.hydra.subcontract.ContractPlaces.Line;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** T179 (CM3 to CM8): what fills a contract text, without a database. */
class ContractPlacesTest {

    @Test
    void total_bothWays_toTheMillime() {
        List<Line> lines = List.of(line("33.333"), line("66.667"));
        assertThat(ContractPlaces.total(lines, "HT", new BigDecimal("19"))).hasToString("Total[ht=100.000, vat=19.000, ttc=119.000]");
        assertThat(ContractPlaces.total(lines, "TTC", new BigDecimal("19"))).hasToString("Total[ht=84.034, vat=15.966, ttc=100.000]");
        assertThat(ContractPlaces.total(List.of(), "HT", BigDecimal.ZERO).ttc()).isEqualByComparingTo("0");
    }

    /** CM5: « rien n'est écrit » takes the paragraph out, and the articles stay numbered 1, 2, 3. */
    @Test
    void aSilentPlace_takesItsParagraph_andTheNumbersFollow() {
        Set<String> left = new LinkedHashSet<>();
        String kept = ContractPlaces.keep("Article {n}. Un\nTexte\n\nArticle {n}. Avance\nJusqu'à {avance}.\n  \nArticle {n}. Trois\nFin", Set.of("avance", "retard"), left);
        assertThat(kept).isEqualTo("Article 1. Un\nTexte\n\nArticle 2. Trois\nFin");
        assertThat(left).containsExactly("avance");
        // the first paragraph of an article goes, the second stays: it keeps its title
        assertThat(ContractPlaces.keep("Article {n}. Paiement\nPayé {paiement}.\n\nIl donne ses papiers.\n\nArticle {n}. Fin\nX", Set.of("paiement"), left)).isEqualTo("Article 1. Paiement\nIl donne ses papiers.\n\nArticle 2. Fin\nX");
    }

    /** CM7: the four starting texts use only known words, no figure and no article of a law, and both languages ask the same things. */
    @Test
    void startingTexts_noFigure_noLaw_sameWordsInArabic() {
        assertThat(StartingTexts.ALL).hasSize(4);
        for (StartingTexts.Text t : StartingTexts.ALL) {
            assertThat(ContractModels.unknown(t.title() + t.body() + t.titleAr() + t.bodyAr())).as(t.code()).isEmpty();
            assertThat(ContractModels.figures(t.body() + t.bodyAr())).as(t.code()).isEmpty();
            assertThat(t.body().toLowerCase()).doesNotContain("loi", "code des", "décret", "pénal");
            assertThat(words(t.bodyAr())).as(t.code()).isEqualTo(words(t.body()));
            assertThat(t.bodyAr().split("\n\n")).hasSameSizeAs(t.body().split("\n\n"));
        }
    }

    @Test
    void figuresTypedInTheText_areShown() {
        assertThat(ContractModels.figures("Article {n}. Une retenue de 10 % et 30 jours, puis 10 %")).containsExactly("10 %", "30 jours");
        assertThat(ContractModels.unknown("{chantier} {Montant} {prix}")).containsExactly("{prix}");
    }

    /** Seen on the first printed page: a plain space cuts « 14 280,000 » in two when the line is read from the right. */
    @Test
    void anArabicAmount_staysInOnePiece() {
        assertThat(ContractPlaces.dinar(new BigDecimal("14280"))).isEqualTo("14\u00a0280,000 دينار");
    }

    @Test
    void arabicDays() {
        assertThat(List.of(ContractPlaces.days(1), ContractPlaces.days(2), ContractPlaces.days(10), ContractPlaces.days(40), ContractPlaces.days(100))).containsExactly("يوم واحد", "يومين", "10 أيام", "40 يوما", "100 يوم");
    }

    private static Set<String> words(String text) {
        Set<String> out = new java.util.TreeSet<>();
        var m = java.util.regex.Pattern.compile("\\{[^}]*}").matcher(text);
        while (m.find()) out.add(m.group());
        return out;
    }

    private static Line line(String amount) { return new Line(1, null, "Pose", "ML", BigDecimal.ONE, new BigDecimal(amount), new BigDecimal(amount)); }
}
